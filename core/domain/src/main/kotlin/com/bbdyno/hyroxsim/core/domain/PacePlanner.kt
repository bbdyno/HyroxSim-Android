package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.pace.PaceInterpolation
import com.bbdyno.hyroxsim.core.domain.pace.standardStationDataKeys
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// MARK: - JSON Schema (pace_planner.json 과 1:1 매칭)

@Serializable
data class PacePlannerData(
    @SerialName("schema_version") val schemaVersion: Int,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("bucket_size_min") val bucketSizeMin: Int,
    @SerialName("run_ratio_table") val runRatioTable: List<RunRatioRow>,
    val divisions: Map<String, PlannerDivision>,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /**
         * `pace_planner.json` 을 읽는 유일한 길 (iOS 의 커스텀 `init(from:)` 과 같은 검사).
         *
         * - 비율표 행은 반드시 8칸이어야 한다 — 플래너가 0..7 로 바로 찾는다.
         * - `pct_range` 는 2개 이상.
         * - 공식 8개 스테이션 중 하나라도 없으면 깨진 데이터로 본다. 조용히 넘기면 스테이션 합이
         *   줄고 그 차이가 전부 러닝으로 넘어간다.
         * - 공식 8개가 아닌 스테이션 키는 버린다.
         *
         * @throws IllegalArgumentException 위 조건을 어기거나 JSON 이 깨졌을 때
         */
        fun decode(text: String): PacePlannerData {
            val raw = json.decodeFromString(serializer(), text)
            for (row in raw.runRatioTable) {
                require(row.r.size == PacePlanner.RUN_COUNT) {
                    "run_ratio_table row t=${row.t} has ${row.r.size} ratios, expected ${PacePlanner.RUN_COUNT}"
                }
            }
            return raw.copy(
                divisions = raw.divisions.mapValues { (_, division) ->
                    division.copy(buckets = division.buckets.map(::normalized))
                },
            )
        }

        private fun normalized(bucket: TimeBucket): TimeBucket {
            require(bucket.pctRange.size >= 2) {
                "bucket ${bucket.loMin}-${bucket.hiMin} has ${bucket.pctRange.size} pct_range values, expected 2"
            }
            val standard = LinkedHashMap<String, Int>()
            for (key in standardStationDataKeys) {
                standard[key] = requireNotNull(bucket.stations[key]) {
                    "bucket ${bucket.loMin}-${bucket.hiMin} is missing station key '$key'"
                }
            }
            return bucket.copy(stations = standard)
        }
    }
}

/** 완주 시간별 러닝 피로 곡선 한 줄. `r` 은 8칸 (Run1 = Run2 = 1.0, 뒤로 갈수록 느려진다). */
@Serializable
data class RunRatioRow(
    val t: Int,
    val r: List<Double>,
)

@Serializable
data class PlannerDivision(
    @SerialName("total_athletes") val totalAthletes: Int,
    val buckets: List<TimeBucket>,
)

/** 5분 단위 버킷의 평균. `stations` 는 [PacePlannerData.decode] 를 거치면 공식 8개만 남는다. */
@Serializable
data class TimeBucket(
    @SerialName("lo_min") val loMin: Int,
    @SerialName("hi_min") val hiMin: Int,
    val count: Int,
    @SerialName("pct_range") val pctRange: List<Double>,
    @SerialName("avg_overall") val avgOverall: Int,
    @SerialName("avg_run") val avgRun: Int,
    @SerialName("avg_rox") val avgRox: Int,
    @SerialName("avg_run_rox") val avgRunRox: Int,
    @SerialName("avg_pace_8_7") val avgPace87: Int,
    @SerialName("avg_station_total") val avgStationTotal: Int,
    val stations: Map<String, Int>,
)

// MARK: - Interpolated Result

data class InterpolatedBucket(
    val pctRangeLo: Double,
    val pctRangeHi: Double,
    val avgOverall: Int,
    val avgRun: Int,
    val avgRox: Int,
    val avgRunRox: Int,
    val avgPace87: Int,
    val avgStationTotal: Int,
    val stations: Map<String, Int>,
) {
    val percentile: Double get() = (pctRangeLo + pctRangeHi) / 2
    val roxFraction: Double get() = if (avgRunRox > 0) avgRox.toDouble() / avgRunRox.toDouble() else 0.0

    /**
     * 완주 시간 중 스테이션 8개가 차지하는 비율 (0.0–1.0).
     *
     * 디비전별 피로 곡선 배율의 근거다. 더블스는 코스를 전부 달리지만 스테이션은 나눠 하므로
     * 같은 완주 시간이라도 뒤쪽 런에 쌓이는 부담이 훨씬 적다.
     */
    val stationFraction: Double
        get() = if (avgOverall > 0) avgStationTotal.toDouble() / avgOverall.toDouble() else 0.0
}

