package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceComponentSplit
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import com.bbdyno.hyroxsim.core.domain.pace.PaceInterpolation

/**
 * 팀 목표 시간에 해당하는 코스 구성 — "이 시간에 들어오려면 각 구간에 몇 초씩 쓰는가".
 *
 * 불변식: `runRoxSeconds + 스테이션 8종 합 == totalSeconds`.
 */
data class TeamSplitReference(
    /** 팀 목표 완주 시간(초). */
    val totalSeconds: Double,
    /** 러닝 8회 + 록스존 전환을 합친 시간. */
    val runRoxSeconds: Double,
    /** 공식 8개 스테이션의 예상 소요 시간. */
    val stationSeconds: Map<StationKind, Double>,
    /** 구성을 빌려 온 디비전. */
    val division: HyroxDivision,
    /** 기록 표에서 그대로 읽지 못하고 비율로 늘린 값인지. 릴레이는 항상 true. */
    val isEstimated: Boolean,
) {
    val stationTotalSeconds: Double get() = StationKind.standardOrder.sumOf { stationSeconds[it] ?: 0.0 }

    fun seconds(station: StationKind): Double = stationSeconds[station] ?: 0.0

    /** 릴레이 한 구간(1 km + 전환)의 러닝 시간. */
    val runRoxSecondsPerLeg: Double get() = runRoxSeconds / StationKind.standardOrder.size

    companion object {
        /** 릴레이 구성을 빌려 올 퍼센타일 (중앙값에 고정). */
        const val RELAY_SHAPE_PERCENTILE = 50.0

        /**
         * 팀 목표 시간에 해당하는 구성을 만든다.
         * - 더블스: 자기 디비전 표에서 목표 시간의 구성을 읽는다. 표 밖이면 추정값.
         * - 릴레이: 표가 없으므로 중앙값 구성 비율을 목표에 맞춰 늘린다. 항상 추정값.
         */
        fun make(entry: TeamEntry, dataset: PaceDataset, goalSeconds: Int): TeamSplitReference {
            val goal = maxOf(1, goalSeconds)
            return when (entry.format) {
                TeamFormat.Doubles -> scaled(
                    dataset.componentsForGoalSeconds(goal), goal, entry.referenceDivision,
                    isEstimated = !dataset.coversGoalSeconds(goal),
                )
                TeamFormat.Relay -> scaled(
                    dataset.componentsAtPercentile(RELAY_SHAPE_PERCENTILE), goal, entry.referenceDivision,
                    isEstimated = true,
                )
            }
        }

        /** 구간 구성을 목표 시간에 비례해서 늘린다. 합이 목표와 정확히 같아지게 반올림한다. */
        internal fun scaled(
            split: PaceComponentSplit,
            totalSeconds: Int,
            division: HyroxDivision,
            isEstimated: Boolean,
        ): TeamSplitReference {
            val stations = StationKind.standardOrder
            val source = split.overallSeconds
            val factor = if (source > 0) totalSeconds.toDouble() / source else 0.0

            val exact = mutableListOf(split.runRoxSeconds * factor)
            for (station in stations) exact += (split.seconds(station) ?: 0) * factor
            val apportioned = PaceInterpolation.apportion(exact, totalSeconds)

            val stationSeconds = stations.mapIndexedNotNull { offset, station ->
                apportioned.getOrNull(offset + 1)?.let { station to it.toDouble() }
            }.toMap()

            return TeamSplitReference(
                totalSeconds = totalSeconds.toDouble(),
                runRoxSeconds = (apportioned.firstOrNull() ?: 0).toDouble(),
                stationSeconds = stationSeconds,
                division = division,
                isEstimated = isEstimated,
            )
        }
    }
}
