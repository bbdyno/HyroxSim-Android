package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PacePlanner
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class ProgressAnalyzerTest {

    private val men = HyroxDivision.MenOpenSingle
    private val womenPro = HyroxDivision.WomenProSingle

    private fun workout(
        daysAfterStart: Int = 0,
        division: HyroxDivision? = men,
        runSeconds: Double = 300.0,
        lastRunSeconds: Double? = null,
        roxSeconds: Double = 30.0,
        stationSeconds: Double = 240.0,
        stationOverrides: Map<StationKind, Double> = emptyMap(),
        includeRoxZones: Boolean = true,
    ) = standardCourse(
        startEpochMs = daysAfterStart * DAY_MS,
        division = division,
        runSeconds = runSeconds,
        lastRunSeconds = lastRunSeconds,
        roxSeconds = roxSeconds,
        stationSeconds = stationSeconds,
        stationOverrides = stationOverrides,
        includeRoxZones = includeRoxZones,
    )

    /** 한 구간의 길이를 직접 조작한 기록. 손상 케이스를 만들 때 쓴다. */
    private fun broken(index: Int, durationSeconds: Long): CompletedWorkout {
        val base = workout()
        val segments = base.segments.toMutableList()
        val original = segments[index]
        segments[index] = original.copy(endedAtEpochMs = original.startedAtEpochMs + durationSeconds * 1000)
        return base.copy(segments = segments)
    }

    private fun analyzer(withReferenceData: Boolean = true) = ProgressAnalyzer(
        paceData = null,
        fallback = if (withReferenceData) PacePlanner.loadBundled().asFinishPercentileSource() else null,
    )

    // 기록 0/1/다수

    @Test
    fun noRecordsProducesAnEmptyReport() {
        val report = analyzer().analyze(emptyList())

        assertNull(report.division)
        assertTrue(report.records.isEmpty())
        assertTrue(report.segmentTrends.isEmpty())
        assertFalse(report.hasEnoughRecords)
        assertNull(report.totalDeltaSeconds)
        assertEquals(ProgressReport.Empty, report)
    }

    @Test
    fun aSingleRecordIsReadButHasNoTrendYet() {
        val report = analyzer().analyze(listOf(workout()))

        assertEquals(1, report.records.size)
        assertEquals(men, report.division)
        assertFalse(report.hasEnoughRecords)
        assertTrue(report.segmentTrends.isEmpty())
        assertNull(report.totalDeltaSeconds)
        assertNull(report.percentileDelta)
    }

    @Test
    fun recordsComeBackOldestFirstRegardlessOfInputOrder() {
        val newest = workout(daysAfterStart = 30, runSeconds = 280.0)
        val oldest = workout(daysAfterStart = 0, runSeconds = 320.0)
        val middle = workout(daysAfterStart = 10, runSeconds = 300.0)

        val report = analyzer().analyze(listOf(newest, oldest, middle))

        assertEquals(listOf(oldest.id, middle.id, newest.id), report.records.map { it.id })
        assertEquals(oldest.id, report.earliest?.id)
        assertEquals(newest.id, report.latest?.id)
        assertEquals(newest.id, report.fastest?.id)
        assertTrue(report.hasEnoughRecords)
    }

    @Test
    fun finishTimeTrendIsTheSumOfSegments() {
        val oldest = workout(daysAfterStart = 0, runSeconds = 320.0)
        val newest = workout(daysAfterStart = 7, runSeconds = 300.0)

        val report = analyzer().analyze(listOf(oldest, newest))

        // 8회 러닝에서 회당 20초씩 줄었다.
        assertEquals(-160.0, report.totalDeltaSeconds!!, 0.001)
        assertEquals(2, report.totalSeries.size)
        assertEquals(oldest.totalActiveSeconds, report.totalSeries.first().seconds, 0.001)
    }

    // 저하율 · 첫 런

    @Test
    fun runFadeRatioIsLastRunOverFirstRun() {
        val report = analyzer().analyze(
            listOf(workout(runSeconds = 300.0, lastRunSeconds = 360.0), workout(daysAfterStart = 7)),
        )

        val record = report.earliest!!
        assertEquals(8, record.runSplits.size)
        assertEquals(300.0, record.firstRunSeconds!!, 0.001)
        assertEquals(360.0, record.lastRunSeconds!!, 0.001)
        assertEquals(1.2, record.runFadeRatio!!, 0.0001)
    }

    @Test
    fun firstRunPaceIsPerKilometreOfThePlannedLap() {
        val report = analyzer().analyze(
            listOf(workout(daysAfterStart = 0, runSeconds = 320.0), workout(daysAfterStart = 7, runSeconds = 300.0)),
        )

        // 공식 코스는 1 km 랩이므로 첫 런 시간이 곧 km 당 페이스다.
        assertEquals(320.0, report.earliest!!.firstRunPaceSecondsPerKm!!, 0.001)
        assertEquals(300.0, report.latest!!.firstRunPaceSecondsPerKm!!, 0.001)
    }

    // 구간별 추세

    @Test
    fun segmentTrendsRankTheBiggestTimeSinksFirst() {
        val overrides = mapOf(
            StationKind.WallBalls to 400.0,
            StationKind.SandbagLunges to 330.0,
            StationKind.BurpeeBroadJumps to 300.0,
        )
        // 록스존 합계(20초 × 15)가 월볼·런지보다 아래에 오도록 잡은 값이다.
        val oldest = workout(daysAfterStart = 0, roxSeconds = 20.0, stationOverrides = overrides)
        val newest = workout(
            daysAfterStart = 14,
            roxSeconds = 20.0,
            stationOverrides = overrides.mapValues { it.value - 20 },
        )

        val report = analyzer().analyze(listOf(oldest, newest))
        val ranked = report.stationTrends

        assertEquals(ProgressSegmentKind.Station(StationKind.WallBalls), ranked[0].kind)
        assertEquals(ProgressSegmentKind.Station(StationKind.SandbagLunges), ranked[1].kind)
        assertEquals(-20.0, ranked[0].deltaSeconds, 0.001)
        assertTrue(ranked[0].isImproving)
        assertEquals(380.0, ranked[0].bestSeconds, 0.001)

        // 러닝 합계는 스테이션 차트에서 빠지고 전체 목록에는 남는다.
        assertFalse(ranked.any { it.kind == ProgressSegmentKind.Run })
        assertTrue(report.segmentTrends.any { it.kind == ProgressSegmentKind.Run })
        assertTrue(report.segmentTrends.any { it.kind == ProgressSegmentKind.RoxZone })
    }

    @Test
    fun equalSegmentsKeepTheOfficialOrder() {
        val report = analyzer().analyze(listOf(workout(), workout(daysAfterStart = 7)))

        // 스테이션 8개가 전부 240초다 → 공식 순서 그대로.
        val stations = report.segmentTrends.map { it.kind }.filterIsInstance<ProgressSegmentKind.Station>()
        assertEquals(StationKind.standardOrder, stations.map { it.kind })
        assertEquals(listOf(0, 1, 2, 9), listOf(
            ProgressSegmentKind.Run.orderIndex,
            ProgressSegmentKind.RoxZone.orderIndex,
            ProgressSegmentKind.Station(StationKind.SkiErg).orderIndex,
            ProgressSegmentKind.Station(StationKind.WallBalls).orderIndex,
        ))
    }

    @Test
    fun roxZoneTotalIsTrackedAsOneLine() {
        val report = analyzer().analyze(
            listOf(workout(daysAfterStart = 0, roxSeconds = 40.0), workout(daysAfterStart = 7, roxSeconds = 30.0)),
        )

        val rox = report.segmentTrends.first { it.kind == ProgressSegmentKind.RoxZone }
        assertEquals(40.0 * 15, rox.earliestSeconds, 0.001)
        assertEquals(30.0 * 15, rox.latestSeconds, 0.001)
        assertEquals(-150.0, rox.deltaSeconds, 0.001)
        assertEquals(2, report.series(ProgressSegmentKind.RoxZone).size)
    }

    @Test
    fun courseWithoutRoxZonesHasNoRoxTrend() {
        val report = analyzer().analyze(
            listOf(
                workout(daysAfterStart = 0, includeRoxZones = false),
                workout(daysAfterStart = 7, includeRoxZones = false),
            ),
        )

        assertTrue(report.hasEnoughRecords)
        assertFalse(report.segmentTrends.any { it.kind == ProgressSegmentKind.RoxZone })
        assertTrue(report.series(ProgressSegmentKind.RoxZone).isEmpty())
    }

    // 퍼센타일

    @Test
    fun percentileTrendComesFromTheReferenceData() {
        val fast = workout(daysAfterStart = 30, runSeconds = 240.0, stationSeconds = 200.0)
        val slow = workout(daysAfterStart = 0, runSeconds = 340.0, stationSeconds = 280.0)

        val report = analyzer().analyze(listOf(fast, slow))

        val first = report.earliest!!.percentile!!
        val last = report.latest!!.percentile!!
        assertTrue("빨라졌으면 퍼센타일도 낮아져야 한다", last < first)
        assertEquals(last - first, report.percentileDelta!!, 0.0001)
    }

    @Test
    fun percentileIsAbsentWithoutReferenceData() {
        val report = analyzer(withReferenceData = false).analyze(
            listOf(workout(daysAfterStart = 0), workout(daysAfterStart = 7)),
        )

        assertTrue(report.hasEnoughRecords)
        assertTrue(report.records.all { it.percentile == null })
        assertNull(report.percentileDelta)
    }

    @Test
    fun v4DatasetIsPreferredOverTheV3Buckets() {
        val snapshot = PaceDataLoader.loadBundled()
        val dataset = snapshot.dataset(men)

        val analyzer = ProgressAnalyzer(
            paceData = snapshot,
            fallback = PacePlanner.loadBundled().asFinishPercentileSource(),
        )
        val report = analyzer.analyze(
            listOf(workout(runSeconds = 300.0, stationSeconds = 240.0), workout(daysAfterStart = 7)),
        )

        val record = report.latest!!
        assertEquals(
            dataset.percentileForGoalSeconds(record.totalSeconds.roundToInt()),
            record.percentile!!,
            0.0001,
        )
    }

    // 손상 기록 · 비교 불가 기록

    @Test
    fun workoutsWithUnusableNumbersAreSkipped() {
        val good = workout(daysAfterStart = 0)
        val alsoGood = workout(daysAfterStart = 7)

        val negative = broken(index = 0, durationSeconds = -600)
        // 일시정지가 구간보다 길게 적힌 기록 — 활성 시간이 음수가 된다.
        val overPaused = workout().let { base ->
            base.copy(segments = base.segments.mapIndexed { i, s -> if (i == 2) s.copy(pausedDurationMs = 10_000_000) else s })
        }
        val endless = broken(index = 4, durationSeconds = 20L * 60 * 60)
        val empty = CompletedWorkout(
            templateName = "Nothing",
            division = men,
            startedAtEpochMs = 0,
            finishedAtEpochMs = 0,
            segments = emptyList(),
        )

        val report = analyzer().analyze(listOf(good, negative, overPaused, endless, empty, alsoGood))

        assertEquals(listOf(good.id, alsoGood.id), report.records.map { it.id })
        assertEquals(4, report.skippedCorruptCount)
        assertEquals(0, report.skippedIncompatibleCount)
        assertTrue(report.hasEnoughRecords)
    }

    @Test
    fun customCoursesAndOtherDivisionsAreNotMixedIn() {
        val latest = workout(daysAfterStart = 20, division = men)
        val older = workout(daysAfterStart = 0, division = men)
        val otherDivision = workout(daysAfterStart = 10, division = womenPro)
        val noDivision = workout(daysAfterStart = 5, division = null)

        val report = analyzer().analyze(listOf(latest, older, otherDivision, noDivision, customCourse()))

        assertEquals(men, report.division)
        assertEquals(listOf(older.id, latest.id), report.records.map { it.id })
        // 커스텀 코스 + 디비전 없는 기록 + 다른 디비전 = 3건
        assertEquals(3, report.skippedIncompatibleCount)
        assertEquals(0, report.skippedCorruptCount)
    }

    @Test
    fun anExplicitDivisionOverridesTheMostRecentRecord() {
        val report = analyzer().analyze(
            listOf(
                workout(daysAfterStart = 20, division = men),
                workout(daysAfterStart = 0, division = womenPro),
                workout(daysAfterStart = 10, division = womenPro),
            ),
            division = womenPro,
        )

        assertEquals(womenPro, report.division)
        assertEquals(2, report.records.size)
        assertEquals(1, report.skippedIncompatibleCount)
    }

    @Test
    fun readabilityRulesAreExplicit() {
        assertTrue(ProgressAnalyzer.isReadable(workout()))
        assertFalse(ProgressAnalyzer.isReadable(broken(index = 3, durationSeconds = -1)))
        // 끝난 시각이 시작보다 이르다.
        assertFalse(ProgressAnalyzer.isReadable(workout().copy(startedAtEpochMs = 600_000, finishedAtEpochMs = 0)))
    }

    // 홈 진입

    @Test
    fun homeEntryAppearsOnceAnythingIsSaved() {
        assertFalse(ProgressAnalyzer.showsHomeEntry(savedWorkoutCount = 0))
        assertTrue(ProgressAnalyzer.showsHomeEntry(savedWorkoutCount = 1))
        assertEquals(2, ProgressAnalyzer.MINIMUM_RECORD_COUNT)
    }
}