// MARK: - Goal Range

/** 목표 시간이 번들 데이터가 덮는 완주 시간 구간의 어디에 있는지. */
enum class RangeStatus {
    /** 실제 버킷 사이에서 보간할 수 있다. */
    InRange,
    /** 가장 빠른 버킷보다 빠르다 — 계획은 그 버킷의 스플릿에 고정된다. */
    FasterThanData,
    /** 가장 느린 버킷보다 느리다 — 계획은 그 버킷의 스플릿에 고정된다. */
    SlowerThanData,
}

/**
 * 디비전의 버킷이 실제로 기록을 갖고 있는 목표 시간 구간: 첫 버킷의 아래 끝 ~ 마지막 버킷의 위 끝.
 *
 * 이 끝을 넘으면 보간할 것이 없어 가장 바깥 버킷을 그대로 돌려준다. 스테이션 스플릿이 멈추고
 * 차이가 전부 러닝으로 간다 (남자 프로 48:00 목표에 2:38/km 가 나오던 이유).
 */
data class PaceGoalRange(
    val minTotalS: Int,
    val maxTotalS: Int,
) {
    fun status(goalTotalS: Int): RangeStatus = when {
        goalTotalS < minTotalS -> RangeStatus.FasterThanData
        goalTotalS > maxTotalS -> RangeStatus.SlowerThanData
        else -> RangeStatus.InRange
    }
}

// MARK: - Pace Plan Result

data class PacePlan(
    val goalTotalS: Int,
    /**
     * 블록별 목표 (8개): Run i + 그 블록이 지나는 록스존.
     *
     * 첫 블록은 록스존 1개 (레이스가 Run 1 로 시작하므로 먼저 건널 퇴장 구간이 없다),
     * 나머지는 2개씩. [PacePlanner.BLOCK_ROX_ZONE_COUNTS] 참고.
     */
    val runTimes: List<Int>,
    /** 스테이션별 시간. 키는 `StationKind.dataKey` (= raw). */
    val stationTimes: Map<String, Int>,
    /** 8.7km 환산 페이스(초). */
    val paceSeconds87: Int,
    /** 퍼센타일 (0–100). */
    val percentile: Double,
    /** 데이터셋의 선수 수. */
    val totalAthletes: Int,
    /** 계산된 합. 보정 루프가 수렴하면 `goalTotalS` 와 같다. */
    val computedTotal: Int,
    val mode: PacePlanner.RunMode,
    /** 런+록스존 중 록스존 비율 (0.0–1.0), 버킷 데이터에서. */
    val roxFraction: Double,
    /** 바탕 데이터가 덮는 목표 시간 구간. */
    val goalRange: PaceGoalRange,
    /** `goalTotalS` 가 그 구간 안에 있는지. */
    val rangeStatus: RangeStatus,
) {
    /** 런 블록(런 + 록스존) 합. */
    val runTotal: Int get() = runTimes.sum()

    /** 스테이션 합 (공식 8개만). */
    val stationTotal: Int get() = PacePlanner.stationTotal(stationTimes)

    /**
     * 이 계획을 템플릿에 써도 되는지.
     *
     * 목표가 데이터 밖으로 외삽됐거나(스플릿이 지어낸 값이 된다) 보정 루프가 목표에 정확히
     * 닿지 못했으면 false.
     */
    val isApplicable: Boolean
        get() = goalTotalS > 0 && rangeStatus == RangeStatus.InRange && computedTotal == goalTotalS

    /** Split combined run+rox into (run, rox) using data-driven fraction. */
    fun splitRunRox(combinedS: Int): Pair<Int, Int> {
        val rox = PacePlanner.roundHalfAway(combinedS.toDouble() * roxFraction)
        return (combinedS - rox) to rox
    }

    /**
     * 블록 `index` (0–7) 안에서 록스존이 차지하는 시간(초).
     *
     * iOS 는 블록 목표를 런 구간에 통째로 싣지만 안드로이드는 구간마다 목표를 저장하므로 블록을
     * 다시 갈라야 한다. [PacePlanner.distributeBlocks] 가 록스존 풀을 나눈 방식 그대로
     * (블록이 지나는 록스존 수 / 15) 되돌린다. 블록 목표를 넘지 않는다.
     */
    fun blockRoxSeconds(index: Int): Int {
        val block = runTimes.getOrNull(index) ?: return 0
        val zones = PacePlanner.BLOCK_ROX_ZONE_COUNTS.getOrNull(index) ?: return 0
        val fraction = if (roxFraction.isFinite()) min(max(roxFraction, 0.0), 1.0) else 0.0
        val pool = runTotal.toDouble() * fraction
        val rox = PacePlanner.roundHalfAway(pool * zones / PacePlanner.ROX_ZONE_COUNT)
        return min(max(rox, 0), max(block, 0))
    }

    /** 블록 `index` (0–7) 의 순수 러닝 시간(초) = 블록 목표 − [blockRoxSeconds]. */
    fun blockRunSeconds(index: Int): Int = (runTimes.getOrNull(index) ?: 0) - blockRoxSeconds(index)
}

