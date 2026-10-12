package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.StationKind

/** 한 사람이 한 스테이션에서 맡은 몫. */
data class TeamStationLoad(
    /** 코스 순서(0...7). */
    val stationIndex: Int,
    val station: StationKind,
    /** 이 사람이 맡은 비율(0...1). */
    val share: Double,
    /** 그 비율에 해당하는 시간(초). */
    val seconds: Double,
)

/** 한 사람의 총 부하. */
data class TeamMemberLoad(
    val slot: Int,
    val name: String,
    /** 맡은 스테이션 작업 시간 합. */
    val stationSeconds: Double,
    /** 직접 뛰는 러닝 시간. 더블스는 0 — 런은 둘이 함께라 분담 대상이 아니다. */
    val runSeconds: Double,
    /** 몫이 있는 스테이션만, 코스 순서대로. */
    val stations: List<TeamStationLoad>,
    /**
     * 팀이 움직이는 동안 이 사람이 쉬는 시간.
     *
     * 더블스는 파트너가 스테이션을 처리하는 동안이 곧 휴식이다(런은 함께 뛰므로 제외).
     * 릴레이는 자기 구간이 아닌 나머지 전부가 휴식이다.
     */
    val restSeconds: Double,
) {
    /** 실제로 몸을 쓰는 시간 합. */
    val totalSeconds: Double get() = stationSeconds + runSeconds
}

/** 분담 계산 결과. */
data class TeamSplitResult(
    val members: List<TeamMemberLoad>,
    val reference: TeamSplitReference,
    /** 둘이 함께 뛰는 시간(더블스). 릴레이는 0 — 런도 나눠 뛴다. */
    val sharedRunRoxSeconds: Double,
    /**
     * 팀 예상 완주 시간.
     *
     * 분담을 바꿔도 이 값은 변하지 않는다. 코스에서 해야 할 일의 총량은 그대로이고,
     * 달라지는 것은 *누가* 하느냐뿐이기 때문이다. 목표 시간을 바꾸면 따라 움직인다.
     */
    val projectedTotalSeconds: Double,
    /** 가장 많이 맡은 사람과 가장 적게 맡은 사람의 작업 시간 차이. */
    val imbalanceSeconds: Double,
    /**
     * 스테이션 작업량에서 한 사람이 가진 가장 큰 비중(0...1).
     * 더블스 50 : 50 이면 0.5, 한 명이 전부 맡으면 1.0.
     */
    val peakStationShare: Double,
) {
    /** 스테이션 작업 시간 합(팀 전체). */
    val teamStationSeconds: Double get() = members.sumOf { it.stationSeconds }
}

/**
 * 분담 계획을 사람별 부하로 바꾼다.
 *
 * 순수 함수다. 시계도 저장소도 읽지 않고, 같은 입력에는 항상 같은 값을 낸다.
 *
 * 규칙을 그대로 옮긴 부분:
 * - **더블스**: 스테이션만 나눈다. 런은 둘이 함께 뛰어야 하므로(앞서 가면 1분 페널티,
 *   3회 초과 시 실격) 러닝 시간은 누구의 몫으로도 넣지 않고 `sharedRunRoxSeconds` 로 뺀다.
 * - **릴레이**: 1인당 2 × (1 km + 스테이션). 구간을 맡으면 그 구간의 런도 같이 맡으므로
 *   러닝 시간이 스테이션 비율을 그대로 따라간다.
 */
object TeamSplitCalculator {

    fun result(plan: TeamSplitPlan, reference: TeamSplitReference): TeamSplitResult {
        val stations = StationKind.standardOrder
        val splitsRunning = plan.entry.format.splitsRunning
        val runPerLeg = if (splitsRunning) reference.runRoxSecondsPerLeg else 0.0
        val count = plan.memberCount

        val stationTotals = DoubleArray(count)
        val runTotals = DoubleArray(count)
        val breakdowns = List(count) { mutableListOf<TeamStationLoad>() }

        stations.forEachIndexed { index, station ->
            val stationSeconds = reference.seconds(station)
            for (slot in 0 until count) {
                val share = plan.share(index, slot)
                if (share <= 0) continue
                val seconds = stationSeconds * share
                stationTotals[slot] += seconds
                runTotals[slot] += runPerLeg * share
                breakdowns[slot] += TeamStationLoad(index, station, share, seconds)
            }
        }

        val teamStationSeconds = stationTotals.sum()

        val members = (0 until count).map { slot ->
            val own = stationTotals[slot] + runTotals[slot]
            // 더블스: 파트너가 스테이션을 처리하는 동안이 휴식. 런은 함께 뛰므로 빠진다.
            // 릴레이: 코스 전체에서 내 구간을 뺀 나머지가 휴식.
            val rest = if (splitsRunning) maxOf(0.0, reference.totalSeconds - own)
            else maxOf(0.0, teamStationSeconds - stationTotals[slot])
            TeamMemberLoad(
                slot = slot,
                name = plan.name(slot),
                stationSeconds = stationTotals[slot],
                runSeconds = runTotals[slot],
                stations = breakdowns[slot].toList(),
                restSeconds = rest,
            )
        }

        val loads = members.map { it.totalSeconds }
        val imbalance = (loads.maxOrNull() ?: 0.0) - (loads.minOrNull() ?: 0.0)
        val peakShare = if (teamStationSeconds > 0) (stationTotals.maxOrNull() ?: 0.0) / teamStationSeconds else 0.0

        return TeamSplitResult(
            members = members,
            reference = reference,
            sharedRunRoxSeconds = if (splitsRunning) 0.0 else reference.runRoxSeconds,
            projectedTotalSeconds = reference.runRoxSeconds + teamStationSeconds,
            imbalanceSeconds = imbalance,
            peakStationShare = peakShare,
        )
    }
}
