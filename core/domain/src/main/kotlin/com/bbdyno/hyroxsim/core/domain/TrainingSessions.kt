package com.bbdyno.hyroxsim.core.domain

import com.bbdyno.hyroxsim.core.domain.analysis.TrainingSessionKind
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 반복 훈련용 빌트인 세션 (iOS `HyroxTrainingSessions`). 프리셋처럼 저장하지 않고 매번 조립하며,
 * 템플릿·세그먼트 ID 는 고정이다.
 *
 * PFT(체력 테스트)는 전용 평가 화면이 필요해서 안드로이드에는 아직 없다 — [startable] 에서 빠진다.
 */
object TrainingSessions {

    const val SESSION_PREFIX = "session:"

    /** 앱에서 바로 시작할 수 있는 세션. */
    val startable: List<TrainingSessionKind> = listOf(
        TrainingSessionKind.CompromisedRun,
        TrainingSessionKind.HalfSimulation,
        TrainingSessionKind.StationIntervals,
        TrainingSessionKind.RoxZoneDrill,
        TrainingSessionKind.WallBallLadder,
    )

    fun templateId(kind: TrainingSessionKind, division: HyroxDivision): String =
        "$SESSION_PREFIX${kind.raw}:${division.raw}"

    /** @param name 화면에 보일 이름 (지역화는 앱이 한다). */
    fun template(kind: TrainingSessionKind, division: HyroxDivision, name: String): WorkoutTemplate? {
        val (segments, usesRoxZone) = when (kind) {
            TrainingSessionKind.CompromisedRun -> {
                // 1 km 런 뒤 바로 런지, 4회. 대회를 가르는 "피로 상태 러닝".
                val lunges = spec(StationKind.SandbagLunges, division)
                runStationRounds(1000.0, List(4) { station(lunges, 0.5) }) to true
            }
            TrainingSessionKind.HalfSimulation ->
                runStationRounds(1000.0, HyroxDivisionSpec.stationsFor(division).take(4).map { station(it) }) to true
            TrainingSessionKind.StationIntervals -> {
                val kinds = listOf(StationKind.WallBalls, StationKind.BurpeeBroadJumps, StationKind.SandbagLunges)
                List(3) { kinds.map { station(spec(it, division), 0.5) } }.flatten() to false
            }
            TrainingSessionKind.RoxZoneDrill -> {
                val kinds = listOf(StationKind.SkiErg, StationKind.BurpeeBroadJumps, StationKind.FarmersCarry, StationKind.WallBalls)
                runStationRounds(400.0, kinds.map { station(spec(it, division), 0.25) }) to true
            }
            TrainingSessionKind.WallBallLadder -> ladder(spec(StationKind.WallBalls, division)) to false
            TrainingSessionKind.PftBenchmark -> return null
        }
        val id = templateId(kind, division)
        return WorkoutTemplate(
            id = id,
            name = name,
            // 세션은 공식 코스가 아니다. 디비전을 비워 두어 순위·예측 계산에 섞이지 않게 한다.
            division = null,
            segments = segments.mapIndexed { index, segment -> segment.copy(id = "$id#$index") },
            usesRoxZone = usesRoxZone,
            createdAtEpochMs = 0L,
            isBuiltIn = true,
        )
    }

    private val ladderShares = listOf(0.30, 0.25, 0.20, 0.15, 0.10)

    /** 월볼 대회 볼륨을 30·25·20·15·10 % 로 쪼갠다. 마지막 세트가 나머지를 가져가 합이 맞는다. */
    private fun ladder(spec: HyroxStationSpec): List<WorkoutSegment> {
        val total = (spec.target as? StationTarget.Reps)?.count
        if (total == null || total <= 0) return ladderShares.map { station(spec, it) }
        var remaining = total
        return ladderShares.mapIndexed { index, share ->
            val reps = if (index == ladderShares.lastIndex) max(1, remaining) else max(1, (total * share).roundToInt())
            remaining -= reps
            station(spec, share, StationTarget.Reps(reps))
        }
    }

    private fun runStationRounds(runMeters: Double, stations: List<WorkoutSegment>): List<WorkoutSegment> = buildList {
        stations.forEachIndexed { index, station ->
            add(WorkoutSegment.run(runMeters))
            add(WorkoutSegment.roxZone())
            add(station)
            if (index < stations.lastIndex) add(WorkoutSegment.roxZone())
        }
    }

    private fun station(
        spec: HyroxStationSpec,
        volumeFactor: Double = 1.0,
        targetOverride: StationTarget? = null,
    ): WorkoutSegment = WorkoutSegment.station(
        kind = spec.kind,
        target = targetOverride ?: scaled(spec.target, volumeFactor),
        weightKg = spec.weightKg,
        weightNote = spec.weightNote,
    ).copy(
        goalDurationSeconds = max(30.0, Math.rint(WorkoutSegment.defaultGoal(SegmentType.Station, null) * volumeFactor)),
    )

    private fun scaled(target: StationTarget, factor: Double): StationTarget {
        if (factor >= 1) return target
        return when (target) {
            is StationTarget.Distance -> StationTarget.Distance(max(5, (Math.rint(target.meters * factor / 5) * 5).toInt()))
            is StationTarget.Reps -> StationTarget.Reps(max(1, (target.count * factor).roundToInt()))
            is StationTarget.Duration -> StationTarget.Duration(max(10, (target.seconds * factor).roundToInt()))
            StationTarget.None -> StationTarget.None
        }
    }

    private fun spec(kind: StationKind, division: HyroxDivision): HyroxStationSpec =
        HyroxDivisionSpec.stationsFor(division).firstOrNull { it.kind == kind }
            ?: HyroxStationSpec(kind, kind.defaultTarget)
}

/**
 * 저장하지 않는 빌트인 템플릿을 화면 이동 키에서 되살린다.
 * `builtin:<division>` 은 디비전 프리셋, `session:<kind>:<division>` 은 훈련 세션.
 */
object BuiltInTemplates {

    fun isBuiltInKey(key: String): Boolean =
        key.startsWith(WorkoutTemplate.BUILTIN_PREFIX) || key.startsWith(TrainingSessions.SESSION_PREFIX)

    fun resolve(key: String, sessionName: (TrainingSessionKind) -> String = { it.raw }): WorkoutTemplate? {
        if (key.startsWith(WorkoutTemplate.BUILTIN_PREFIX)) {
            return HyroxDivision.fromRaw(key.removePrefix(WorkoutTemplate.BUILTIN_PREFIX))?.let(WorkoutTemplate::hyroxPreset)
        }
        if (key.startsWith(TrainingSessions.SESSION_PREFIX)) {
            val parts = key.removePrefix(TrainingSessions.SESSION_PREFIX).split(":")
            val kind = TrainingSessionKind.entries.firstOrNull { it.raw == parts.getOrNull(0) } ?: return null
            val division = HyroxDivision.fromRaw(parts.getOrNull(1) ?: return null) ?: return null
            return TrainingSessions.template(kind, division, sessionName(kind))
        }
        return null
    }
}
