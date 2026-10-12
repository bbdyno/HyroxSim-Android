package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GapAnalyzerTest {

    private val men = HyroxDivision.MenOpenSingle
    private val goal = GapTarget.FinishTime(5_400.0)
    private val analyzer = GapAnalyzer(StubGapReferenceProvider())

    private fun station(kind: StationKind) = GapItemKind.Station(kind)

    // 표준 코스 판정

    @Test
    fun standardCourseIsRecognized() {
        assertTrue(standardCourse().isStandardHyroxCourse)
        assertTrue(standardCourse(includeRoxZones = false).isStandardHyroxCourse)
    }

    @Test
    fun customCourseReturnsNoAnalysis() {
        val workout = customCourse()
        assertFalse(workout.isStandardHyroxCourse)
        assertNull(analyzer.analyze(workout, goal))
    }

    @Test
    fun runDistanceOtherThanOneKilometerIsNotStandard() {
        val workout = standardCourse(runDistanceMeters = 500.0)
        assertFalse(workout.isStandardHyroxCourse)
        assertNull(analyzer.analyze(workout, goal))
    }

    @Test
    fun missingDivisionReturnsNoAnalysis() {
        val workout = standardCourse(division = null)
        assertNull(analyzer.analyze(workout, goal))
        // 디비전을 직접 넘기면 분석할 수 있다.
        assertNotNull(analyzer.analyze(workout, goal, division = men))
    }

    @Test
    fun missingReferenceDataReturnsNoAnalysis() {
        val noData = GapAnalyzer(StubGapReferenceProvider(hasData = false))
        assertNull(noData.analyze(standardCourse(), goal))
    }

    // 묶음과 정렬

    @Test
    fun runsAndRoxZonesAreGroupedIntoOneItemEach() {
        val workout = standardCourse(runSeconds = 320.0, roxSeconds = 40.0, stationSeconds = 240.0)
        val analysis = analyzer.analyze(workout, goal)!!

        // 러닝 8개 + 록스존 15개가 각각 한 줄로 접힌다 → 러닝 1 + 록스존 1 + 스테이션 8
        assertEquals(10, analysis.items.size)
        assertEquals(1, analysis.items.count { it.kind == GapItemKind.Run })
        assertEquals(1, analysis.items.count { it.kind == GapItemKind.RoxZone })

        val run = analysis.items.first { it.kind == GapItemKind.Run }
        assertEquals(8 * 320.0, run.actualSeconds, 0.001)
        assertEquals(8 * 300.0, run.referenceSeconds, 0.001)
        assertEquals(160.0, run.deltaSeconds, 0.001)

        val rox = analysis.items.first { it.kind == GapItemKind.RoxZone }
        assertEquals(15 * 40.0, rox.actualSeconds, 0.001)
        assertEquals(15 * 30.0, rox.referenceSeconds, 0.001)
    }

    @Test
    fun courseWithoutRoxZonesFoldsTransitionTimeIntoRunReference() {
        val workout = standardCourse(runSeconds = 330.0, includeRoxZones = false)
        val analysis = analyzer.analyze(workout, goal)!!

        assertEquals(9, analysis.items.size)
        assertNull(analysis.items.firstOrNull { it.kind == GapItemKind.RoxZone })

        val run = analysis.items.first { it.kind == GapItemKind.Run }
        // 록스존이 없으면 전환 시간이 러닝 기록에 섞여 있으므로 기준도 합쳐서 본다.
        assertEquals(8 * 300.0 + 15 * 30.0, run.referenceSeconds, 0.001)
    }

    @Test
    fun itemsAreSortedByGapDescending() {
        val workout = standardCourse(
            runSeconds = 305.0, // +40 전체
            roxSeconds = 30.0, // 격차 없음
            stationSeconds = 240.0,
            stationOverrides = mapOf(
                StationKind.WallBalls to 420.0, // +180
                StationKind.Rowing to 300.0, // +60
            ),
        )
        val analysis = analyzer.analyze(workout, goal)!!

        assertEquals(
            listOf(station(StationKind.WallBalls), station(StationKind.Rowing), GapItemKind.Run),
            analysis.behindItems.map { it.kind },
        )
        val deltas = analysis.items.map { it.deltaSeconds }
        assertEquals(deltas.sortedDescending(), deltas)
        // 차이가 같은 구간(격차 0)은 공식 순서: 록스존 → 스키에르그 → …
        assertEquals(
            listOf(GapItemKind.RoxZone, station(StationKind.SkiErg), station(StationKind.SledPush)),
            analysis.items.drop(3).take(3).map { it.kind },
        )
    }

    @Test
    fun sharesAreRelativeToTotalLoss() {
        val workout = standardCourse(
            stationOverrides = mapOf(
                StationKind.WallBalls to 300.0, // +60
                StationKind.Rowing to 260.0, // +20
            ),
        )
        val analysis = analyzer.analyze(workout, goal)!!

        val wallBalls = analysis.items.first { it.kind == station(StationKind.WallBalls) }
        val rowing = analysis.items.first { it.kind == station(StationKind.Rowing) }
        assertEquals(0.75, wallBalls.share, 0.0001)
        assertEquals(0.25, rowing.share, 0.0001)

        // 느리지 않았던 구간은 비중 0, 전체 합은 1.
        assertEquals(1.0, analysis.items.sumOf { it.share }, 0.0001)
        assertEquals(80.0, analysis.recoverableSeconds, 0.001)
    }

    // 이미 목표를 달성한 경우

    @Test
    fun goalSlowerThanRecordIsReportedAsAlreadyMet() {
        // 모든 구간이 기준보다 빠르다.
        val workout = standardCourse(runSeconds = 280.0, roxSeconds = 25.0, stationSeconds = 220.0)
        val analysis = analyzer.analyze(workout, goal)!!

        assertTrue(analysis.isGoalAlreadyMet)
        assertTrue(analysis.totalGapSeconds < 0)
        assertTrue(analysis.behindItems.isEmpty())
        assertEquals(0.0, analysis.recoverableSeconds, 0.001)
        // 분모가 0 이어도 비중 계산이 NaN 으로 새지 않는다.
        assertTrue(analysis.items.all { it.share == 0.0 })
    }

    @Test
    fun goalMetOverallStillReportsSlowSegments() {
        val workout = standardCourse(
            runSeconds = 280.0, // -160 전체
            roxSeconds = 25.0, // -75 전체
            stationSeconds = 220.0, // -20 × 7
            stationOverrides = mapOf(StationKind.WallBalls to 260.0), // +20
        )
        val analysis = analyzer.analyze(workout, goal)!!

        assertTrue(analysis.isGoalAlreadyMet)
        assertEquals(listOf(station(StationKind.WallBalls)), analysis.behindItems.map { it.kind })
        assertEquals(20.0, analysis.recoverableSeconds, 0.001)
    }

    @Test
    fun totalsAddUp() {
        val workout = standardCourse(runSeconds = 310.0, roxSeconds = 35.0, stationSeconds = 250.0)
        val analysis = analyzer.analyze(workout, goal)!!

        assertEquals(analysis.actualTotalSeconds, analysis.items.sumOf { it.actualSeconds }, 0.001)
        assertEquals(analysis.totalGapSeconds, analysis.items.sumOf { it.deltaSeconds }, 0.001)
        assertEquals(workout.totalActiveSeconds, analysis.actualTotalSeconds, 0.001)
    }

    @Test
    fun extrapolatedReferenceIsFlagged() {
        val analysis = GapAnalyzer(StubGapReferenceProvider(isExtrapolated = true)).analyze(standardCourse(), goal)!!
        assertTrue(analysis.isReferenceExtrapolated)
    }
}

