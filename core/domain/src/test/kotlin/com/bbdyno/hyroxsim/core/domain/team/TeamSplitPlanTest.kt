package com.bbdyno.hyroxsim.core.domain.team

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import com.bbdyno.hyroxsim.core.domain.pace.PaceDatasetComponents
import com.bbdyno.hyroxsim.core.domain.pace.standardStationDataKeys
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 더블스·릴레이 분담 (iOS `TeamSplitPlanTests`). */
class TeamSplitPlanTest {

    /** 보기 좋은 숫자로 맞춘 표: 목표 4500초 = 러닝+록스존 3500 + 스테이션 8 × 125. */
    private val goalSeconds = 4500

    private fun dataset(divisionKey: String) = PaceDataset(
        schemaVersion = 4,
        datasetVersion = "2026.09.15",
        divisionKey = divisionKey,
        gridP = listOf(10.0, 50.0, 90.0),
        overallS = listOf(3600, 4500, 5400),
        components = PaceDatasetComponents(
            runRoxS = listOf(2800, 3500, 4200),
            // 스테이션 8종이 같은 곡선이라 합이 800/1000/1200 이다.
            stationsS = standardStationDataKeys.associateWith { listOf(100, 125, 150) },
        ),
    )

    private fun reference(entry: TeamEntry, goal: Int = goalSeconds): TeamSplitReference =
        TeamSplitReference.make(entry, dataset(entry.referenceDivision.raw), goal)

    private fun result(plan: TeamSplitPlan): TeamSplitResult =
        TeamSplitCalculator.result(plan, reference(plan.entry))

    private fun doubles(division: HyroxDivision = HyroxDivision.MenOpenDouble) = TeamEntry.Doubles(division)

    // MARK: 기준 구성

    /** 구성 합은 언제나 목표와 정확히 같다 — 반올림이 새면 화면의 합계가 목표와 어긋난다. */
    @Test
    fun referenceComponentsAddUpToTheGoal() {
        for (goal in listOf(3000, 4500, 5400, 7200)) {
            val value = reference(doubles(), goal)
            assertEquals("goal $goal", goal.toDouble(), value.runRoxSeconds + value.stationTotalSeconds, 0.001)
            assertEquals(goal.toDouble(), value.totalSeconds, 0.001)
        }
    }

    @Test
    fun referenceReadsTheDoublesTableWhenItCoversTheGoal() {
        val value = reference(doubles())
        assertFalse(value.isEstimated)
        assertEquals(3500.0, value.runRoxSeconds, 0.001)
        assertEquals(125.0, value.seconds(StationKind.WallBalls), 0.001)
        assertEquals(1000.0, value.stationTotalSeconds, 0.001)
    }

    /** 표 밖의 목표와 릴레이는 비율로 늘린 값이라 항상 추정으로 표시한다. */
    @Test
    fun outOfRangeGoalsAndRelayAreMarkedEstimated() {
        assertTrue(reference(doubles(), 2400).isEstimated)
        assertTrue(reference(TeamEntry.Relay(RelayDivision.Men)).isEstimated)
    }

    /** 목표를 늘리면 모든 구간이 같이 늘어난다(단조). */
    @Test
    fun scalingIsMonotone() {
        val slower = reference(TeamEntry.Relay(RelayDivision.Men), 5400)
        val faster = reference(TeamEntry.Relay(RelayDivision.Men), 3600)
        assertTrue(slower.runRoxSeconds > faster.runRoxSeconds)
        for (station in StationKind.standardOrder) {
            assertTrue("$station", slower.seconds(station) > faster.seconds(station))
        }
    }

    // MARK: 더블스

    @Test
    fun doublesDefaultsToFiftyFifty() {
        val plan = TeamSplitPlan.balanced(doubles(), goalSeconds.toDouble())
        assertTrue(plan.isBalanced)
        assertEquals(2, plan.memberCount)
        for (index in 0 until TeamSplitPlan.STATION_COUNT) {
            assertEquals(0.5, plan.share(index, 0), 0.0001)
            assertEquals(0.5, plan.share(index, 1), 0.0001)
        }

        val value = result(plan)
        assertEquals(2, value.members.size)
        assertEquals(500.0, value.members[0].stationSeconds, 0.001)
        assertEquals(500.0, value.members[1].stationSeconds, 0.001)
        assertEquals(0.0, value.imbalanceSeconds, 0.001)
        assertEquals(0.5, value.peakStationShare, 0.0001)
    }

