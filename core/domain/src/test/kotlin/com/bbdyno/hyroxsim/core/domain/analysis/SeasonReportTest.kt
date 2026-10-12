package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.RaceBuilder
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId

class SeasonReportTest {

    private val seoul = ZoneId.of("Asia/Seoul")
    private val men = HyroxDivision.MenOpenSingle

    /** 서울 시각 오전 10시. */
    private fun date(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        LocalDateTime.of(year, month, day, hour, 0).atZone(seoul).toInstant().toEpochMilli()

    /** 공식 코스 완주. 러닝 8 × 1km. */
    private fun simulation(start: Long, total: Double): CompletedWorkout {
        val station = 240.0
        val run = (total - station * 8) / 8
        val builder = RaceBuilder(start)
        for (kind in StationKind.standardOrder) {
            builder.add(SegmentType.Run, run, distance = 1000.0)
            builder.add(SegmentType.Station, station, name = kind.displayName)
        }
        return builder.build()
    }

    /** 짧은 훈련: 런 1km + 스테이션 1개, 15분. */
    private fun training(start: Long): CompletedWorkout = RaceBuilder(start)
        .add(SegmentType.Run, 300.0, distance = 1000.0)
        .add(SegmentType.Station, 600.0, name = StationKind.WallBalls.displayName)
        .build(name = "Drill")

    private fun race(name: String, date: Long, total: Int) =
        RaceResult(eventName = name, dateEpochMs = date, division = men, totalSeconds = total)

    private fun build(
        workouts: List<CompletedWorkout>,
        races: List<RaceResult> = emptyList(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ) = SeasonReportBuilder.build(2026, workouts, races, seoul, firstDayOfWeek)

    @Test
    fun emptyYear() {
        val report = build(emptyList())
        assertTrue(report.isEmpty)
        assertNull(report.best)
        assertNull(report.busiestMonth)
        assertEquals(0, report.longestWeekStreak)
    }

    @Test
    fun countsAndTotalsForTheYearOnly() {
        val workouts = listOf(
            training(date(2025, 12, 30)), // 지난해 — 빠진다
            training(date(2026, 3, 2)), training(date(2026, 3, 4)),
            simulation(date(2026, 3, 9), total = 5400.0),
            training(date(2026, 6, 1)),
        )
        val report = build(workouts)

        assertEquals(4, report.sessionCount)
        assertEquals(1, report.fullSimulationCount)
        assertEquals(3 * 1000.0 + 8000.0, report.runningMeters, 0.001)
        assertEquals(3 + 8, report.stationCount)
        assertEquals(3 * 900.0 + 5400.0, report.activeSeconds, 0.001)
        assertEquals(3, report.busiestMonth)
        assertFalse(report.isEmpty)
    }

    /** 3/2·3/4 는 같은 주, 3/9 는 다음 주 → 2주 연속. 6월은 따로. */
    @Test
    fun weekStreak() {
        val workouts = listOf(
            training(date(2026, 3, 2)), training(date(2026, 3, 4)),
            training(date(2026, 3, 9)), training(date(2026, 6, 1)),
        )
        val report = build(workouts)
        assertEquals(3, report.activeWeeks)
        assertEquals(2, report.longestWeekStreak)
    }

    /** 일요일(3/8)은 월요일 시작이면 앞 주, 일요일 시작이면 다음 주(3/9 와 같은 주)다. */
    @Test
    fun weekBoundaryFollowsTheFirstDayOfWeek() {
        val workouts = listOf(training(date(2026, 3, 2)), training(date(2026, 3, 8)), training(date(2026, 3, 9)))
        assertEquals(2, build(workouts).activeWeeks)
        assertEquals(2, build(workouts, firstDayOfWeek = DayOfWeek.SUNDAY).activeWeeks)
        assertEquals(1, build(workouts.take(2)).activeWeeks)
        assertEquals(2, build(workouts.take(2), firstDayOfWeek = DayOfWeek.SUNDAY).activeWeeks)
    }

    /** 해가 바뀌는 순간은 넘겨받은 시간대로 가른다. */
    @Test
    fun yearBoundaryFollowsTheZone() {
        // 서울 2026-01-01 00:10 에 끝난 운동 = UTC 로는 아직 2025-12-31.
        val start = date(2025, 12, 31, hour = 23) + 55 * 60_000
        val workout = training(start)
        assertEquals(1, build(listOf(workout)).sessionCount)
        assertEquals(0, SeasonReportBuilder.build(2026, listOf(workout), emptyList(), ZoneId.of("UTC")).sessionCount)
        assertEquals(1, build(listOf(workout)).busiestMonth)
    }

    @Test
    fun busiestMonthTieGoesToTheEarlierMonth() {
        val workouts = listOf(
            training(date(2026, 6, 1)), training(date(2026, 6, 10)),
            training(date(2026, 3, 2)), training(date(2026, 3, 20)),
            training(date(2026, 1, 5)),
        )
        assertEquals(3, build(workouts).busiestMonth)
    }

    @Test
    fun bestIsTheFastestOfRacesAndSimulations_andImprovementIsFromTheFirst() {
        val workouts = listOf(
            simulation(date(2026, 2, 1), total = 5700.0),
            simulation(date(2026, 5, 1), total = 5300.0),
        )
        val races = listOf(race("HYROX Seoul", date(2026, 9, 12), 5100))
        val report = build(workouts, races)

        val best = report.best!!
        assertEquals("HYROX Seoul", best.name)
        assertTrue(best.isOfficial)
        assertEquals(5100.0, best.seconds, 0.001)
        assertEquals(1, report.raceCount)
        assertEquals(600.0, report.improvementSeconds!!, 0.001)
    }

    @Test
    fun noImprovementWhenTheFirstFinishWasTheFastest() {
        val workouts = listOf(
            simulation(date(2026, 2, 1), total = 5000.0),
            simulation(date(2026, 5, 1), total = 5300.0),
        )
        val report = build(workouts)
        assertNull(report.improvementSeconds)
        assertEquals(5000.0, report.best!!.seconds, 0.001)
        assertFalse(report.best!!.isOfficial)
    }

    @Test
    fun aRaceAloneMakesTheYearNonEmpty() {
        val report = build(emptyList(), listOf(race("HYROX Incheon", date(2026, 4, 1), 5200)))
        assertFalse(report.isEmpty)
        assertEquals(0, report.sessionCount)
        assertEquals(1, report.raceCount)
        assertEquals(5200.0, report.best!!.seconds, 0.001)
        // 완주가 한 번뿐이면 줄어든 시간을 말할 수 없다.
        assertNull(report.improvementSeconds)
        // 대회는 앱에서 한 운동이 아니라 주·달 집계에는 들어가지 않는다.
        assertEquals(0, report.activeWeeks)
        assertNull(report.busiestMonth)
    }

    @Test
    fun yearsListIsNewestFirstAcrossBothSources() {
        val years = SeasonReportBuilder.years(
            workouts = listOf(training(date(2024, 5, 1)), training(date(2026, 5, 1))),
            races = listOf(race("R", date(2025, 4, 1), 5000)),
            zone = seoul,
        )
        assertEquals(listOf(2026, 2025, 2024), years)
    }
}