/** 번들 데이터로 만든 기준 기록. */
class PacePlannerGapReferenceProviderTest {

    private val men = HyroxDivision.MenOpenSingle
    private lateinit var provider: PacePlannerGapReferenceProvider

    @Before
    fun setUp() {
        provider = PacePlannerGapReferenceProvider.bundled()
    }

    @Test
    fun finishTimeReferenceSplitsAddUpToTheTotal() {
        val reference = provider.reference(GapTarget.FinishTime(5_400.0), men)!!

        assertEquals(8, reference.stationSeconds.size)
        assertEquals(
            reference.totalSeconds,
            reference.runSeconds + reference.roxZoneSeconds + reference.stationSeconds.values.sum(),
            1.5,
        )
        assertFalse(reference.isExtrapolated)
        assertNotNull(reference.percentile)
    }

    @Test
    fun fasterPercentileMeansFasterReference() {
        val top10 = provider.reference(GapTarget.Percentile(10.0), men)!!
        val median = provider.reference(GapTarget.Percentile(50.0), men)!!

        assertTrue(top10.totalSeconds < median.totalSeconds)
        assertTrue(top10.runSeconds < median.runSeconds)
    }

    @Test
    fun goalOutsideTheDataIsFlaggedAsExtrapolated() {
        // 어떤 디비전도 20분 완주 기록을 가지고 있지 않다.
        val reference = provider.reference(GapTarget.FinishTime(1_200.0), men)!!
        assertTrue(reference.isExtrapolated)
    }

    @Test
    fun invalidTargetsReturnNull() {
        assertNull(provider.reference(GapTarget.FinishTime(0.0), men))
        assertNull(provider.reference(GapTarget.FinishTime(Double.NaN), men))
        assertNull(provider.reference(GapTarget.Percentile(0.0), men))
        assertNull(provider.reference(GapTarget.Percentile(140.0), men))
    }

    @Test
    fun analysisRunsAgainstBundledData() {
        val workout = standardCourse(runSeconds = 330.0, roxSeconds = 35.0, stationSeconds = 260.0)
        val analysis = GapAnalyzer(provider).analyze(workout, GapTarget.Percentile(15.0))!!

        assertEquals(10, analysis.items.size)
        assertFalse(analysis.isReferenceExtrapolated)
        assertTrue(analysis.totalGapSeconds > 0)
        assertEquals(1.0, analysis.behindItems.sumOf { it.share }, 0.0001)
    }
}