// MARK: - Pace Planner Engine

/**
 * 페이스 플래너 (iOS `PacePlanner` 와 같은 알고리즘·상수).
 *
 * 목표 완주 시간 → 5분 버킷 보간 → 스테이션 평균 + 런 블록 8개. 런 블록은 디비전별 피로 곡선과
 * 첫 런 상한을 적용한 러닝, 그리고 블록이 실제로 지나는 록스존 수로 나눈 록스존으로 이루어진다.
 */
class PacePlanner(val data: PacePlannerData) {

    enum class RunMode { Equal, Adaptive }

    // MARK: - Bucket Interpolation (lerp)

    fun interpolate(targetMinutes: Double, division: HyroxDivision): InterpolatedBucket? {
        val div = data.divisions[division.raw] ?: return null
        return lerp(div.buckets, targetMinutes)
    }

    private fun lerp(buckets: List<TimeBucket>, targetMinutes: Double): InterpolatedBucket? {
        var lo: TimeBucket? = null
        var hi: TimeBucket? = null
        for (b in buckets) {
            if (midMinutes(b) <= targetMinutes) lo = b
            if (midMinutes(b) >= targetMinutes && hi == null) hi = b
        }

        val loB = lo ?: hi ?: return null
        val hiB = hi ?: lo ?: return null

        if (loB.loMin == hiB.loMin && loB.hiMin == hiB.hiMin) {
            return InterpolatedBucket(
                pctRangeLo = loB.pctRange[0],
                pctRangeHi = loB.pctRange[1],
                avgOverall = loB.avgOverall,
                avgRun = loB.avgRun,
                avgRox = loB.avgRox,
                avgRunRox = loB.avgRunRox,
                avgPace87 = loB.avgPace87,
                avgStationTotal = loB.avgStationTotal,
                stations = loB.stations,
            )
        }

        val t = (targetMinutes - midMinutes(loB)) / (midMinutes(hiB) - midMinutes(loB))
        fun l(a: Int, b: Int): Int = roundHalfAway(a.toDouble() + (b - a).toDouble() * t)
        fun ld(a: Double, b: Double): Double = a + (b - a) * t

        val stations = LinkedHashMap<String, Int>()
        for (key in standardStationDataKeys) {
            val loVal = loB.stations[key] ?: continue
            val hiVal = hiB.stations[key] ?: continue
            stations[key] = l(loVal, hiVal)
        }

        return InterpolatedBucket(
            pctRangeLo = roundHalfAway(ld(loB.pctRange[0], hiB.pctRange[0]) * 10) / 10.0,
            pctRangeHi = roundHalfAway(ld(loB.pctRange[1], hiB.pctRange[1]) * 10) / 10.0,
            avgOverall = l(loB.avgOverall, hiB.avgOverall),
            avgRun = l(loB.avgRun, hiB.avgRun),
            avgRox = l(loB.avgRox, hiB.avgRox),
            avgRunRox = l(loB.avgRunRox, hiB.avgRunRox),
            avgPace87 = l(loB.avgPace87, hiB.avgPace87),
            avgStationTotal = l(loB.avgStationTotal, hiB.avgStationTotal),
            stations = stations,
        )
    }

