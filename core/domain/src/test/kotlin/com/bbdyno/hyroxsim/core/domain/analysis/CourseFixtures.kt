package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.RaceBuilder
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind

internal const val DAY_MS = 24L * 60 * 60 * 1000

/** 공식 코스(8 × [러닝 · 록스존 · 스테이션 · 록스존], 마지막 퇴장 록스존 없음) 기록. */
internal fun standardCourse(
    startEpochMs: Long = 0L,
    division: HyroxDivision? = HyroxDivision.MenOpenSingle,
    runSeconds: Double = 300.0,
    lastRunSeconds: Double? = null,
    roxSeconds: Double = 30.0,
    stationSeconds: Double = 240.0,
    stationOverrides: Map<StationKind, Double> = emptyMap(),
    includeRoxZones: Boolean = true,
    goalSecondsPerSegment: Double? = null,
    runDistanceMeters: Double? = 1000.0,
): CompletedWorkout {
    val builder = RaceBuilder(startEpochMs)
    StationKind.standardOrder.forEachIndexed { index, kind ->
        val isLast = index == StationKind.standardOrder.size - 1
        builder.add(SegmentType.Run, if (isLast) lastRunSeconds ?: runSeconds else runSeconds, distance = runDistanceMeters)
        if (includeRoxZones) builder.add(SegmentType.RoxZone, roxSeconds)
        builder.add(SegmentType.Station, stationOverrides[kind] ?: stationSeconds, name = kind.displayName)
        if (includeRoxZones && !isLast) builder.add(SegmentType.RoxZone, roxSeconds)
    }
    val workout = builder.build(name = "Race Simulation", division = division)
    return if (goalSecondsPerSegment == null) {
        workout
    } else {
        workout.copy(segments = workout.segments.map { it.copy(goalDurationSeconds = goalSecondsPerSegment) })
    }
}

/** 공식 코스가 아닌 짧은 기록: 500m 런 + 스키에르그. */
internal fun customCourse(startEpochMs: Long = 0L, goalSecondsPerSegment: Double? = null): CompletedWorkout {
    val workout = RaceBuilder(startEpochMs)
        .add(SegmentType.Run, 300.0, distance = 500.0)
        .add(SegmentType.Station, 300.0, name = StationKind.SkiErg.displayName)
        .build(name = "Half Rox")
    return workout.copy(segments = workout.segments.map { it.copy(goalDurationSeconds = goalSecondsPerSegment) })
}

/** 고정된 기준 기록을 돌려주는 테스트용 데이터 소스. 번들 데이터가 갱신돼도 흔들리지 않는다. */
internal class StubGapReferenceProvider(
    private val runSeconds: Double = 8 * 300.0,
    private val roxZoneSeconds: Double = 15 * 30.0,
    private val stationSeconds: Double = 240.0,
    private val percentile: Double? = 25.0,
    private val isExtrapolated: Boolean = false,
    /** null 을 돌려주는 상황(데이터 없음)을 재현할 때 false 로 둔다. */
    private val hasData: Boolean = true,
) : GapReferenceProvider {
    override fun reference(target: GapTarget, division: HyroxDivision): GapReference? {
        if (!hasData) return null
        return GapReference(
            totalSeconds = runSeconds + roxZoneSeconds + stationSeconds * 8,
            runSeconds = runSeconds,
            roxZoneSeconds = roxZoneSeconds,
            stationSeconds = StationKind.standardOrder.associateWith { stationSeconds },
            percentile = percentile,
            isExtrapolated = isExtrapolated,
        )
    }
}
