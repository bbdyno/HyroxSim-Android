package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamStrategyRecommenderTest {

    private fun reference(entry: TeamEntry, goal: Int = 4_500): TeamSplitReference {
        val dataset = PaceDataLoader.loadBundled().dataset(entry.referenceDivision)
        return TeamSplitReference.make(entry, dataset, goal)
    }

    private fun index(kind: StationKind) = StationKind.standardOrder.indexOf(kind)

    private fun preferences(pairs: Map<StationKind, Int>): List<Int?> = StationKind.standardOrder.map { pairs[it] }

    private fun assertRowsSumToOne(strategy: TeamStrategy) {
        assertEquals(8, strategy.stationShares.size)
        for (row in strategy.stationShares) assertEquals(1.0, row.sum(), 1e-9)
        assertEquals(1.0, strategy.memberLoadShares.sum(), 1e-9)
    }

    /** 기준 구성은 목표 시간과 정확히 맞는다 — 추천이 딛고 서는 전제. */
    @Test
    fun referenceAddsUpToTheGoal() {
        for (entry in listOf(TeamEntry.Doubles(HyroxDivision.MenOpenDouble), TeamEntry.Relay(RelayDivision.Mixed))) {
            val ref = reference(entry)
            assertEquals(4_500.0, ref.runRoxSeconds + ref.stationTotalSeconds, 1e-9)
        }
        assertTrue(reference(TeamEntry.Relay(RelayDivision.Men)).isEstimated)
    }

    // MARK: - 더블스

    @Test
    fun doublesWithNoInputIsEven() {
        val entry = TeamEntry.Doubles(HyroxDivision.MenOpenDouble)
        val strategy = TeamStrategyRecommender.recommend(entry, emptyList(), reference(entry))
        assertRowsSumToOne(strategy)
        for (row in strategy.stationShares) assertEquals(0.5, row[0], 1e-9)
        assertTrue(strategy.unhonoredStationIndices.isEmpty())
    }

    @Test
    fun doublesGivesTheStrongerPartnerTheLargerShare() {
        val entry = TeamEntry.Doubles(HyroxDivision.MixedDouble)
        val strategy = TeamStrategyRecommender.recommend(
            entry, preferences(mapOf(StationKind.SledPush to 1, StationKind.WallBalls to 0)), reference(entry),
        )
        assertRowsSumToOne(strategy)
        assertEquals(TeamStrategyRecommender.FAVORED_SHARE, strategy.stationShares[index(StationKind.SledPush)][1], 1e-9)
        assertEquals(TeamStrategyRecommender.FAVORED_SHARE, strategy.stationShares[index(StationKind.WallBalls)][0], 1e-9)
    }

    /** 한 사람이 여러 곳에서 강해도 일이 몰리지 않게, 강점 입력이 없던 스테이션에서 덜어 준다. */
    @Test
    fun doublesRebalancesUsingOnlyUnratedStations() {
        val entry = TeamEntry.Doubles(HyroxDivision.MenOpenDouble)
        val rated = mapOf(
            StationKind.SkiErg to 0, StationKind.SledPull to 0, StationKind.BurpeeBroadJumps to 0,
            StationKind.Rowing to 0, StationKind.WallBalls to 0,
        )
        val ref = reference(entry)
        val strategy = TeamStrategyRecommender.recommend(entry, preferences(rated), ref)
        assertRowsSumToOne(strategy)

        // 강점이 지정된 스테이션은 그대로.
        for (kind in rated.keys) {
            assertEquals("$kind", TeamStrategyRecommender.FAVORED_SHARE, strategy.stationShares[index(kind)][0], 1e-9)
        }
        // 지정 안 된 스테이션 중 적어도 하나는 B 쪽으로 넘어갔다.
        val unrated = listOf(StationKind.SledPush, StationKind.FarmersCarry, StationKind.SandbagLunges)
        assertTrue(unrated.any { strategy.stationShares[index(it)][0] < 0.5 - 1e-9 })
        // 어느 스테이션도 65:35 를 넘지 않는다.
        for (row in strategy.stationShares) assertTrue(row.max() <= TeamStrategyRecommender.FAVORED_SHARE + 1e-9)
        // 균형을 맞추기 전(5곳 × 65%)보다 A 의 부하가 줄었다.
        val naive = StationKind.standardOrder.sumOf { kind ->
            ref.seconds(kind) * (if (rated[kind] == 0) 0.65 else 0.5)
        } / ref.stationTotalSeconds
        assertTrue(strategy.memberLoadShares[0] < naive)
    }

    @Test
    fun doublesStaysWithinLoadLimitWhenItCan() {
        val entry = TeamEntry.Doubles(HyroxDivision.WomenOpenDouble)
        val strategy = TeamStrategyRecommender.recommend(
            entry,
            preferences(mapOf(StationKind.SkiErg to 0, StationKind.Rowing to 0, StationKind.WallBalls to 0)),
            reference(entry),
        )
        assertTrue(strategy.memberLoadShares.max() <= TeamStrategyRecommender.MAX_LOAD_SHARE + 1e-9)
    }

    @Test
    fun outOfRangeInputIsTreatedAsNoPreference() {
        val entry = TeamEntry.Doubles(HyroxDivision.MenOpenDouble)
        val strategy = TeamStrategyRecommender.recommend(entry, listOf(7, -1, 2), reference(entry))
        for (row in strategy.stationShares) assertEquals(0.5, row[0], 1e-9)
    }

    // MARK: - 릴레이

    private fun owners(strategy: TeamStrategy): List<Int> =
        strategy.stationShares.map { row -> row.indexOfFirst { it >= 0.999 } }

    @Test
    fun relayWithNoInputKeepsTheDefaultRotation() {
        val entry = TeamEntry.Relay(RelayDivision.Men)
        val strategy = TeamStrategyRecommender.recommend(entry, emptyList(), reference(entry))
        assertRowsSumToOne(strategy)
        val assigned = owners(strategy)
        for (slot in 0 until 4) assertEquals("two legs each", 2, assigned.count { it == slot })
    }

    @Test
    fun relayHonoursPreferencesWithTwoLegsEach() {
        val entry = TeamEntry.Relay(RelayDivision.Mixed)
        val wanted = mapOf(
            StationKind.SledPush to 3, StationKind.SledPull to 3, StationKind.WallBalls to 0, StationKind.SkiErg to 1,
        )
        val strategy = TeamStrategyRecommender.recommend(entry, preferences(wanted), reference(entry))
        assertRowsSumToOne(strategy)
        val assigned = owners(strategy)
        for ((kind, slot) in wanted) assertEquals("$kind", slot, assigned[index(kind)])
        for (slot in 0 until 4) assertEquals(2, assigned.count { it == slot })
        assertTrue(strategy.unhonoredStationIndices.isEmpty())
    }

    /** 한 사람을 세 군데에 지목하면 두 군데만 들어줄 수 있다 — 못 들어준 곳을 알려 준다. */
    @Test
    fun relayReportsPreferencesItCouldNotHonour() {
        val entry = TeamEntry.Relay(RelayDivision.Women)
        val strategy = TeamStrategyRecommender.recommend(
            entry,
            preferences(mapOf(StationKind.SledPush to 2, StationKind.SledPull to 2, StationKind.FarmersCarry to 2)),
            reference(entry),
        )
        val assigned = owners(strategy)
        assertEquals(2, assigned.count { it == 2 })
        assertEquals(1, strategy.unhonoredStationIndices.size)
        val missed = strategy.unhonoredStationIndices[0]
        assertTrue(missed in listOf(index(StationKind.SledPush), index(StationKind.SledPull), index(StationKind.FarmersCarry)))
        assertNotEquals(2, assigned[missed])
    }

    // MARK: - 계획에 적용

    @Test
    fun recommendationAppliesToAPlan() {
        val entry = TeamEntry.Doubles(HyroxDivision.MenOpenDouble)
        val ref = reference(entry)
        val strategy = TeamStrategyRecommender.recommend(entry, preferences(mapOf(StationKind.Rowing to 1)), ref)
        val plan = TeamSplitPlan.balanced(entry, 4_500.0).settingStationShares(strategy.stationShares)

        assertEquals(0.65, plan.share(index(StationKind.Rowing), 1), 1e-9)
        assertFalse(plan.isBalanced)
        val result = TeamSplitCalculator.result(plan, ref)
        assertEquals(2, result.members.size)
    }
}