    // MARK: - Data Coverage

    /** 이 디비전의 버킷이 기록을 갖고 있는 목표 완주 시간 구간(초). */
    fun goalRange(division: HyroxDivision): PaceGoalRange? {
        val buckets = data.divisions[division.raw]?.buckets ?: return null
        val first = buckets.firstOrNull() ?: return null
        val last = buckets.last()
        return PaceGoalRange(minTotalS = first.loMin * 60, maxTotalS = last.hiMin * 60)
    }

    /**
     * 디비전의 중앙값(50퍼센타일) 완주 시간(초).
     *
     * 한 번도 목표를 정한 적 없는 사람의 출발점: 데이터의 절반은 더 빨랐고 절반은 더 느렸다.
     */
    fun medianGoalSeconds(division: HyroxDivision): Int? {
        val buckets = data.divisions[division.raw]?.buckets ?: return null
        val first = buckets.firstOrNull() ?: return null
        val last = buckets.last()

        for ((index, bucket) in buckets.withIndex()) {
            if (midPercentile(bucket) < 50) continue
            if (index == 0) return roundHalfAway(midMinutes(first) * 60)

            val previous = buckets[index - 1]
            val span = midPercentile(bucket) - midPercentile(previous)
            if (span <= 0) return roundHalfAway(midMinutes(bucket) * 60)

            val t = (50 - midPercentile(previous)) / span
            val minutes = midMinutes(previous) + (midMinutes(bucket) - midMinutes(previous)) * t
            return roundHalfAway(minutes * 60)
        }

        // 50퍼센타일에 닿는 버킷이 없다 (깨진 데이터): 아무것도 안 돌려주는 대신 전체 구간의 가운데.
        return roundHalfAway((midMinutes(first) + midMinutes(last)) / 2 * 60)
    }

    // MARK: - Run Distribution

    /**
     * 비율표에서 바로 읽은 랩별 러닝 시간.
     *
     * 표 자체의 모양이 필요한 호출자를 위해 남겨 둔 값이다. [computePlan] 은 쓰지 않는다 —
     * 계획의 한 줄은 블록(런 + 록스존)이라 다듬은 비율과 록스존 분배가 함께 필요하다.
     */
    fun runTime(index: Int, paceSeconds87: Int, totalSeconds: Int, mode: RunMode): Int {
        val totalRun = paceSeconds87.toDouble() * 8.7
        return when (mode) {
            RunMode.Equal -> roundHalfAway(totalRun / RUN_COUNT.toDouble())
            RunMode.Adaptive -> {
                val ratios = interpolatedRunRatios(totalSeconds)
                val sum = ratios.sum()
                roundHalfAway(totalRun * ratios[index] / sum)
            }
        }
    }

    fun interpolatedRunRatios(targetSeconds: Int): List<Double> {
        val table = data.runRatioTable
        val target = targetSeconds.toDouble()
        val first = table.firstOrNull() ?: return List(RUN_COUNT) { 1.0 }
        val last = table.last()

        if (target <= first.t.toDouble()) return first.r
        if (target >= last.t.toDouble()) return last.r

        for (i in 0 until table.size - 1) {
            val lo = table[i]
            val hi = table[i + 1]
            if (target >= lo.t.toDouble() && target <= hi.t.toDouble()) {
                val f = (target - lo.t.toDouble()) / (hi.t - lo.t).toDouble()
                return lo.r.zip(hi.r) { a, b -> a + (b - a) * f }
            }
        }
        return last.r
    }

    // MARK: - Race-Shaped Distribution