    /** 런은 나누지 않는다 — 함께 뛰어야 하므로 누구의 몫도 아니다. */
    @Test
    fun doublesRunningIsSharedNotSplit() {
        val value = result(TeamSplitPlan.balanced(doubles(HyroxDivision.MixedDouble), goalSeconds.toDouble()))
        assertEquals(3500.0, value.sharedRunRoxSeconds, 0.001)
        assertTrue(value.members.all { it.runSeconds == 0.0 })
        // 파트너가 스테이션을 처리하는 동안이 곧 휴식이다.
        assertEquals(500.0, value.members[0].restSeconds, 0.001)
    }

    /** 한쪽으로 몰면 그 사람 부하만 늘고, 팀 합계는 그대로다. */
    @Test
    fun skewedSplitMovesLoadWithoutChangingTheTotal() {
        val balanced = TeamSplitPlan.balanced(doubles(), goalSeconds.toDouble())
        // 슬레드 푸시(스테이션 2번)를 A 가 80 % 맡는다.
        val skewed = balanced.settingShare(0.8, stationIndex = 1, slot = 0)

        assertFalse(skewed.isBalanced)
        assertEquals(0.8, skewed.share(1, 0), 0.0001)
        assertEquals(0.2, skewed.share(1, 1), 0.0001)
        // 건드리지 않은 스테이션은 그대로 50 : 50.
        assertEquals(0.5, skewed.share(0, 0), 0.0001)
        // 원본은 바뀌지 않는다.
        assertTrue(balanced.isBalanced)

        val value = result(skewed)
        assertEquals(537.5, value.members[0].stationSeconds, 0.001)
        assertEquals(462.5, value.members[1].stationSeconds, 0.001)
        assertEquals(75.0, value.imbalanceSeconds, 0.001)
        assertEquals(1000.0, value.teamStationSeconds, 0.001)
        assertEquals(goalSeconds.toDouble(), value.projectedTotalSeconds, 0.001)
    }

    /** 한 명이 전부 맡아도 합계는 변하지 않는다 — 달라지는 건 누가 하느냐뿐이다. */
    @Test
    fun oneSidedSplitKeepsTheTeamTotal() {
        var plan = TeamSplitPlan.balanced(doubles(), goalSeconds.toDouble())
        for (index in 0 until TeamSplitPlan.STATION_COUNT) {
            plan = plan.settingShare(1.0, stationIndex = index, slot = 0)
        }

        val value = result(plan)
        assertEquals(1000.0, value.members[0].stationSeconds, 0.001)
        assertEquals(0.0, value.members[1].stationSeconds, 0.001)
        assertEquals(1.0, value.peakStationShare, 0.0001)
        assertEquals(goalSeconds.toDouble(), value.projectedTotalSeconds, 0.001)
        assertTrue(value.members[1].stations.isEmpty())
    }

    @Test
    fun resetRestoresTheBalancedSplit() {
        val plan = TeamSplitPlan.balanced(doubles(HyroxDivision.WomenProDouble), goalSeconds.toDouble())
            .settingShare(0.9, stationIndex = 3, slot = 0)
        assertFalse(plan.isBalanced)
        assertTrue(plan.resettingToBalanced().isBalanced)
    }

    // MARK: 릴레이

