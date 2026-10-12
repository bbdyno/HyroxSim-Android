package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlin.math.abs

/** 추천된 스테이션 분담. */
data class TeamStrategy(
    /** 바깥은 공식 스테이션 순서, 안쪽은 팀원 순서. 각 줄의 합은 1. */
    val stationShares: List<List<Double>>,
    /**
     * 스테이션별로 "이 사람이 강하다" 는 입력이 반영됐는지. 입력이 없던 스테이션은 true.
     * 릴레이는 1인당 2구간이라, 한 사람을 세 군데 이상에 지목하면 다 들어줄 수 없다.
     */
    val honored: List<Boolean>,
    /** 팀원별 스테이션 시간 비중(합 = 1). */
    val memberLoadShares: List<Double>,
) {
    val unhonoredStationIndices: List<Int> get() = honored.indices.filter { !honored[it] }
}

/**
 * 팀원의 강점에 맞춰 스테이션 분담을 추천한다.
 *
 * 입력은 스테이션마다 "누가 더 강한가" 하나뿐이다(없어도 된다). 개인별 기록을 받지 않는
 * 이유: 파트너의 스테이션 기록을 아는 사용자는 드물고, 모르는 숫자를 넣게 하면 추천이
 * 그럴듯하기만 한 값이 된다.
 */
object TeamStrategyRecommender {

    /** 더블스에서 강한 쪽이 가져가는 비율. */
    const val FAVORED_SHARE = 0.65
    /** 더블스에서 한 사람의 스테이션 시간 비중이 이 값을 넘지 않게 맞춘다. */
    const val MAX_LOAD_SHARE = 0.55
    private const val BALANCE_STEP = 0.05

    /**
     * @param strongerSlot 공식 스테이션 순서대로, 더 강한 팀원의 순번. 비슷하면 null.
     *   길이가 모자라면 null 로 채우고, 범위를 벗어난 순번은 null 로 본다.
     */
    fun recommend(entry: TeamEntry, strongerSlot: List<Int?>, reference: TeamSplitReference): TeamStrategy {
        val stations = StationKind.standardOrder
        val count = entry.memberCount
        val preferences = stations.indices.map { index ->
            strongerSlot.getOrNull(index)?.takeIf { it in 0 until count }
        }
        val seconds = stations.map { reference.seconds(it) }
        return when (entry.format) {
            TeamFormat.Doubles -> doubles(preferences, seconds)
            TeamFormat.Relay -> relay(preferences, seconds, count)
        }
    }

    private fun doubles(preferences: List<Int?>, seconds: List<Double>): TeamStrategy {
        // shareA[i] = 0번 팀원의 비율.
        val shareA = preferences.map { slot ->
            when (slot) {
                0 -> FAVORED_SHARE
                1 -> 1 - FAVORED_SHARE
                else -> 0.5
            }
        }.toMutableList()
        val total = seconds.sum()

        fun loadA(): Double =
            if (total > 0) shareA.zip(seconds).sumOf { (share, s) -> share * s } / total else 0.5

        // 강점대로만 나누면 한쪽에 일이 몰릴 수 있다. 강점 입력이 없던 스테이션부터, 긴 스테이션
        // 순으로 조금씩 넘겨 균형을 맞춘다. 강점이 지정된 스테이션은 건드리지 않는다.
        val adjustable = preferences.indices
            .filter { preferences[it] == null }
            .sortedByDescending { seconds[it] }
        var guardCounter = 0
        while (guardCounter < 200) {
            guardCounter += 1
            val load = loadA()
            val overloadedIsA = load > MAX_LOAD_SHARE
            val overloadedIsB = (1 - load) > MAX_LOAD_SHARE
            if (!overloadedIsA && !overloadedIsB) break
            val direction = if (overloadedIsA) -1.0 else 1.0
            // 한 바퀴에 한 스테이션만 한 칸 옮긴다 — 지나치게 넘어가지 않도록.
            val index = adjustable.firstOrNull { i ->
                val next = shareA[i] + direction * BALANCE_STEP
                next >= (1 - FAVORED_SHARE) - 1e-9 && next <= FAVORED_SHARE + 1e-9
            } ?: break
            shareA[index] += direction * BALANCE_STEP
        }

        val load = loadA()
        return TeamStrategy(
            stationShares = shareA.map { listOf(it, 1 - it) },
            honored = List(preferences.size) { true },
            memberLoadShares = listOf(load, 1 - load),
        )
    }

    private data class Score(val honored: Int, val spread: Double, val drift: Int)

    /**
     * 8개 구간을 4명에게 2개씩. 강점 입력을 최대한 많이 들어주고, 동률이면 부하가 고른 쪽,
     * 그래도 동률이면 기본 순번(1·2·3·4·1·2·3·4)에 가까운 쪽을 고른다.
     */
    private fun relay(preferences: List<Int?>, seconds: List<Double>, memberCount: Int): TeamStrategy {
        val stationCount = preferences.size
        val perMember = stationCount / memberCount
        var best = List(stationCount) { it % memberCount }
        var bestScore = score(best, preferences, seconds, memberCount)

        val current = IntArray(stationCount)
        val used = IntArray(memberCount)

        fun search(index: Int) {
            if (index == stationCount) {
                val candidate = score(current.toList(), preferences, seconds, memberCount)
                if (isBetter(candidate, bestScore)) {
                    best = current.toList()
                    bestScore = candidate
                }
                return
            }
            for (slot in 0 until memberCount) {
                if (used[slot] >= perMember) continue
                current[index] = slot
                used[slot] += 1
                search(index + 1)
                used[slot] -= 1
            }
        }
        search(0)

        val total = seconds.sum()
        val loads = DoubleArray(memberCount)
        best.forEachIndexed { index, slot -> loads[slot] += seconds[index] }
        return TeamStrategy(
            stationShares = best.map { oneHot(it, memberCount) },
            honored = preferences.indices.map { preferences[it] == null || preferences[it] == best[it] },
            memberLoadShares = loads.map { if (total > 0) it / total else 1.0 / memberCount },
        )
    }

    fun oneHot(owner: Int, memberCount: Int): List<Double> {
        val clamped = owner.coerceIn(0, memberCount - 1)
        return List(memberCount) { if (it == clamped) 1.0 else 0.0 }
    }

    private fun score(assignment: List<Int>, preferences: List<Int?>, seconds: List<Double>, memberCount: Int): Score {
        var honored = 0
        var drift = 0
        val loads = DoubleArray(memberCount)
        assignment.forEachIndexed { index, slot ->
            if (preferences[index] == slot) honored += 1
            if (slot != index % memberCount) drift += 1
            loads[slot] += seconds[index]
        }
        return Score(honored, loads.max() - loads.min(), drift)
    }

    private fun isBetter(a: Score, b: Score): Boolean {
        if (a.honored != b.honored) return a.honored > b.honored
        if (abs(a.spread - b.spread) > 0.5) return a.spread < b.spread
        return a.drift < b.drift
    }
}
