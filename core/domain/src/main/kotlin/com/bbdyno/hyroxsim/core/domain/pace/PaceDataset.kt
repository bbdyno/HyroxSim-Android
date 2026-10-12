package com.bbdyno.hyroxsim.core.domain.pace

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** `StationKind.dataKey` — 기록 표에서 이 스테이션을 가리키는 키. 커스텀은 null. */
val StationKind.dataKey: String?
    get() = if (this == StationKind.Custom) null else raw

/** 공식 8개 스테이션의 데이터 키, 경기 순서. */
val standardStationDataKeys: List<String> = StationKind.standardOrder.mapNotNull { it.dataKey }

/**
 * 디비전 하나의 퍼센타일 표 (iOS `PaceDataset`, schema v4).
 *
 * `gridP[i]` 는 "상위 몇 %" (작을수록 빠르다), `overallS[i]` 는 그 지점의 완주 기록(초).
 * 화면이 쓰지 않는 서술용 필드(sources, cleaning, method…)는 읽지 않는다.
 */
@Serializable
data class PaceDataset(
    @SerialName("schema_version") val schemaVersion: Int,
    @SerialName("dataset_version") val datasetVersion: String,
    @SerialName("division") val divisionKey: String,
    val coverage: PaceDatasetCoverage = PaceDatasetCoverage(),
    @SerialName("grid_p") val gridP: List<Double>,
    @SerialName("overall_s") val overallS: List<Int>,
    val components: PaceDatasetComponents,
    @SerialName("age_groups") val ageGroups: List<PaceDatasetAgeGroup> = emptyList(),
) {
    val division: HyroxDivision? get() = HyroxDivision.fromRaw(divisionKey)

    val goalSecondsRange: IntRange
        get() {
            val first = overallS.firstOrNull() ?: return 0..0
            val last = overallS.last()
            return if (first <= last) first..last else 0..0
        }

    /** 목표 시간이 표가 덮는 구간 안에 있는가. */
    fun coversGoalSeconds(seconds: Int): Boolean = seconds in goalSecondsRange

    /** 완주 기록의 퍼센타일. 표 밖이면 가까운 끝에 고정된다. */
    fun percentileForGoalSeconds(seconds: Int): Double =
        PaceInterpolation.interpolate(seconds.toDouble(), overallS.map { it.toDouble() }, gridP)

    /** 퍼센타일 지점의 완주 기록(초). */
    fun goalSecondsAtPercentile(percentile: Double): Int =
        PaceInterpolation.interpolate(percentile, gridP, overallS.map { it.toDouble() }).roundToInt()

    /** 퍼센타일 지점의 러닝+록스존 / 스테이션별 시간. 합이 완주 기록과 정확히 같다. */
    fun componentsAtPercentile(percentile: Double): PaceComponentSplit {
        val keys = standardStationDataKeys
        val lo = gridP.firstOrNull() ?: 0.0
        val hi = gridP.lastOrNull() ?: 0.0
        val clamped = min(max(percentile, lo), hi)
        val total = PaceInterpolation.interpolate(clamped, gridP, overallS.map { it.toDouble() }).roundToInt()

        val exact = mutableListOf(
            PaceInterpolation.interpolate(clamped, gridP, components.runRoxS.map { it.toDouble() }),
        )
        for (key in keys) {
            val curve = components.stationsS[key].orEmpty()
            exact += PaceInterpolation.interpolate(clamped, gridP, curve.map { it.toDouble() })
        }
        val apportioned = PaceInterpolation.apportion(exact, total)
        val stations = keys.mapIndexedNotNull { offset, key ->
            apportioned.getOrNull(offset + 1)?.let { key to it }
        }.toMap()
        return PaceComponentSplit(
            percentile = clamped,
            overallSeconds = total,
            runRoxSeconds = apportioned.firstOrNull() ?: 0,
            stationSeconds = stations,
        )
    }

    fun componentsForGoalSeconds(seconds: Int): PaceComponentSplit =
        componentsAtPercentile(percentileForGoalSeconds(seconds))
}

@Serializable
data class PaceDatasetCoverage(
    @SerialName("season_label") val seasonLabel: String? = null,
    val events: Int? = null,
    @SerialName("athletes_in_buckets") val athletesInBuckets: Int? = null,
    @SerialName("athletes_with_finish_time") val athletesWithFinishTime: Int? = null,
)

@Serializable
data class PaceDatasetComponents(
    @SerialName("run_rox_s") val runRoxS: List<Int>,
    @SerialName("stations_s") val stationsS: Map<String, List<Int>>,
) {
    fun seconds(station: StationKind): List<Int>? = station.dataKey?.let { stationsS[it] }
}

@Serializable
data class PaceDatasetAgeGroup(
    @SerialName("age_group") val ageGroup: String,
    val n: Int,
    @SerialName("grid_p") val gridP: List<Double>,
    @SerialName("overall_s") val overallS: List<Int>,
)

/** 한 퍼센타일에서 완주 기록을 구간별로 나눈 값. 부분의 합은 항상 `overallSeconds` 다. */
data class PaceComponentSplit(
    val percentile: Double,
    val overallSeconds: Int,
    val runRoxSeconds: Int,
    val stationSeconds: Map<String, Int>,
) {
    val stationTotalSeconds: Int get() = standardStationDataKeys.sumOf { stationSeconds[it] ?: 0 }

    fun seconds(station: StationKind): Int? = station.dataKey?.let { stationSeconds[it] }
}

