package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.RaceBuilder
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.roundToLong

class FinishPredictorTest {

    private val now = 1_800_000_000_000L
    private val men = HyroxDivision.MenOpenSingle

    /** 공식 코스 기록. 총 시간이 `total` 초가 되도록 러닝에 나눈다. */
    private fun race(total: Double, daysAgo: Double, division: HyroxDivision = men): CompletedWorkout {
        val stationEach = 240.0
        val runEach = (total - stationEach * 8) / 8
        val start = now - (daysAgo * 86_400_000).roundToLong() - (total * 1000).roundToLong()
        val builder = RaceBuilder(start)
        for (kind in StationKind.standardOrder) {
            builder.add(SegmentType.Run, runEach, distance = 1000.0)
            builder.add(SegmentType.Station, stationEach, name = kind.displayName)
        }
        return builder.build(division = division)
    }

    private fun training(daysAgo: Double): CompletedWorkout {
        val start = now - (daysAgo * 86_400_000).roundToLong() - 900_000
        return RaceBuilder(start)
            .add(SegmentType.Station, 900.0, name = StationKind.SledPush.displayName)
            .build(name = "Sled day")
    }

    private fun predict(workouts: List<CompletedWorkout>) =
        FinishPredictor.predict(workouts, men, nowEpochMs = now)

    @Test
    fun noFullRaceMeansNoPrediction() {
        assertNull(predict(emptyList()))
        assertNull(predict(listOf(training(2.0))))
    }

    @Test
    fun singleRaceIsThePrediction_withLowConfidence() {
        val prediction = predict(listOf(race(5400.0, 10.0)))!!
        assertEquals(5400.0, prediction.seconds, 0.001)
        assertEquals(5400.0, prediction.fastestSeconds, 0.001)
        assertEquals(5400.0, prediction.slowestSeconds, 0.001)
        assertEquals(FinishPrediction.Confidence.Low, prediction.confidence)
        assertEquals(1, prediction.basedOn)
        assertNull(prediction.trendSecondsPerWeek)
        assertNull(prediction.topPercent)
        assertNull(prediction.gapToGoalSeconds)
    }

    /** 최신 기록일수록 무겁게: (3×5100 + 2×5400 + 1×5700) / 6 = 5300. */
    @Test
    fun threeRacesAreWeightedTowardTheNewest() {
        val workouts = listOf(race(5700.0, 60.0), race(5100.0, 4.0), race(5400.0, 32.0), training(1.0))
        val prediction = predict(workouts)!!

        assertEquals(5300.0, prediction.seconds, 0.001)
        assertEquals(5100.0, prediction.fastestSeconds, 0.001)
        assertEquals(5700.0, prediction.slowestSeconds, 0.001)
        assertEquals(FinishPrediction.Confidence.High, prediction.confidence)
        assertEquals(3, prediction.basedOn)
        // 56일(8주) 동안 600초 빨라짐 → 주당 −75초.
        assertEquals(-75.0, prediction.trendSecondsPerWeek!!, 0.5)
    }

    @Test
    fun onlyTheThreeNewestCount_butConfidenceReflectsAll() {
        val workouts = listOf(race(9000.0, 150.0), race(5700.0, 60.0), race(5400.0, 32.0), race(5100.0, 4.0))
        val prediction = predict(workouts)!!
        assertEquals(5300.0, prediction.seconds, 0.001)
        assertEquals("the 150-day-old race is not in the range", 5700.0, prediction.slowestSeconds, 0.001)
        assertEquals(3, prediction.basedOn)
    }

    @Test
    fun oldRacesAndOtherDivisionsAreIgnored() {
        val workouts = listOf(
            race(4000.0, FinishPredictor.LOOKBACK_DAYS + 5.0),
            race(4200.0, 3.0, HyroxDivision.MenProSingle),
            race(5600.0, 20.0),
        )
        val prediction = predict(workouts)!!
        assertEquals(5600.0, prediction.seconds, 0.001)
        assertEquals(FinishPrediction.Confidence.Low, prediction.confidence)
    }

    @Test
    fun twoRacesCloseTogetherHaveNoTrend() {
        val prediction = predict(listOf(race(5400.0, 3.0), race(5500.0, 5.0)))!!
        assertEquals(FinishPrediction.Confidence.Medium, prediction.confidence)
        assertNull("under a week apart", prediction.trendSecondsPerWeek)
        assertEquals((3 * 5400 + 2 * 5500) / 5.0, prediction.seconds, 0.001)
    }

    @Test
    fun goalGapAndStandingAreReported() {
        val dataset = PaceDataLoader.loadBundled().dataset(men)
        val index = dataset.gridP.indexOf(40.0)
        val total = dataset.overallS[index].toDouble()

        val prediction = FinishPredictor.predict(
            listOf(race(total, 7.0)), men, dataset = dataset, goalSeconds = total - 120, nowEpochMs = now,
        )!!

        assertEquals(40.0, prediction.topPercent!!, 0.01)
        assertEquals(120.0, prediction.gapToGoalSeconds!!, 0.001)
    }

    /** 다른 디비전의 데이터로 순위를 매기지 않는다. */
    @Test
    fun standingNeedsMatchingDataset() {
        val other = PaceDataLoader.loadBundled().dataset(HyroxDivision.WomenOpenSingle)
        val prediction = FinishPredictor.predict(listOf(race(5400.0, 7.0)), men, dataset = other, nowEpochMs = now)!!
        assertNull(prediction.topPercent)
    }

    @Test
    fun implausiblyShortRacesAreIgnored() {
        // 62초짜리 "완주" 는 근거가 되지 못한다.
        assertNull(predict(listOf(race(62.0, 1.0))))
        val prediction = predict(listOf(race(62.0, 1.0), race(5400.0, 10.0)))!!
        assertEquals(5400.0, prediction.seconds, 0.001)
        assertEquals(1, prediction.basedOn)
    }
}