    /** 4명이 두 구간씩, 런도 함께 나눠 갖는다. */
    @Test
    fun relaySplitsEightLegsAcrossFourAthletes() {
        val plan = TeamSplitPlan.balanced(TeamEntry.Relay(RelayDivision.Mixed), goalSeconds.toDouble())
        assertEquals(4, plan.memberCount)
        assertEquals(
            listOf(0, 1, 2, 3, 0, 1, 2, 3),
            (0 until TeamSplitPlan.STATION_COUNT).mapNotNull { plan.owner(it) },
        )

        val value = result(plan)
        assertEquals(4, value.members.size)
        assertEquals(0.0, value.sharedRunRoxSeconds, 0.001)
        for (member in value.members) {
            assertEquals(member.name, 2, member.stations.size)
            assertEquals(member.name, 250.0, member.stationSeconds, 0.001)
            // 1인당 2 × (1 km + 전환) = 3500 / 8 × 2.
            assertEquals(member.name, 875.0, member.runSeconds, 0.001)
            assertEquals(member.name, 1125.0, member.totalSeconds, 0.001)
        }
        assertEquals(3500.0, value.members.sumOf { it.runSeconds }, 0.001)
        assertEquals(1000.0, value.teamStationSeconds, 0.001)
        assertEquals(goalSeconds.toDouble(), value.projectedTotalSeconds, 0.001)
        assertEquals(0.0, value.imbalanceSeconds, 0.001)
    }

    /** 구간을 다른 사람에게 넘기면 런까지 함께 넘어간다. */
    @Test
    fun reassigningALegMovesItsRunningToo() {
        val plan = TeamSplitPlan.balanced(TeamEntry.Relay(RelayDivision.Men), goalSeconds.toDouble())
            .assigning(stationIndex = 0, slot = 1)

        assertEquals(1, plan.owner(0))
        val value = result(plan)
        assertEquals(1, value.members[0].stations.size)
        assertEquals(3, value.members[1].stations.size)
        assertEquals(437.5, value.members[0].runSeconds, 0.001)
        assertEquals(1312.5, value.members[1].runSeconds, 0.001)
        // 넘겨도 팀 합계는 그대로.
        assertEquals(3500.0, value.members.sumOf { it.runSeconds }, 0.001)
        assertEquals(1000.0, value.teamStationSeconds, 0.001)
    }

    // MARK: 불변식

    /** 어떤 분담이든 사람별 합은 팀 합과 같다. */
    @Test
    fun memberLoadsAlwaysSumToTheTeamTotal() {
        for (entry in listOf(doubles(), TeamEntry.Relay(RelayDivision.Women))) {
            val plan = TeamSplitPlan.balanced(entry, goalSeconds.toDouble())
                .settingShare(0.7, stationIndex = 2, slot = 0)
                .settingShare(0.1, stationIndex = 5, slot = 0)

            val value = result(plan)
            assertEquals("$entry", value.reference.stationTotalSeconds, value.members.sumOf { it.stationSeconds }, 0.001)
            assertEquals(
                "$entry", value.reference.runRoxSeconds,
                value.members.sumOf { it.runSeconds } + value.sharedRunRoxSeconds, 0.001,
            )
            assertEquals("$entry", goalSeconds.toDouble(), value.projectedTotalSeconds, 0.001)
        }
    }

    /** 어떤 값이 들어와도 한 스테이션의 비율 합은 1 이다. */
    @Test
    fun sharesAreAlwaysNormalized() {
        val broken = listOf(
            listOf(-5.0, 2.0),
            listOf(0.0, 0.0),
            listOf(Double.NaN, 1.0),
            listOf(3.0),
            listOf(0.25, 0.25, 0.25, 0.25),
        )
        val plan = TeamSplitPlan(doubles(), 4500.0, stationShares = broken)
        assertEquals(TeamSplitPlan.STATION_COUNT, plan.stationShares.size)
        for (row in plan.stationShares) {
            assertEquals(2, row.size)
            assertEquals(1.0, row.sum(), 0.0001)
            assertTrue(row.all { it in 0.0..1.0 })
        }
        // 값이 하나도 없던 행은 균등 분배로 떨어진다.
        assertEquals(0.5, plan.share(1, 0), 0.0001)
    }

    /** 범위를 벗어난 비율은 잘라서 받는다. */
    @Test
    fun shareIsClampedToZeroAndOne() {
        val plan = TeamSplitPlan.balanced(doubles(), 4500.0).settingShare(9.0, stationIndex = 0, slot = 0)
        assertEquals(1.0, plan.share(0, 0), 0.0001)
        assertEquals(0.0, plan.share(0, 1), 0.0001)
    }

