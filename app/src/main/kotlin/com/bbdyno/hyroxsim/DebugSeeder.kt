package com.bbdyno.hyroxsim

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HeartRateSample
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.SegmentMeasurements
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import kotlin.math.roundToLong

/**
 * 디버그 빌드 전용 예시 기록. 진행 추이·시즌 리포트처럼 완주 기록이 여러 개 있어야 보이는 화면을
 * 에뮬레이터에서 확인하려고 둔다. 화면을 몇 초 만에 넘겨 만든 기록은 "말이 안 되는 기록" 으로
 * 걸러지므로 실제 대회 같은 80~95분 기록을 넣는다.
 *
 * ID 가 고정이라 여러 번 불러도 같은 기록을 덮어쓴다.
 */
object DebugSeeder {

    /** 가장 오래된 것부터: (며칠 전, 완주 시간(초), 스테이션이 차지하는 비율). */
    private val plan = listOf(
        Triple(150, 95 * 60 + 12, 0.47),
        Triple(110, 91 * 60 + 40, 0.46),
        Triple(70, 88 * 60 + 5, 0.46),
        Triple(30, 84 * 60 + 31, 0.45),
        Triple(6, 81 * 60 + 48, 0.44),
    )

    /** 스테이션 8개의 상대적 길이 (스키에르그 … 월볼). */
    private val stationShape = listOf(1.00, 0.70, 1.15, 1.20, 1.05, 0.50, 1.10, 1.30)

    /** 러닝 8랩의 피로 곡선. */
    private val runShape = listOf(0.94, 0.97, 0.99, 1.00, 1.01, 1.02, 1.03, 1.04)

    fun races(division: HyroxDivision, nowEpochMs: Long): List<CompletedWorkout> {
        val template = WorkoutTemplate.hyroxPreset(division)
        return plan.mapIndexed { number, (daysAgo, totalSeconds, stationShare) ->
            val roxEach = 32.0 - number
            val roxTotal = roxEach * template.segments.count { it.type == SegmentType.RoxZone }
            val stationTotal = totalSeconds * stationShare
            val runTotal = totalSeconds - stationTotal - roxTotal
            // 목표는 실제보다 조금 빠르게 잡아, 앞선 구간과 뒤진 구간이 섞이게 한다.
            val goalScale = 0.985

            val start = nowEpochMs - daysAgo * 86_400_000L - totalSeconds * 1000L
            var cursor = start
            var runIndex = 0
            var stationIndex = 0
            val records = template.segments.mapIndexed { index, segment ->
                val seconds = when (segment.type) {
                    SegmentType.Run -> runTotal / 8 * runShape[runIndex++] / runShape.average()
                    SegmentType.RoxZone -> roxEach
                    SegmentType.Station -> stationTotal * stationShape[stationIndex++] / stationShape.sum()
                }
                val end = cursor + (seconds * 1000).roundToLong()
                val bpm = 150 + (index % 5) * 4 + if (segment.type == SegmentType.Station) 8 else 0
                val record = SegmentRecord(
                    id = "debug-seed-$number-${division.raw}-$index",
                    segmentId = segment.id,
                    index = index,
                    type = segment.type,
                    startedAtEpochMs = cursor,
                    endedAtEpochMs = end,
                    measurements = SegmentMeasurements(
                        heartRateSamples = listOf(
                            HeartRateSample(cursor + 1000, bpm - 6),
                            HeartRateSample((cursor + end) / 2, bpm),
                            HeartRateSample(end - 1000, bpm + 7),
                        ),
                    ),
                    stationDisplayName = segment.stationKind?.displayName,
                    plannedDistanceMeters = segment.distanceMeters,
                    // 세 구간에 하나는 목표보다 느리게, 나머지는 빠르게 끝난 것으로 둔다.
                    goalDurationSeconds = Math.rint(seconds * (if (index % 3 == 0) goalScale else 2 - goalScale)),
                )
                cursor = end
                record
            }
            CompletedWorkout(
                id = "debug-seed-$number-${division.raw}",
                templateName = template.name,
                division = division,
                startedAtEpochMs = start,
                finishedAtEpochMs = cursor,
                segments = records,
            )
        }
    }
}