/** 단조 증가 격자 위의 선형 보간. 격자 밖은 끝값으로 고정한다 (외삽하지 않는다). */
object PaceInterpolation {

    fun interpolate(x: Double, xs: List<Double>, ys: List<Double>): Double {
        if (xs.size != ys.size || xs.isEmpty()) return 0.0
        if (xs.size == 1) return ys[0]
        if (x <= xs.first()) return ys.first()
        if (x >= xs.last()) return ys.last()

        var low = 0
        var high = xs.size - 2
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (xs[mid] <= x) low = mid else high = mid - 1
        }
        val span = xs[low + 1] - xs[low]
        if (span <= 0) return ys[low]
        val t = (x - xs[low]) / span
        return ys[low] + (ys[low + 1] - ys[low]) * t
    }

    /** `values` 를 합이 `total` 이 되는 정수로 반올림한다 (최대 잔여 방식). */
    fun apportion(values: List<Double>, total: Int): List<Int> {
        if (values.isEmpty()) return emptyList()
        val result = values.map { floor(it).toInt() }.toMutableList()
        var remaining = total - result.sum()

        if (remaining > 0) {
            val byRemainder = values.indices.sortedByDescending { values[it] - result[it] }
            for (index in byRemainder) {
                if (remaining <= 0) break
                result[index] += 1
                remaining -= 1
            }
            if (remaining > 0) {
                val largest = values.indices.maxByOrNull { values[it] }
                if (largest != null) result[largest] += remaining
            }
        } else if (remaining < 0) {
            var deficit = -remaining
            val byMagnitude = values.indices.sortedByDescending { values[it] }
            for (index in byMagnitude) {
                if (deficit <= 0) break
                val take = min(deficit, max(0, result[index]))
                result[index] -= take
                deficit -= take
            }
        }
        return result
    }
}

class PaceDatasetValidationException(val reason: String) : Exception(reason)

/**
 * `PaceDataset` 의 모든 조회가 전제하는 불변식을 확인한다.
 *
 * 네트워크로 받은 표는 최악의 경우 공격자가 만든 입력이고 보통의 경우에도 잘못된 빌드일 수
 * 있다. 어느 쪽이든 여기를 통과하기 전에는 조회에 쓰이지 않는다.
 */
object PaceDatasetValidator {

    val supportedSchemaVersions: IntRange = 4..4

    fun validate(
        dataset: PaceDataset,
        expecting: HyroxDivision? = null,
        datasetVersion: String? = null,
    ) {
        if (dataset.schemaVersion !in supportedSchemaVersions) {
            fail("schema_version ${dataset.schemaVersion} is not supported")
        }
        val decoded = dataset.division ?: fail("unknown division '${dataset.divisionKey}'")
        if (expecting != null && expecting != decoded) {
            fail("division mismatch: expected ${expecting.raw}, found ${dataset.divisionKey}")
        }
        if (datasetVersion != null && datasetVersion != dataset.datasetVersion) {
            fail("dataset_version mismatch: expected $datasetVersion, found ${dataset.datasetVersion}")
        }

        val count = dataset.gridP.size
        if (count == 0) fail("grid_p is empty")
        validatePercentiles(dataset.gridP, "grid_p")
        validateIncreasingSeconds(dataset.overallS, "overall_s", count)
        validateStations(dataset.components.stationsS, count)

        if (dataset.components.runRoxS.size != count) fail("components.run_rox_s length mismatch")
        if (dataset.components.runRoxS.any { it < 0 }) fail("components.run_rox_s has a negative value")

        for (index in 0 until count) {
            var sum = dataset.components.runRoxS[index]
            for (key in standardStationDataKeys) sum += dataset.components.stationsS[key]?.get(index) ?: 0
            if (sum != dataset.overallS[index]) {
                fail("components do not add up at index $index: ${dataset.overallS[index]} != $sum")
            }
        }

        for (group in dataset.ageGroups) {
            val field = "age_groups[${group.ageGroup}]"
            if (group.gridP.isEmpty()) fail("$field.grid_p is empty")
            validatePercentiles(group.gridP, "$field.grid_p")
            validateIncreasingSeconds(group.overallS, "$field.overall_s", group.gridP.size)
        }
    }

    private fun validatePercentiles(values: List<Double>, field: String) {
        values.forEachIndexed { index, value ->
            if (!(value > 0 && value <= 100)) fail("$field[$index] = $value is outside (0, 100]")
            if (index > 0 && values[index - 1] >= value) fail("$field is not strictly increasing at $index")
        }
    }

    private fun validateIncreasingSeconds(values: List<Int>, field: String, expectedCount: Int) {
        if (values.size != expectedCount) fail("$field length ${values.size} != $expectedCount")
        values.forEachIndexed { index, value ->
            if (value <= 0) fail("$field[$index] = $value is not positive")
            if (index > 0 && values[index - 1] >= value) fail("$field is not strictly increasing at $index")
        }
    }

    private fun validateStations(stations: Map<String, List<Int>>, expectedCount: Int) {
        val standard = standardStationDataKeys.toSet()
        stations.keys.sorted().firstOrNull { it !in standard }?.let { fail("unexpected station '$it'") }
        for (key in standardStationDataKeys) {
            val curve = stations[key] ?: fail("missing station '$key'")
            if (curve.size != expectedCount) fail("components.stations_s.$key length mismatch")
            if (curve.any { it < 0 }) fail("components.stations_s.$key has a negative value")
        }
    }

    private fun fail(reason: String): Nothing = throw PaceDatasetValidationException(reason)
}
