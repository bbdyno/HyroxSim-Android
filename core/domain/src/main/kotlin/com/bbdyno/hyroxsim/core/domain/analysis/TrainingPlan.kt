package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.StationKind
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 반복 훈련용 세션 종류. raw 값은 iOS `TrainingSessionKind` 와 같다. */
enum class TrainingSessionKind(val raw: String) {
    /** 피로 상태 러닝. 1 km 런 + 스테이션 1종을 반복한다. */
    CompromisedRun("compromisedRun"),
    /** 표준 코스의 앞 절반(런 4 + 스테이션 4). */
    HalfSimulation("halfSimulation"),
    /** 시간 손실이 큰 스테이션 3종 인터벌. */
    StationIntervals("stationIntervals"),
    /** 록스존 전환 드릴. */
    RoxZoneDrill("roxZoneDrill"),
    /** 월볼을 내림차순 세트로 쪼갠 사다리. */
    WallBallLadder("wallBallLadder"),
    /** 공식 PFT(체력 테스트). */
    PftBenchmark("pftBenchmark"),
}

/** 대회까지 남은 기간에서 한 주가 맡는 역할. */
enum class TrainingPhase {
    /** 9주 이상 남음. */
    Base,
    /** 4~8주. */
    Build,
    /** 2~3주. */
    Peak,
    /** 1주. */
    Taper,
    /** 대회가 있는 주. */
    RaceWeek;

    companion object {
        fun phase(weeksToRace: Int): TrainingPhase = when {
            weeksToRace < 1 -> RaceWeek
            weeksToRace == 1 -> Taper
            weeksToRace in 2..3 -> Peak
            weeksToRace in 4..8 -> Build
            else -> Base
        }
    }
}

/** 계획에 들어가는 한 번의 훈련. */
sealed interface TrainingPlanItem {
    /** 공식 코스 전체 (디비전 프리셋). */
    data object FullSimulation : TrainingPlanItem
    data class Session(val kind: TrainingSessionKind) : TrainingPlanItem
    /** 대회 당일. */
    data object Race : TrainingPlanItem
}

data class TrainingPlanWeek(
    /** 0 = 이번 주. */
    val index: Int,
    /** 대회가 있는 주까지 남은 주 수. 0 = 대회 주. */
    val weeksToRace: Int,
    /** 이 주의 첫날. */
    val startDate: LocalDate,
    val phase: TrainingPhase,
    val items: List<TrainingPlanItem>,
)

data class TrainingPlan(
    val raceDate: LocalDate,
    val weeks: List<TrainingPlanWeek>,
    /** 계획에 다 담지 못할 만큼 대회가 멀어서 앞부분만 보여 주는지. */
    val isTruncated: Boolean,
) {
    val currentWeek: TrainingPlanWeek? get() = weeks.firstOrNull()
}

/**
 * 대회 날짜에서 거꾸로 세어 주간 계획을 만든다.
 *
 * 규칙은 단순하고 고정이다. 주 3회, 단계마다 정해진 조합이고, 약점이 있으면 그 주의 스테이션
 * 훈련을 약점에 맞는 것으로 바꾼다. 풀 시뮬레이션은 대회 2~3주 전에만 넣는다.
 */
object TrainingPlanBuilder {

    /** 한 번에 보여 주는 최대 주 수. */
    const val MAX_WEEKS = 16

    /**
     * @param weaknesses 약점 진단에서 손실이 큰 순. 없으면 기본 조합을 쓴다.
     * @return 대회가 이미 지났으면 null.
     */
    fun build(
        raceDate: LocalDate,
        today: LocalDate,
        weaknesses: List<WeaknessItem.Kind> = emptyList(),
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): TrainingPlan? {
        if (raceDate.isBefore(today)) return null

        val thisWeek = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val raceWeek = raceDate.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
        val totalWeeks = ChronoUnit.WEEKS.between(thisWeek, raceWeek).toInt()
        val weeksShown = minOf(totalWeeks, MAX_WEEKS - 1)

        val wallBallsAreWeak = weaknesses.take(3).contains(WeaknessItem.Kind.Station(StationKind.WallBalls))
        val runningIsWeak = weaknesses.firstOrNull() == WeaknessItem.Kind.Running

        val weeks = (0..weeksShown).map { index ->
            val weeksToRace = totalWeeks - index
            val phase = TrainingPhase.phase(weeksToRace)
            TrainingPlanWeek(
                index = index,
                weeksToRace = weeksToRace,
                startDate = thisWeek.plusWeeks(index.toLong()),
                phase = phase,
                items = items(phase, weeksToRace, wallBallsAreWeak, runningIsWeak),
            )
        }
        return TrainingPlan(raceDate, weeks, isTruncated = totalWeeks > weeksShown)
    }

    private fun items(
        phase: TrainingPhase,
        weeksToRace: Int,
        wallBallsAreWeak: Boolean,
        runningIsWeak: Boolean,
    ): List<TrainingPlanItem> {
        fun session(kind: TrainingSessionKind) = TrainingPlanItem.Session(kind)
        // 스테이션 훈련 자리. 월볼이 약점이면 월볼 사다리로, 아니면 격주로 번갈아.
        val stationWork =
            if (wallBallsAreWeak || weeksToRace % 2 == 0) session(TrainingSessionKind.WallBallLadder)
            else session(TrainingSessionKind.StationIntervals)
        // 전환 드릴 자리. 러닝이 가장 큰 약점이면 피로 상태 러닝을 한 번 더.
        val transition =
            if (runningIsWeak) session(TrainingSessionKind.CompromisedRun)
            else session(TrainingSessionKind.RoxZoneDrill)

        return when (phase) {
            TrainingPhase.Base -> {
                // 4주에 한 번은 체력 테스트로 현재 위치를 잰다.
                val third = if (weeksToRace % 4 == 0) session(TrainingSessionKind.PftBenchmark) else transition
                listOf(session(TrainingSessionKind.CompromisedRun), session(TrainingSessionKind.StationIntervals), third)
            }
            TrainingPhase.Build ->
                listOf(session(TrainingSessionKind.HalfSimulation), session(TrainingSessionKind.CompromisedRun), stationWork)
            TrainingPhase.Peak ->
                if (weeksToRace == 3) {
                    listOf(TrainingPlanItem.FullSimulation, session(TrainingSessionKind.CompromisedRun), stationWork)
                } else {
                    listOf(TrainingPlanItem.FullSimulation, session(TrainingSessionKind.RoxZoneDrill))
                }
            TrainingPhase.Taper ->
                listOf(session(TrainingSessionKind.HalfSimulation), session(TrainingSessionKind.RoxZoneDrill))
            TrainingPhase.RaceWeek ->
                listOf(session(TrainingSessionKind.RoxZoneDrill), TrainingPlanItem.Race)
        }
    }
}