    /**
     * **러닝** 풀에만 쓰는 랩별 가중치. 표만으로는 못 하는 보정 두 가지를 거친다:
     * 디비전의 피로 곡선 배율과 첫 런 상한.
     *
     * @param targetSeconds 비율표를 찾을 목표 완주 시간
     * @param fadeScale 피로 곡선의 진폭. 1.0 이 표 그대로
     * @param mode `Equal` 은 평평한 곡선에서 시작한다. 평평한 계획은 돌려줄 앞섬이 없으므로
     *   첫 런 상한은 아무 일도 하지 않는다
     */
    fun pacingRunRatios(
        targetSeconds: Int,
        fadeScale: Double,
        mode: RunMode = RunMode.Adaptive,
    ): List<Double> {
        val ratios: MutableList<Double> = when (mode) {
            RunMode.Equal -> MutableList(RUN_COUNT) { 1.0 }
            RunMode.Adaptive -> {
                val scale = clampFadeScale(fadeScale)
                interpolatedRunRatios(targetSeconds).map { 1 + (it - 1) * scale }.toMutableList()
            }
        }
        if (ratios.size != RUN_COUNT || !ratios.all { it.isFinite() && it > 0 }) {
            return List(RUN_COUNT) { 1.0 }
        }

        // 첫 런이 계획의 평균 런보다 최대 `MAXIMUM_OPENER_LEAD` 만큼만 앞서도록 늦춘다.
        // `r0 = (1 - L) · (r0 + rest) / n` 을 r0 에 대해 풀면 반복 없이 한 번에 상한에 닿는다.
        // `max` 라서 상한일 뿐이다: 표가 이미 더 느린 Run 1 을 말하면 빠르게 만들지 않는다.
        val rest = ratios.drop(1).sum()
        val cap = (1 - MAXIMUM_OPENER_LEAD) * rest / ((RUN_COUNT - 1).toDouble() + MAXIMUM_OPENER_LEAD)
        ratios[0] = max(ratios[0], cap)
        return ratios
    }

    // MARK: - Full Plan Computation

    /**
     * 목표 시간의 전체 계획.
     *
     * [goalRange] 밖의 목표도 계획은 나온다 — 가장 가까운 버킷에 고정된다 — 다만
     * `rangeStatus` 로 그 사실을 알려 화면이 외삽된 스플릿의 적용을 막을 수 있게 한다.
     */
    fun computePlan(goalTotalS: Int, division: HyroxDivision, mode: RunMode = RunMode.Adaptive): PacePlan? {
        val targetMin = goalTotalS / 60.0
        val bucket = interpolate(targetMin, division) ?: return null
        val div = data.divisions[division.raw] ?: return null
        val range = goalRange(division) ?: return null

        val stationTimes = LinkedHashMap(bucket.stations)
        var stnTotal = stationTotal(stationTimes)

        val targetRun = goalTotalS - stnTotal
        val basePace = max(1, roundHalfAway(targetRun.toDouble() / 8.7))
        var bestPace = basePace
        var bestDiff = Int.MAX_VALUE
        for (p in max(1, basePace - 3)..basePace + 3) {
            val runT = RUN_COUNT * roundHalfAway(p.toDouble() * 8.7 / RUN_COUNT.toDouble())
            val diff = abs(targetRun - runT)
            if (diff < bestDiff) {
                bestDiff = diff
                bestPace = p
            }
        }

        // 블록 목표: 러닝은 디비전의 피로 곡선대로, 록스존은 블록이 가진 구간 수대로.
        // 둘을 한꺼번에 배분하므로 여덟 줄의 합이 `targetRun` 과 정확히 같다.
        val runTimes = distributeBlocks(
            combinedSeconds = targetRun,
            roxFraction = bucket.roxFraction,
            ratios = pacingRunRatios(goalTotalS, fadeScale(bucket), mode),
        )

        // 스테이션 보정. 최대 잔여 배분이 이미 블록 합을 `targetRun` 에 맞추므로, 이제는 풀로
        // 표현할 수 없는 목표(목표 0, 스테이션만으로 목표를 넘는 버킷)를 위한 안전장치일 뿐이다.
        val runTotal = runTimes.sum()
        val residual = goalTotalS - (runTotal + stnTotal)
        val stationOrder = standardStationDataKeys

        if (residual != 0) {
            val sign = if (residual > 0) 1 else -1
            var remaining = abs(residual)
            var idx = 0
            while (remaining > 0 && idx < 400) {
                val key = stationOrder[idx % stationOrder.size]
                val v = stationTimes[key]
                if (v != null && v + sign >= 1) {
                    stationTimes[key] = v + sign
                    remaining--
                }
                idx++
            }
            stnTotal = stationTotal(stationTimes)
        }

        val total = runTotal + stnTotal

        return PacePlan(
            goalTotalS = goalTotalS,
            runTimes = runTimes,
            stationTimes = stationTimes,
            paceSeconds87 = bestPace,
            percentile = bucket.percentile,
            totalAthletes = div.totalAthletes,
            computedTotal = total,
            mode = mode,
            roxFraction = bucket.roxFraction,
            goalRange = range,
            rangeStatus = range.status(goalTotalS),
        )
    }

