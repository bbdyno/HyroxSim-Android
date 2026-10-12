package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.StationKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrainingPlanTest {

    private fun date(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)
    private fun session(kind: TrainingSessionKind) = TrainingPlanItem.Session(kind)

    @Test
    fun phaseBoundaries() {
        assertEquals(TrainingPhase.RaceWeek, TrainingPhase.phase(0))
        assertEquals(TrainingPhase.Taper, TrainingPhase.phase(1))
        assertEquals(TrainingPhase.Peak, TrainingPhase.phase(2))
        assertEquals(TrainingPhase.Peak, TrainingPhase.phase(3))
        assertEquals(TrainingPhase.Build, TrainingPhase.phase(4))
        assertEquals(TrainingPhase.Build, TrainingPhase.phase(8))
        assertEquals(TrainingPhase.Base, TrainingPhase.phase(9))
    }

    @Test
    fun pastRaceHasNoPlan() {
        assertNull(TrainingPlanBuilder.build(date(2026, 10, 1), date(2026, 10, 12)))
    }

    /** 2026-10-12(월) → 2026-11-07(토). 대회 주까지 3주 차이 → 4개 주. */
    @Test
    fun weeksCountDownToRaceWeek() {
        val plan = TrainingPlanBuilder.build(date(2026, 11, 7), date(2026, 10, 12))!!
        assertEquals(listOf(3, 2, 1, 0), plan.weeks.map { it.weeksToRace })
        assertEquals(
            listOf(TrainingPhase.Peak, TrainingPhase.Peak, TrainingPhase.Taper, TrainingPhase.RaceWeek),
            plan.weeks.map { it.phase },
        )
        assertFalse(plan.isTruncated)
        assertEquals(date(2026, 10, 12), plan.currentWeek?.startDate)
        assertEquals(date(2026, 10, 19), plan.weeks[1].startDate)
    }

    @Test
    fun raceThisWeekIsJustRaceWeek() {
        val plan = TrainingPlanBuilder.build(date(2026, 10, 17), date(2026, 10, 12))!!
        assertEquals(1, plan.weeks.size)
        assertEquals(TrainingPhase.RaceWeek, plan.weeks[0].phase)
        assertEquals(TrainingPlanItem.Race, plan.weeks[0].items.last())
    }

    /** 풀 시뮬레이션은 대회 2~3주 전에만. 대회 직전 주와 대회 주에는 없다. */
    @Test
    fun fullSimulationOnlyInPeakWeeks() {
        val plan = TrainingPlanBuilder.build(date(2027, 1, 16), date(2026, 10, 12))!!
        for (week in plan.weeks) {
            val hasFull = week.items.contains(TrainingPlanItem.FullSimulation)
            assertEquals("week ${week.weeksToRace}", week.phase == TrainingPhase.Peak, hasFull)
        }
        assertEquals(1, plan.weeks.count { it.items.contains(TrainingPlanItem.Race) })
        assertEquals(TrainingPlanItem.Race, plan.weeks.last().items.last())
        // 대회에 가까울수록 양이 줄어든다.
        assertEquals(3, plan.weeks.first { it.phase == TrainingPhase.Build }.items.size)
        assertEquals(2, plan.weeks.first { it.phase == TrainingPhase.Taper }.items.size)
    }

    @Test
    fun baseWeeksIncludeAFitnessTestEveryFourWeeks() {
        val plan = TrainingPlanBuilder.build(date(2027, 1, 30), date(2026, 10, 12))!!
        val base = plan.weeks.filter { it.phase == TrainingPhase.Base }
        assertFalse(base.isEmpty())
        for (week in base) {
            assertEquals(
                "week ${week.weeksToRace}",
                week.weeksToRace % 4 == 0,
                week.items.contains(session(TrainingSessionKind.PftBenchmark)),
            )
        }
    }

    @Test
    fun wallBallWeaknessPutsTheLadderInEveryBuildWeek() {
        val race = date(2026, 12, 12)
        val today = date(2026, 10, 12)
        val plain = TrainingPlanBuilder.build(race, today)!!
        val focused = TrainingPlanBuilder.build(
            race, today,
            weaknesses = listOf(
                WeaknessItem.Kind.Station(StationKind.SledPush),
                WeaknessItem.Kind.Station(StationKind.WallBalls),
            ),
        )!!
        val ladder = session(TrainingSessionKind.WallBallLadder)
        val buildWeeks = focused.weeks.filter { it.phase == TrainingPhase.Build }
        assertFalse(buildWeeks.isEmpty())
        assertTrue(buildWeeks.all { it.items.contains(ladder) })
        assertFalse(plain.weeks.filter { it.phase == TrainingPhase.Build }.all { it.items.contains(ladder) })
    }

    @Test
    fun runningWeaknessAddsCompromisedRunsInBase() {
        val plan = TrainingPlanBuilder.build(
            date(2027, 2, 13), date(2026, 10, 12), weaknesses = listOf(WeaknessItem.Kind.Running),
        )!!
        val week = plan.weeks.first { it.phase == TrainingPhase.Base && it.weeksToRace % 4 != 0 }
        assertEquals(2, week.items.count { it == session(TrainingSessionKind.CompromisedRun) })
    }

    @Test
    fun farRaceIsTruncated() {
        val plan = TrainingPlanBuilder.build(date(2027, 9, 1), date(2026, 10, 12))!!
        assertEquals(TrainingPlanBuilder.MAX_WEEKS, plan.weeks.size)
        assertTrue(plan.isTruncated)
        assertFalse(plan.weeks.any { it.items.contains(TrainingPlanItem.Race) })
    }
}