    /** 저장·복원을 거쳐도 불변식이 유지된다. */
    @Test
    fun serializationRoundTripKeepsInvariants() {
        val plan = TeamSplitPlan.balanced(TeamEntry.Relay(RelayDivision.Mixed), 4200.0)
            .assigning(stationIndex = 7, slot = 0)

        val data = Json.encodeToString(TeamSplitPlan.serializer(), plan)
        val restored = Json.decodeFromString(TeamSplitPlan.serializer(), data)

        assertEquals(plan, restored)
        assertEquals(plan.hashCode(), restored.hashCode())
        assertEquals(TeamEntry.Relay(RelayDivision.Mixed), restored.entry)
        assertEquals(0, restored.owner(7))
        for (row in restored.stationShares) assertEquals(1.0, row.sum(), 0.0001)
    }

    // MARK: 안드로이드에서 더한 확인

    /** 손으로 고친(또는 깨진) 저장 값도 복원하면서 정규화된다 — 저장된 값을 믿지 않는다. */
    @Test
    fun decodingNormalizesStoredValues() {
        val stored = """
            {"entry":{"type":"doubles","division":"MenOpenDouble"},"goalTotalSeconds":-10.0,
             "memberNames":["Kim"],"stationShares":[[3.0,1.0],[0.0,0.0]]}
        """.trimIndent()
        val plan = Json.decodeFromString(TeamSplitPlan.serializer(), stored)

        assertEquals(0.0, plan.goalTotalSeconds, 0.0)
        assertEquals(listOf("Kim", "B"), plan.memberNames)
        assertEquals(TeamSplitPlan.STATION_COUNT, plan.stationShares.size)
        assertEquals(0.75, plan.share(0, 0), 0.0001)
        assertEquals(0.5, plan.share(1, 0), 0.0001)
        assertEquals(0.5, plan.share(7, 1), 0.0001)
    }

    /** 이름과 분담을 빼고 저장한 값은 기본값으로 채운다. */
    @Test
    fun decodingFillsMissingNamesAndShares() {
        val stored = """{"entry":{"type":"relay","division":"women"},"goalTotalSeconds":4800.0}"""
        val plan = Json.decodeFromString(TeamSplitPlan.serializer(), stored)

        assertEquals(TeamSplitPlan.balanced(TeamEntry.Relay(RelayDivision.Women), 4800.0), plan)
        assertEquals(listOf("A", "B", "C", "D"), plan.memberNames)
        assertTrue(plan.isBalanced)
    }

    @Test
    fun memberNamesAreFilledAndTrimmedToTheTeamSize() {
        val plan = TeamSplitPlan.balanced(doubles(), 4500.0)
        assertEquals(listOf("A", "B"), plan.memberNames)
        assertEquals(listOf("Kim", "B"), plan.settingMemberNames(listOf("Kim")).memberNames)
        assertEquals(listOf("Kim", "Lee"), plan.settingMemberNames(listOf("Kim", "Lee", "Park")).memberNames)
        assertEquals("Lee", plan.settingMemberNames(listOf("Kim", "Lee")).name(1))
        assertEquals("C", plan.name(2))
    }

    @Test
    fun outOfRangeIndicesAreIgnored() {
        val plan = TeamSplitPlan.balanced(doubles(), 4500.0)
        assertEquals(plan, plan.settingShare(0.9, stationIndex = 8, slot = 0))
        assertEquals(plan, plan.settingShare(0.9, stationIndex = 0, slot = 2))
        assertEquals(plan, plan.assigning(stationIndex = -1, slot = 0))
        assertEquals(0.0, plan.share(8, 0), 0.0)
        assertNull(plan.owner(0))
        assertNull(plan.owner(8))
        assertEquals(0.0, plan.settingGoalTotalSeconds(-1.0).goalTotalSeconds, 0.0)
    }

    /** 릴레이 무게는 슬롯의 성별 Open 을 따른다. 더블스는 자기 디비전. */
    @Test
    fun weightDivisionFollowsTheSlot() {
        val mixed = TeamEntry.Relay(RelayDivision.Mixed)
        assertEquals(HyroxDivision.WomenOpenSingle, mixed.weightDivision(1))
        assertEquals(HyroxDivision.MenOpenSingle, mixed.weightDivision(2))
        assertEquals(HyroxDivision.MenProDouble, doubles(HyroxDivision.MenProDouble).weightDivision(1))
    }
}