    companion object {
        /** 공식 레이스의 런 수. */
        const val RUN_COUNT = 8

        /** 공식 레이스의 록스존 수: 8 × (입장 + 퇴장) − 월볼 뒤에 없는 퇴장. */
        const val ROX_ZONE_COUNT = 15

        /**
         * "Run i + 록스존" 블록마다 들어 있는 록스존 수.
         *
         * 블록은 런으로 **들어가는** 전환과 **나오는** 전환이다:
         * `[스테이션 i−1 퇴장] → Run i → [스테이션 i 입장]`. Run 1 은 레이스의 시작이라 앞선
         * 퇴장이 없다 — 2개가 아니라 1개. 1 + 7 × 2 = 15.
         */
        val BLOCK_ROX_ZONE_COUNTS: List<Int> = listOf(1, 2, 2, 2, 2, 2, 2, 2)

        /**
         * Run 1 이 계획의 평균 런보다 앞설 수 있는 한도.
         *
         * 번들 비율표는 Run 1 = Run 2 = 1.0 이라 첫 런이 피로 곡선 전체만큼 가장 빠른 랩이 된다
         * (남자 오픈 1:30:00 에서 평균보다 −19초, 2:15:00 에서 −52초). 무너지는 쪽의 실패
         * 패턴이다. 3% (4:30–5:00/km 에서 8–9초) 로 묶는다.
         */
        const val MAXIMUM_OPENER_LEAD = 0.03

        /**
         * 비율표가 맞춰진 스테이션 비중.
         *
         * 비율표는 9개 디비전에 하나뿐이고 싱글이 지배하는 표본에서 왔다. v4 표(2026.09.15)의
         * 스테이션 비중 중앙값은 싱글 42.4–46.2%, 더블·믹스 34.8–38.5%. 0.44 가 싱글의 중앙값이라
         * 스테이션 부담이 적은 디비전은 그만큼 평평한 곡선을 받는다 (더블 ≈0.77–0.81, 싱글 ≈1.0).
         */
        const val REFERENCE_STATION_FRACTION = 0.44

        /** 배율의 한계. 아래는 성긴 버킷에서 곡선이 평평해지는 것을, 위는 더 가파른 곡선을 지어내는 것을 막는다. */
        val FADE_SCALE_RANGE: ClosedFloatingPointRange<Double> = 0.60..1.00

        /** 번들 `pace_planner.json` 은 실행 중에 바뀌지 않으므로 한 번만 읽는다. */
        private val bundled: PacePlanner by lazy {
            val stream = PacePlanner::class.java.classLoader
                ?.getResourceAsStream("pace/pace_planner.json")
                ?: error("pace/pace_planner.json missing from resources")
            val text = stream.bufferedReader().use { it.readText() }
            PacePlanner(PacePlannerData.decode(text))
        }

        /** Load bundled pace_planner.json (resources/pace/pace_planner.json). */
        fun loadBundled(): PacePlanner = bundled

        /** 버킷의 피로 곡선 배율: 그 완주 시간에서 스테이션이 차지하는 비중으로 정한다. */
        fun fadeScale(bucket: InterpolatedBucket): Double {
            val fraction = bucket.stationFraction
            if (fraction <= 0) return FADE_SCALE_RANGE.endInclusive
            return clampFadeScale(fraction / REFERENCE_STATION_FRACTION)
        }

        fun clampFadeScale(value: Double): Double {
            if (!value.isFinite()) return FADE_SCALE_RANGE.endInclusive
            return min(max(value, FADE_SCALE_RANGE.start), FADE_SCALE_RANGE.endInclusive)
        }

        /**
         * 런 + 록스존 풀을 계획의 여덟 블록 목표로 나눈다.
         *
         * 러닝은 `ratios` 로, 록스존 풀은 블록이 실제로 가진 구간 수([BLOCK_ROX_ZONE_COUNTS])로
         * 나눈다. 최대 잔여 반올림이라 여덟 블록의 합이 `combinedSeconds` 와 정확히 같다.
         */
        fun distributeBlocks(combinedSeconds: Int, roxFraction: Double, ratios: List<Double>): List<Int> {
            fun flat(total: Int): List<Int> =
                PaceInterpolation.apportion(List(RUN_COUNT) { total.toDouble() / RUN_COUNT }, total)

            if (ratios.size != RUN_COUNT) return flat(combinedSeconds)
            val ratioSum = ratios.sum()
            if (!(ratioSum > 0) || !ratioSum.isFinite()) return flat(combinedSeconds)

            val fraction = if (roxFraction.isFinite()) min(max(roxFraction, 0.0), 1.0) else 0.0
            val roxPool = combinedSeconds.toDouble() * fraction
            val runPool = combinedSeconds.toDouble() - roxPool
            val zoneTotal = ROX_ZONE_COUNT.toDouble()

            val exact = List(RUN_COUNT) { index ->
                runPool * ratios[index] / ratioSum + roxPool * BLOCK_ROX_ZONE_COUNTS[index] / zoneTotal
            }
            return PaceInterpolation.apportion(exact, combinedSeconds)
        }

        /** 공식 8개 스테이션의 합 — 맵에 다른 키가 있어도 더하지 않는다. */
        fun stationTotal(stationTimes: Map<String, Int>): Int =
            standardStationDataKeys.sumOf { stationTimes[it] ?: 0 }

        /** Swift `rounded()` 와 같은 반올림 (0.5 는 0 에서 먼 쪽). `roundToInt` 는 음수에서 다르다. */
        internal fun roundHalfAway(value: Double): Int =
            if (value < 0) -floor(-value + 0.5).toInt() else floor(value + 0.5).toInt()

        private fun midMinutes(bucket: TimeBucket): Double = (bucket.loMin + bucket.hiMin) / 2.0

        private fun midPercentile(bucket: TimeBucket): Double = (bucket.pctRange[0] + bucket.pctRange[1]) / 2.0

        /** Percentile tier label (matches iOS PacePlanner.tier). */
        fun tier(percentile: Double): String = when {
            percentile <= 1 -> "APEX"
            percentile <= 3 -> "PRO"
            percentile <= 5 -> "EXPERT"
            percentile <= 10 -> "STRONG"
            percentile <= 25 -> "SOLID"
            percentile <= 50 -> "STEADY"
            percentile <= 75 -> "RISING"
            else -> "STARTER"
        }
    }
}

