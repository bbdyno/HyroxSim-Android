package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset

/**
 * 퍼센타일 격자 위의 기록 곡선. `percentiles[i]` 지점의 기록이 `seconds[i]` 다.
 * 퍼센타일은 "상위 몇 %" 다 — 작을수록 빠르다.
 */
class PercentileCurve private constructor(
    val percentiles: List<Double>,
    val seconds: List<Double>,
) {
    data class Standing(val value: Double, val isClamped: Boolean)

    /** 이 기록이 상위 몇 % 인지. 곡선 밖이면 가장자리 값에 고정하고 `isClamped` 가 참이다. */
    fun topPercent(forSeconds: Double): Standing {
        val first = seconds.first()
        val last = seconds.last()
        if (forSeconds <= first) return Standing(percentiles.first(), forSeconds < first)
        if (forSeconds >= last) return Standing(percentiles.last(), forSeconds > last)
        val index = seconds.indexOfFirst { it >= forSeconds }
        if (index <= 0) return Standing(percentiles.first(), false)
        val lower = seconds[index - 1]
        val upper = seconds[index]
        val fraction = if (upper > lower) (forSeconds - lower) / (upper - lower) else 0.0
        return Standing(
            percentiles[index - 1] + fraction * (percentiles[index] - percentiles[index - 1]),
            false,
        )
    }

    /** 상위 `percent` % 지점의 기록(초). 격자 밖이면 null. */
    fun secondsAtTopPercent(percent: Double): Double? {
        if (percent < percentiles.first() || percent > percentiles.last()) return null
        val index = percentiles.indexOfFirst { it >= percent }
        if (index < 0) return null
        if (index == 0) return seconds[0]
        val lowerP = percentiles[index - 1]
        val upperP = percentiles[index]
        val fraction = if (upperP > lowerP) (percent - lowerP) / (upperP - lowerP) else 0.0
        return seconds[index - 1] + fraction * (seconds[index] - seconds[index - 1])
    }

    companion object {
        /**
         * 길이가 다르거나 점이 둘 미만이면 null.
         *
         * 구간 기록 곡선은 표본이 적은 끝단에서 살짝 뒤집히는 일이 있다. 역방향 조회가 한 값으로
         * 정해지도록 누적 최댓값으로 단조 증가하게 만든다.
         */
        fun of(percentiles: List<Double>, seconds: List<Int>): PercentileCurve? {
            if (percentiles.size != seconds.size || percentiles.size < 2) return null
            var runningMax = Double.NEGATIVE_INFINITY
            val monotone = seconds.map { value ->
                runningMax = maxOf(runningMax, value.toDouble())
                runningMax
            }
            return PercentileCurve(percentiles, monotone)
        }
    }
}

/** 완주 기록이 실제 대회 참가자들 사이에서 어디쯤인지. */
data class LevelAssessment(
    val division: HyroxDivision,
    val finishSeconds: Double,
    /** 전체 참가자 중 상위 몇 %. */
    val overallTopPercent: Double,
    /** 데이터가 덮는 범위 밖이라 가장자리에 고정된 값인지. */
    val isOverallClamped: Boolean,
    val ageGroup: AgeGroupStanding?,
    val nextMilestone: Milestone?,
    /** 비교 대상 선수 수. */
    val athletes: Int?,
    val seasonLabel: String?,
    val datasetVersion: String,
) {
    data class AgeGroupStanding(
        /** 데이터의 연령대 표기 (예: `30-34`). */
        val label: String,
        val topPercent: Double,
        val isClamped: Boolean,
        /** 이 연령대 곡선을 만든 선수 수. */
        val athletes: Int,
    )

    /** 다음으로 넘을 만한 선. "상위 20% 까지 1:32 남음". */
    data class Milestone(
        val topPercent: Double,
        val finishSeconds: Double,
        /** 지금 기록에서 줄여야 하는 시간(초). 항상 양수. */
        val gapSeconds: Double,
    )
}

object LevelAssessor {

    /** 넘을 선으로 제시하는 상위 %. 큰 값부터. */
    val milestones: List<Double> = listOf(90.0, 75.0, 50.0, 30.0, 20.0, 10.0, 5.0, 1.0)

    /**
     * @param ageGroup 데이터의 연령대 표기. 없거나 그 연령대 곡선이 없으면 전체 순위만 낸다.
     * @return 데이터셋이 디비전을 모르거나 곡선이 비정상이면, 또는 실제 대회에서 나올 수 없는
     *   기록([MIN_PLAUSIBLE_FINISH_SECONDS] 미만)이면 null.
     */
    fun assess(finishSeconds: Double, dataset: PaceDataset, ageGroup: String? = null): LevelAssessment? {
        if (!isPlausibleFinish(finishSeconds)) return null
        val division = dataset.division ?: return null
        val overall = PercentileCurve.of(dataset.gridP, dataset.overallS) ?: return null
        val standing = overall.topPercent(finishSeconds)

        var ageStanding: LevelAssessment.AgeGroupStanding? = null
        if (ageGroup != null) {
            val group = dataset.ageGroups.firstOrNull { it.ageGroup == ageGroup }
            val curve = group?.let { PercentileCurve.of(it.gridP, it.overallS) }
            if (group != null && curve != null) {
                val result = curve.topPercent(finishSeconds)
                ageStanding = LevelAssessment.AgeGroupStanding(
                    label = group.ageGroup,
                    topPercent = result.value,
                    isClamped = result.isClamped,
                    athletes = group.n,
                )
            }
        }

        // 지금 순위보다 앞에 있는 선 가운데 가장 가까운 것.
        var milestone: LevelAssessment.Milestone? = null
        val target = milestones.firstOrNull { it < standing.value - 0.05 }
        if (target != null) {
            val seconds = overall.secondsAtTopPercent(target)
            if (seconds != null && seconds < finishSeconds) {
                milestone = LevelAssessment.Milestone(target, seconds, finishSeconds - seconds)
            }
        }

        return LevelAssessment(
            division = division,
            finishSeconds = finishSeconds,
            overallTopPercent = standing.value,
            isOverallClamped = standing.isClamped,
            ageGroup = ageStanding,
            nextMilestone = milestone,
            athletes = dataset.coverage.athletesWithFinishTime ?: dataset.coverage.athletesInBuckets,
            seasonLabel = dataset.coverage.seasonLabel,
            datasetVersion = dataset.datasetVersion,
        )
    }

