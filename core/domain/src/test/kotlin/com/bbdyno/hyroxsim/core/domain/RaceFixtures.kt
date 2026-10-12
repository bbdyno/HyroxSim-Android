package com.bbdyno.hyroxsim.core.domain

import java.util.UUID
import kotlin.math.roundToLong

/** 테스트용 공식 코스 기록 조립기. 누적 시간을 초 단위 실수로 들고 밀리초로 반올림한다. */
class RaceBuilder(private val startEpochMs: Long) {
    private val segments = mutableListOf<SegmentRecord>()
    private var cursor = 0.0

    private fun ms(seconds: Double) = startEpochMs + (seconds * 1000).roundToLong()

    fun add(type: SegmentType, duration: Double, name: String? = null, distance: Double? = null): RaceBuilder {
        segments += SegmentRecord(
            segmentId = UUID.randomUUID().toString(), index = segments.size, type = type,
            startedAtEpochMs = ms(cursor), endedAtEpochMs = ms(cursor + duration),
            stationDisplayName = name, plannedDistanceMeters = distance,
        )
        cursor += duration
        return this
    }

    fun build(name: String = "HYROX", division: HyroxDivision? = HyroxDivision.MenOpenSingle) = CompletedWorkout(
        templateName = name, division = division,
        startedAtEpochMs = startEpochMs, finishedAtEpochMs = ms(cursor), segments = segments.toList(),
    )
}