// MARK: - Standard Course Detection

/** 공식 레이스의 랩당 러닝 거리. */
const val STANDARD_RUN_DISTANCE_METERS: Double = 1000.0

/** 록스존이 있는 공식 코스의 구간 수 (8 × [런, 록스존, 스테이션, 록스존] − 1). */
const val STANDARD_SEGMENT_COUNT_WITH_ROX: Int = 31

/** 록스존이 없는 공식 코스의 구간 수 (런 8 + 스테이션 8). */
const val STANDARD_SEGMENT_COUNT_WITHOUT_ROX: Int = 16

/**
 * 손대지 않은 공식 HYROX 코스인지: 1km 런 8개가 공식 스테이션 8개와 경기 순서대로 번갈아 나온다.
 *
 * 페이스 데이터는 8 × 1km + 스테이션 8개 경기에서 뽑은 것이다. 프리셋을 복제해 구조를 바꾼
 * 템플릿(절반 거리, 2km 런, 커스텀 스테이션)은 `division` 을 그대로 물고 다니지만 그 데이터로
 * 계획하면 안 된다.
 */
val WorkoutTemplate.isStandardHyroxCourse: Boolean
    get() {
        val logical = logicalSegments
        val stations = StationKind.standardOrder
        if (logical.size != stations.size * 2) return false

        val expected = if (usesRoxZone) STANDARD_SEGMENT_COUNT_WITH_ROX else STANDARD_SEGMENT_COUNT_WITHOUT_ROX
        if (segments.size != expected) return false

        logical.forEachIndexed { index, segment ->
            if (index % 2 == 0) {
                val distance = segment.distanceMeters ?: return false
                if (segment.type != SegmentType.Run || abs(distance - STANDARD_RUN_DISTANCE_METERS) >= 0.5) return false
            } else {
                if (segment.type != SegmentType.Station || segment.stationKind != stations[index / 2]) return false
            }
        }
        return true
    }
