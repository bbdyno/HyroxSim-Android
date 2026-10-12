package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 한 해의 훈련과 대회를 요약한 값. */
data class SeasonReport(
    val year: Int,
    /** 앱에서 완료한 운동 수. */
    val sessionCount: Int,
    /** 그중 공식 코스를 끝까지 달린 횟수. */
    val fullSimulationCount: Int,
    /** 보관함에 넣은 실제 대회 수. */
    val raceCount: Int,
    /** 일시정지를 뺀 운동 시간 합(초). */
    val activeSeconds: Double,
    /** 계획 거리 기준 러닝 합(미터). */
    val runningMeters: Double,
    /** 수행한 스테이션 수. */
    val stationCount: Int,
    /** 운동을 한 날이 있는 주의 수. */
    val activeWeeks: Int,
    /** 연속으로 운동한 주의 최장 길이. */
    val longestWeekStreak: Int,
    /** 운동이 가장 많았던 달(1...12). 운동이 없으면 null. */
    val busiestMonth: Int?,
    /** 그해 가장 빠른 완주 기록 (대회 + 풀 시뮬레이션). */
    val best: BestRace?,
    /** 그해 첫 완주 기록 대비 가장 빠른 기록이 얼마나 줄었는지(초). 완주가 2번 미만이면 null. */
    val improvementSeconds: Double?,
) {
    data class BestRace(
        val name: String,
        val dateEpochMs: Long,
        val seconds: Double,
        /** 실제 대회 기록이면 `true`, 앱에서 한 풀 시뮬레이션이면 `false`. */
        val isOfficial: Boolean,
    )

    val isEmpty: Boolean get() = sessionCount == 0 && raceCount == 0
}

/**
 * 시즌 리포트를 만든다.
 *
 * 해·달·주를 가르는 기준은 밖에서 받는다 (iOS 의 `Calendar` 자리). 화면에서는
 * `ZoneId.systemDefault()` 와 `WeekFields.of(Locale.getDefault()).firstDayOfWeek` 를 넘긴다.
 */
object SeasonReportBuilder {

    /** 기록이 있는 해 목록 (최근이 앞). */
    fun years(workouts: List<CompletedWorkout>, races: List<RaceResult>, zone: ZoneId): List<Int> {
        val all = workouts.map { it.finishedAtEpochMs } + races.map { it.dateEpochMs }
        return all.map { localDate(it, zone).year }.toSet().sortedDescending()
    }

    fun build(
        year: Int,
        workouts: List<CompletedWorkout>,
        races: List<RaceResult>,
        zone: ZoneId,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): SeasonReport {
        val sessions = workouts.filter { localDate(it.finishedAtEpochMs, zone).year == year }
        val yearRaces = races.filter { localDate(it.dateEpochMs, zone).year == year }
        val simulations = sessions.filter { it.isStandardHyroxCourse }

        val running = sessions.sumOf { workout ->
            workout.runSegments.sumOf { it.plannedDistanceMeters ?: 0.0 }
        }

        // 주 단위 꾸준함.
        val weekStarts = sessions
            .map { localDate(it.finishedAtEpochMs, zone).with(TemporalAdjusters.previousOrSame(firstDayOfWeek)) }
            .toSortedSet()
        var longest = 0
        var current = 0
        var previous: LocalDate? = null
        for (week in weekStarts) {
            current = if (previous != null && previous.plusWeeks(1) == week) current + 1 else 1
            longest = maxOf(longest, current)
            previous = week
        }

        val perMonth = sessions.groupingBy { localDate(it.finishedAtEpochMs, zone).monthValue }.eachCount()
        // 같은 횟수면 이른 달.
        val busiest = perMonth.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()?.key

        // 완주 기록: 대회와 풀 시뮬레이션을 날짜순으로.
        val finishes = (
            simulations.map {
                SeasonReport.BestRace(it.templateName, it.finishedAtEpochMs, it.totalActiveSeconds, isOfficial = false)
            } + yearRaces.map {
                SeasonReport.BestRace(it.eventName, it.dateEpochMs, it.totalSeconds.toDouble(), isOfficial = true)
            }
            )
            .filter { it.seconds > 0 }
            .sortedBy { it.dateEpochMs }
        val best = finishes.minByOrNull { it.seconds }
        val first = finishes.firstOrNull()
        val improvement =
            if (finishes.size >= 2 && first != null && best != null && first.seconds > best.seconds) {
                first.seconds - best.seconds
            } else {
                null
            }

        return SeasonReport(
            year = year,
            sessionCount = sessions.size,
            fullSimulationCount = simulations.size,
            raceCount = yearRaces.size,
            activeSeconds = sessions.sumOf { it.totalActiveSeconds },
            runningMeters = running,
            stationCount = sessions.sumOf { it.stationSegments.size },
            activeWeeks = weekStarts.size,
            longestWeekStreak = longest,
            busiestMonth = busiest,
            best = best,
            improvementSeconds = improvement,
        )
    }

    private fun localDate(epochMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
}
