package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.RaceBuilder
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelAssessmentTest {

    private val dataset: PaceDataset = PaceDataLoader.loadBundled().dataset(HyroxDivision.MenOpenSingle)

    private fun indexOfTopPercent(percent: Double): Int = dataset.gridP.indexOf(percent).also { assertTrue(it >= 0) }

    /** 공식 코스 기록. `stationSeconds` 는 공식 순서, `runningSeconds` 는 러닝 8회에 고르게 나눈다. */
    private fun makeRace(
        runningSeconds: Double,
        stationSeconds: List<Double>,
        withRoxZone: Boolean = false,
    ): CompletedWorkout {
        val builder = RaceBuilder(1_800_000_000_000L)
        val roxEach = if (withRoxZone) 30.0 else 0.0
        val roxCount = if (withRoxZone) 15.0 else 0.0
        val runEach = (runningSeconds - roxEach * roxCount) / 8
        StationKind.standardOrder.forEachIndexed { i, kind ->
            builder.add(SegmentType.Run, runEach, distance = 1000.0)
            if (withRoxZone) builder.add(SegmentType.RoxZone, roxEach)
            builder.add(SegmentType.Station, stationSeconds[i], name = kind.displayName)
            if (withRoxZone && i < 7) builder.add(SegmentType.RoxZone, roxEach)
        }
        return builder.build()
    }

    private fun typicalStations(index: Int): List<Double> =
        StationKind.standardOrder.map { dataset.components.seconds(it)!![index].toDouble() }

    // MARK: - 수준 판정

    @Test
    fun finishTimeOnTheGridMapsToThatPercentile() {
        val i = indexOfTopPercent(30.0)
        val result = LevelAssessor.assess(dataset.overallS[i].toDouble(), dataset)!!

        assertEquals(30.0, result.overallTopPercent, 0.001)
        assertFalse(result.isOverallClamped)
        assertEquals(HyroxDivision.MenOpenSingle, result.division)
        assertEquals(dataset.coverage.athletesWithFinishTime, result.athletes)
        assertNull(result.ageGroup)
    }

    @Test
    fun betweenGridPointsIsInterpolated() {
        val i = indexOfTopPercent(30.0)
        val midpoint = (dataset.overallS[i] + dataset.overallS[i + 1]) / 2.0
        val result = LevelAssessor.assess(midpoint, dataset)!!
        val expected = (dataset.gridP[i] + dataset.gridP[i + 1]) / 2
        assertEquals(expected, result.overallTopPercent, 0.01)
    }

    @Test
    fun fasterIsAlwaysABetterStanding() {
        var previous = 0.0
        var seconds = 3400.0
        while (seconds <= 12000.0) {
            val percent = LevelAssessor.assess(seconds, dataset)!!.overallTopPercent
            assertTrue("${seconds}s", percent >= previous)
            previous = percent
            seconds += 137
        }
    }

    @Test
    fun outsideTheDataIsClampedAndSaysSo() {
        val faster = LevelAssessor.assess(3000.0, dataset)!!
        assertEquals(dataset.gridP.first(), faster.overallTopPercent, 0.0)
        assertTrue(faster.isOverallClamped)
        assertNull("nothing left to chase", faster.nextMilestone)

        val slower = LevelAssessor.assess(20_000.0, dataset)!!
        assertEquals(dataset.gridP.last(), slower.overallTopPercent, 0.0)
        assertTrue(slower.isOverallClamped)
    }

    @Test
    fun nextMilestoneIsTheNearestLineAhead() {
        val i30 = indexOfTopPercent(30.0)
        val i20 = indexOfTopPercent(20.0)
        val finish = dataset.overallS[i30] + 10.0 // 30% 를 살짝 넘긴 기록
        val milestone = LevelAssessor.assess(finish, dataset)!!.nextMilestone!!
        assertEquals(30.0, milestone.topPercent, 0.0)
        assertEquals(10.0, milestone.gapSeconds, 0.001)

        // 정확히 30% 인 기록은 30% 선을 이미 넘은 것이므로 20% 를 본다.
        val exact = LevelAssessor.assess(dataset.overallS[i30].toDouble(), dataset)!!.nextMilestone!!
        assertEquals(20.0, exact.topPercent, 0.0)
        assertEquals(dataset.overallS[i20].toDouble(), exact.finishSeconds, 0.0)
        assertEquals((dataset.overallS[i30] - dataset.overallS[i20]).toDouble(), exact.gapSeconds, 0.0)
    }

    @Test
    fun ageGroupStandingUsesItsOwnCurve() {
        val group = dataset.ageGroups.firstOrNull { it.ageGroup == "40-44" } ?: dataset.ageGroups.first()
        val i = group.gridP.indexOf(50.0)
        assertTrue(i >= 0)
        val result = LevelAssessor.assess(group.overallS[i].toDouble(), dataset, group.ageGroup)!!
        val standing = result.ageGroup!!
        assertEquals(group.ageGroup, standing.label)
        assertEquals(50.0, standing.topPercent, 0.001)
        assertEquals(group.n, standing.athletes)
        assertFalse(standing.isClamped)
    }

    @Test
    fun unknownAgeGroupFallsBackToOverallOnly() {
        assertNull(LevelAssessor.assess(5000.0, dataset, "nope")!!.ageGroup)
    }

    @Test
    fun ageToGroupLookup() {
        val labels = LevelAssessor.ageGroups(dataset)
        assertFalse(labels.isEmpty())
        assertEquals(labels.sortedBy { it.takeWhile(Char::isDigit).toInt() }, labels)
        assertEquals("16-24", LevelAssessor.ageGroupForAge(20, dataset))
        assertNull(LevelAssessor.ageGroupForAge(5, dataset))
    }

    @Test
    fun everyDivisionCanBeAssessed() {
        val snapshot = PaceDataLoader.loadBundled()
        for (division in HyroxDivision.entries) {
            val data = snapshot.dataset(division)
            val median = data.overallS[data.overallS.size / 2].toDouble()
            val result = LevelAssessor.assess(median, data)
            assertNotNull("$division", result)
            assertEquals(division, result!!.division)
            assertTrue(result.overallTopPercent > 30)
            assertTrue(result.overallTopPercent < 70)
        }
    }

    // MARK: - 약점 진단

    /** 모든 구간이 같은 수준이면 약점도 강점도 없다. */
    @Test
    fun evenRaceHasNoWeakness() {
        val i = indexOfTopPercent(30.0)
        val race = makeRace(dataset.components.runRoxS[i].toDouble(), typicalStations(i))
        assertTrue(race.isStandardHyroxCourse)

        val diagnosis = WeaknessDiagnoser.diagnose(race, dataset)!!

        assertEquals(30.0, diagnosis.finishTopPercent, 0.01)
        assertEquals(9, diagnosis.items.size)
        assertTrue(diagnosis.weaknesses.isEmpty())
        assertTrue(diagnosis.strengths.isEmpty())
        for (item in diagnosis.items) {
            assertEquals("${item.kind}", 0.0, item.lostSeconds, 0.5)
            assertEquals("${item.kind}", 30.0, item.levelTopPercent, 1.0)
        }
    }

    @Test
    fun slowStationIsNamedAsTheWeakness_andFastOneAsStrength() {
        val i = indexOfTopPercent(30.0)
        val stations = typicalStations(i).toMutableList()
        val wallBalls = StationKind.standardOrder.indexOf(StationKind.WallBalls)
        val sledPush = StationKind.standardOrder.indexOf(StationKind.SledPush)
        stations[wallBalls] += 90.0
        stations[sledPush] -= 40.0
        val race = makeRace(dataset.components.runRoxS[i].toDouble(), stations)

        val diagnosis = WeaknessDiagnoser.diagnose(race, dataset)!!

        val worst = diagnosis.weaknesses.first()
        assertEquals(WeaknessItem.Kind.Station(StationKind.WallBalls), worst.kind)
        assertTrue(worst.lostSeconds > 60)
        assertTrue("wall balls rank worse than the finish", worst.levelTopPercent > diagnosis.finishTopPercent)

        val best = diagnosis.strengths.first()
        assertEquals(WeaknessItem.Kind.Station(StationKind.SledPush), best.kind)
        assertTrue(best.levelTopPercent < diagnosis.finishTopPercent)

        assertEquals("sorted by time lost", WeaknessItem.Kind.Station(StationKind.WallBalls), diagnosis.items.first().kind)
        assertEquals(diagnosis.weaknesses.sumOf { it.lostSeconds }, diagnosis.recoverableSeconds, 0.0)
    }

    /** 록스존을 따로 잰 기록도 러닝과 합쳐서 같은 기준으로 비교한다. */
    @Test
    fun roxZoneTimeCountsAsRunning() {
        val i = indexOfTopPercent(50.0)
        val running = dataset.components.runRoxS[i].toDouble()
        val without = makeRace(running, typicalStations(i))
        val with = makeRace(running, typicalStations(i), withRoxZone = true)
        assertTrue(with.isStandardHyroxCourse)

        val a = WeaknessDiagnoser.diagnose(without, dataset)!!
        val b = WeaknessDiagnoser.diagnose(with, dataset)!!

        val runA = a.items.first { it.kind == WeaknessItem.Kind.Running }
        val runB = b.items.first { it.kind == WeaknessItem.Kind.Running }
        assertEquals(running, runA.actualSeconds, 0.005)
        assertEquals(running, runB.actualSeconds, 0.005)
        assertEquals(a.finishTopPercent, b.finishTopPercent, 0.001)
    }

    @Test
    fun nonStandardWorkoutIsNotDiagnosed() {
        val custom = RaceBuilder(1_800_000_000_000L)
            .add(SegmentType.Run, 600.0, distance = 2000.0)
            .build(name = "Custom")
        assertNull(WeaknessDiagnoser.diagnose(custom, dataset))
    }

    // MARK: - 말이 안 되는 기록

    @Test
    fun implausiblyShortFinishIsNotAssessed() {
        assertNull(LevelAssessor.assess(62.0, dataset))
        assertNull(LevelAssessor.assess(MIN_PLAUSIBLE_FINISH_SECONDS - 1, dataset))
        assertNotNull(LevelAssessor.assess(MIN_PLAUSIBLE_FINISH_SECONDS, dataset))
    }

    @Test
    fun implausiblyShortRaceIsNotDiagnosed() {
        // 화면만 넘겨 62초 만에 "완주" 한 공식 코스.
        val tapped = makeRace(runningSeconds = 30.0, stationSeconds = List(8) { 4.0 })
        assertTrue(tapped.isStandardHyroxCourse)
        assertNull(WeaknessDiagnoser.diagnose(tapped, dataset))
    }
}