    /** 데이터에 있는 연령대 표기 목록 (나이 순). */
    fun ageGroups(dataset: PaceDataset): List<String> =
        dataset.ageGroups.map { it.ageGroup }.sortedBy(::lowerBound)

    /** 나이에 해당하는 연령대 표기. 데이터에 그 구간이 없으면 null. */
    fun ageGroupForAge(age: Int, dataset: PaceDataset): String? =
        dataset.ageGroups.map { it.ageGroup }.firstOrNull { label ->
            val parts = label.split("-").mapNotNull { it.toIntOrNull() }
            when {
                parts.size == 2 -> age >= parts[0] && age <= parts[1]
                // "70+" 같은 열린 구간.
                label.endsWith("+") -> label.dropLast(1).toIntOrNull()?.let { age >= it } ?: false
                else -> false
            }
        }

    private fun lowerBound(label: String): Int =
        label.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
}

// MARK: - 약점 진단

/** 구간 하나가 내 완주 수준에 비해 어떤지. */
data class WeaknessItem(
    val kind: Kind,
    val actualSeconds: Double,
    /** 나와 같은 완주 기록을 낸 선수들의 이 구간 기록. */
    val expectedSeconds: Double,
    /** 이 구간 기록만 보면 상위 몇 % 수준인지. 완주 순위보다 크면 약점이다. */
    val levelTopPercent: Double,
) {
    sealed interface Kind {
        /** 러닝 8회 + 록스존 합계. 데이터가 둘을 합쳐서만 준다. */
        data object Running : Kind
        data class Station(val kind: StationKind) : Kind
    }

    /** 같은 수준 선수보다 더 쓴 시간(초). 음수면 강점. */
    val lostSeconds: Double get() = actualSeconds - expectedSeconds
}

data class WeaknessDiagnosis(
    val finishTopPercent: Double,
    /** 손실이 큰 순. */
    val items: List<WeaknessItem>,
) {
    /** 같은 수준 선수보다 느린 구간, 손실이 큰 순. */
    val weaknesses: List<WeaknessItem> get() = items.filter { it.lostSeconds >= THRESHOLD }

    /** 같은 수준 선수보다 빠른 구간, 이득이 큰 순. */
    val strengths: List<WeaknessItem>
        get() = items.filter { it.lostSeconds <= -THRESHOLD }.sortedBy { it.lostSeconds }

    /** 약점 구간을 같은 수준만큼만 해도 줄어드는 시간(초). */
    val recoverableSeconds: Double get() = weaknesses.sumOf { it.lostSeconds }

    companion object {
        /** 이보다 작은 차이는 측정 오차로 보고 약점·강점으로 부르지 않는다. */
        const val THRESHOLD: Double = 5.0
    }
}

object WeaknessDiagnoser {

    /** @return 공식 코스 그대로 완주한 기록이 아니면 null — 참조 데이터와 비교할 수 없다. */
    fun diagnose(workout: CompletedWorkout, dataset: PaceDataset): WeaknessDiagnosis? {
        if (!workout.isStandardHyroxCourse) return null
        val overall = PercentileCurve.of(dataset.gridP, dataset.overallS) ?: return null
        val stationKinds = workout.orderedStationKinds
        val stationRecords = workout.stationSegments
        if (stationKinds.size != stationRecords.size || stationRecords.isEmpty()) return null

        // 일시정지를 뺀 시간으로 비교한다. 구간 합과 순위가 같은 기준이어야 한다.
        val total = workout.segments.sumOf { it.activeSeconds }
        if (!isPlausibleFinish(total)) return null
        val finish = overall.topPercent(total).value

        val items = mutableListOf<WeaknessItem>()

        val runningActual = (workout.runSegments + workout.roxZoneSegments).sumOf { it.activeSeconds }
        val runCurve = PercentileCurve.of(dataset.gridP, dataset.components.runRoxS)
        val runExpected = runCurve?.secondsAtTopPercent(finish)
        if (runCurve != null && runExpected != null) {
            items += WeaknessItem(
                kind = WeaknessItem.Kind.Running,
                actualSeconds = runningActual,
                expectedSeconds = runExpected,
                levelTopPercent = runCurve.topPercent(runningActual).value,
            )
        }

        for ((kind, record) in stationKinds.zip(stationRecords)) {
            val values = dataset.components.seconds(kind) ?: return null
            val curve = PercentileCurve.of(dataset.gridP, values) ?: return null
            val expected = curve.secondsAtTopPercent(finish) ?: return null
            items += WeaknessItem(
                kind = WeaknessItem.Kind.Station(kind),
                actualSeconds = record.activeSeconds,
                expectedSeconds = expected,
                levelTopPercent = curve.topPercent(record.activeSeconds).value,
            )
        }

        return WeaknessDiagnosis(
            finishTopPercent = finish,
            items = items.sortedByDescending { it.lostSeconds },
        )
    }
}
