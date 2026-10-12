package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * 더블스·릴레이 팀의 스테이션 분담 계획.
 *
 * 값 타입이고 계산을 갖지 않는다. 실제 시간 배분은 `TeamSplitCalculator` 가
 * `TeamSplitReference`(목표 시간에 해당하는 구간 구성)와 함께 순수 함수로 계산한다.
 *
 * 불변식: `stationShares` 는 `StationKind.standardOrder` 와 같은 길이(8)이고, 각 줄은 팀원
 * 수만큼의 값을 가지며 합이 정확히 1 이다. 생성자가 감춰져 있고 모든 생성·수정·복원 경로가
 * 정규화를 지나므로 이 불변식은 깨질 수 없다.
 */
@Serializable(with = TeamSplitPlanSerializer::class)
class TeamSplitPlan private constructor(
    val entry: TeamEntry,
    /** 팀 목표 완주 시간(초). */
    val goalTotalSeconds: Double,
    /** 팀원 표시 이름. 팀원 수와 길이가 같다. */
    val memberNames: List<String>,
    /** 스테이션별 분담 비율. 바깥은 공식 스테이션 순서, 안쪽은 팀원 순서. */
    val stationShares: List<List<Double>>,
) {
    // MARK: - 조회

    val memberCount: Int get() = entry.memberCount

    fun name(slot: Int): String = memberNames.getOrNull(slot) ?: TeamEntry.defaultMemberName(slot)

    /** `stationIndex` 번째 스테이션에서 `slot` 번 팀원이 맡은 비율(0...1). */
    fun share(stationIndex: Int, slot: Int): Double =
        stationShares.getOrNull(stationIndex)?.getOrNull(slot) ?: 0.0

    /** 릴레이에서 한 구간을 통째로 맡은 팀원. 나눠 맡았으면 null. */
    fun owner(stationIndex: Int): Int? =
        stationShares.getOrNull(stationIndex)?.indexOfFirst { it >= 0.999 }?.takeIf { it >= 0 }

    /** 기본 분담과 같은지. 화면의 "되돌리기" 버튼 상태에 쓴다. */
    val isBalanced: Boolean
        get() = stationShares == normalizedShares(defaultShares(entry), memberCount)

    // MARK: - 수정

    /**
     * 한 스테이션에서 `slot` 번 팀원의 비율을 바꾼다.
     *
     * 남은 몫은 나머지 팀원이 **지금 비율대로** 나눠 갖는다. 나머지가 전부 0 이면 균등 배분한다.
     * 2 인 더블스에서는 자연히 "상대는 1 − x" 가 된다.
     */
    fun settingShare(share: Double, stationIndex: Int, slot: Int): TeamSplitPlan {
        val current = stationShares.getOrNull(stationIndex) ?: return this
        if (slot !in current.indices) return this

        val row = current.toMutableList()
        // NaN 은 Swift 의 min(max(0, x), 1) 과 같이 0 으로 떨어진다.
        val target = if (share.isNaN()) 0.0 else share.coerceIn(0.0, 1.0)
        val remainder = 1 - target

        val others = row.indices.filter { it != slot }
        val othersTotal = others.sumOf { row[it] }
        for (index in others) {
            row[index] = if (othersTotal > 0) row[index] / othersTotal * remainder else remainder / others.size
        }
        row[slot] = target

        return withShares(stationShares.replacing(stationIndex, normalizedRow(row, memberCount)))
    }

    /** 한 구간을 `slot` 번 팀원에게 통째로 넘긴다 (릴레이 구간 배정). */
    fun assigning(stationIndex: Int, slot: Int): TeamSplitPlan {
        if (stationIndex !in stationShares.indices) return this
        return withShares(stationShares.replacing(stationIndex, TeamStrategyRecommender.oneHot(slot, memberCount)))
    }

    /** 분담 전체를 한 번에 바꾼다 (추천 적용). 불변식은 여기서도 정규화로 지킨다. */
    fun settingStationShares(shares: List<List<Double>>): TeamSplitPlan =
        withShares(normalizedShares(shares, memberCount))

    /** 모든 스테이션을 기본 분담으로 되돌린다. */
    fun resettingToBalanced(): TeamSplitPlan = withShares(normalizedShares(defaultShares(entry), memberCount))

    fun settingGoalTotalSeconds(seconds: Double): TeamSplitPlan =
        TeamSplitPlan(entry, nonNegative(seconds), memberNames, stationShares)

    /** 팀원 이름을 바꾼다. 모자라면 기본 이름(A · B · C · D)으로 채우고 남으면 자른다. */
    fun settingMemberNames(names: List<String>): TeamSplitPlan =
        TeamSplitPlan(entry, goalTotalSeconds, normalizedNames(names, entry), stationShares)

    private fun withShares(shares: List<List<Double>>) = TeamSplitPlan(entry, goalTotalSeconds, memberNames, shares)

    // MARK: - 값 동등성

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is TeamSplitPlan && entry == other.entry && goalTotalSeconds == other.goalTotalSeconds &&
                memberNames == other.memberNames && stationShares == other.stationShares
            )

    override fun hashCode(): Int {
        var result = entry.hashCode()
        result = 31 * result + goalTotalSeconds.hashCode()
        result = 31 * result + memberNames.hashCode()
        result = 31 * result + stationShares.hashCode()
        return result
    }

    override fun toString(): String =
        "TeamSplitPlan(entry=$entry, goalTotalSeconds=$goalTotalSeconds, memberNames=$memberNames, stationShares=$stationShares)"

    companion object {
        /** 공식 스테이션 수. */
        val STATION_COUNT: Int = StationKind.standardOrder.size

        /**
         * 지정 생성 경로. 이름이 모자라면 기본 이름으로 채우고, 분담은 항상 정규화한다.
         * `memberNames` / `stationShares` 를 비우면 기본 이름 · 기본 분담이 된다.
         */
        operator fun invoke(
            entry: TeamEntry,
            goalTotalSeconds: Double,
            memberNames: List<String>? = null,
            stationShares: List<List<Double>>? = null,
        ): TeamSplitPlan = TeamSplitPlan(
            entry = entry,
            goalTotalSeconds = nonNegative(goalTotalSeconds),
            memberNames = normalizedNames(memberNames ?: entry.defaultMemberNames, entry),
            stationShares = normalizedShares(stationShares ?: defaultShares(entry), entry.memberCount),
        )

        /**
         * 기본 분담으로 만든 계획.
         * - 더블스: 모든 스테이션 50 : 50.
         * - 릴레이: 1 · 2 · 3 · 4 번이 차례로 한 구간씩, 두 바퀴 (1인당 2구간).
         */
        fun balanced(entry: TeamEntry, goalTotalSeconds: Double): TeamSplitPlan = invoke(entry, goalTotalSeconds)

        private fun nonNegative(seconds: Double): Double = if (seconds.isNaN()) 0.0 else maxOf(0.0, seconds)

        private fun normalizedNames(names: List<String>, entry: TeamEntry): List<String> {
            val count = entry.memberCount
            val filled = names + (names.size until count).map(TeamEntry::defaultMemberName)
            return filled.take(count)
        }

        private fun defaultShares(entry: TeamEntry): List<List<Double>> {
            val count = entry.memberCount
            return when (entry.format) {
                TeamFormat.Doubles -> List(STATION_COUNT) { List(count) { 1.0 / count } }
                // 릴레이는 한 구간을 한 사람이 통째로 맡는다. 순번대로 돌면 1인당 정확히 2구간.
                TeamFormat.Relay -> List(STATION_COUNT) { TeamStrategyRecommender.oneHot(it % count, count) }
            }
        }

        private fun normalizedShares(shares: List<List<Double>>, memberCount: Int): List<List<Double>> =
            List(STATION_COUNT) { normalizedRow(shares.getOrNull(it).orEmpty(), memberCount) }

        /**
         * 한 줄을 "길이 = 팀원 수, 값 0...1, 합 = 1" 로 맞춘다.
         *
         * 음수·NaN·모자라거나 남는 칸은 전부 여기서 정리된다. 합이 0 이면 균등 분배로 떨어뜨린다.
         */
        private fun normalizedRow(row: List<Double>, memberCount: Int): List<Double> {
            if (memberCount <= 0) return emptyList()
            val values = List(memberCount) { index ->
                val value = row.getOrNull(index) ?: 0.0
                if (value.isFinite()) maxOf(0.0, value) else 0.0
            }
            val total = values.sum()
            if (total <= 0) return List(memberCount) { 1.0 / memberCount }
            return values.map { it / total }
        }

        private fun <T> List<T>.replacing(index: Int, value: T): List<T> =
            toMutableList().also { it[index] = value }
    }
}

/** 저장 모양. 필드 이름은 iOS `TeamSplitPlan` 의 Codable 키와 같다. */
@Serializable
private data class TeamSplitPlanSurrogate(
    val entry: TeamEntry,
    val goalTotalSeconds: Double,
    val memberNames: List<String>? = null,
    val stationShares: List<List<Double>>? = null,
)

/** 저장된 값이 불변식을 만족한다고 믿지 않는다 — 복원은 항상 지정 생성 경로를 통과시킨다. */
internal object TeamSplitPlanSerializer : KSerializer<TeamSplitPlan> {
    private val delegate = TeamSplitPlanSurrogate.serializer()

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: TeamSplitPlan) = encoder.encodeSerializableValue(
        delegate,
        TeamSplitPlanSurrogate(value.entry, value.goalTotalSeconds, value.memberNames, value.stationShares),
    )

    override fun deserialize(decoder: Decoder): TeamSplitPlan {
        val stored = decoder.decodeSerializableValue(delegate)
        return TeamSplitPlan.invoke(stored.entry, stored.goalTotalSeconds, stored.memberNames, stored.stationShares)
    }
}
