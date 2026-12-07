package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalArchitectCalculatorTest {

    @Test
    fun tierPresetsGenerateOrderedTargetsAndSeoulS9ForMenOpenSingle() {
        val planner = PacePlanner.loadBundled()
        val snapshot = PaceDataLoader.loadBundled()

        HyroxDivision.entries.forEach { division ->
            val dataset = snapshot.dataset(division)
            val presets = GoalArchitectCalculator.tierPresets(
                division = division,
                dataset = dataset,
                planner = planner,
                seoulS9Label = "Seoul S9",
            )
            assertEquals(5, presets.size)
            val top5 = presets[0].targetSeconds
            val top10 = presets[1].targetSeconds
            val top25 = presets[2].targetSeconds
            val median50 = presets[3].targetSeconds
            assertTrue("Expected top5 <= top10 for $division", top5 <= top10)
            assertTrue("Expected top10 <= top25 for $division", top10 <= top25)
            assertTrue("Expected top25 <= median50 for $division", top25 <= median50)

            val seoul = presets[4]
            if (division == HyroxDivision.MenOpenSingle) {
                assertEquals(5094, seoul.targetSeconds)
            }
            val range = planner.goalRange(division)!!
            assertTrue(seoul.targetSeconds in range.minTotalS..range.maxTotalS)
        }
    }

    @Test
    fun smartTimeBudgetSumsMatchGoalAndComputesValidPace() {
        val template = WorkoutTemplate.hyroxPreset(HyroxDivision.MenOpenSingle)
        val planner = PacePlanner.loadBundled()
        val plan = planner.computePlan(5094, HyroxDivision.MenOpenSingle)!!
        val perSeg = template.segments.map { seg ->
            when (seg.type) {
                SegmentType.Run -> 265
                SegmentType.RoxZone -> 24
                SegmentType.Station -> plan.stationTimes[seg.stationKind?.raw] ?: 240
            }
        }
        val seoul = GoalArchitectCalculator.defaultVenueQuickMatches.first()
        val budget = GoalArchitectCalculator.computeBudget(template, perSeg, seoul)

        assertEquals(perSeg.sum(), budget.runSeconds + budget.roxZoneSeconds + budget.stationSeconds)
        assertEquals(115, budget.roxTransitMeters)
        assertEquals(8010, budget.totalRunMeters)
        assertTrue(budget.runPaceSecondsPerKm in 180..600)
    }
}
