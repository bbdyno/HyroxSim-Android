package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlin.math.abs

private const val STANDARD_RUN_METERS = 1000.0
private const val SEGMENTS_WITH_ROX = 31
private const val SEGMENTS_WITHOUT_ROX = 16

/** 기록에 남은 표시 이름을 공식 스테이션으로 되돌린다. 공식 이름이 아니면 null. */
fun CompletedWorkout.stationKind(record: SegmentRecord): StationKind? {
    val name = resolvedStationDisplayName(record) ?: return null
    return StationKind.standardOrder.firstOrNull { it.displayName == name }
}

/** 스테이션 기록을 수행 순서대로. 공식 종목이 아니면 [StationKind.Custom]. */
val CompletedWorkout.orderedStationKinds: List<StationKind>
    get() = stationSegments.map { stationKind(it) ?: StationKind.Custom }

/**
 * 공식 코스(8 × 1km 러닝 + 공식 8개 스테이션) 그대로 완주한 기록인지.
 *
 * 계획 거리가 없는 옛 기록은 표준으로 인정하지 않는다. GPS 실측 거리로 대신 채우면
 * 1,000m 를 살짝 벗어난 값 때문에 판정이 흔들린다.
 */
val CompletedWorkout.isStandardHyroxCourse: Boolean
    get() {
        val usesRoxZone = segments.any { it.type == SegmentType.RoxZone }
        val logical = segments.filter { it.type != SegmentType.RoxZone }
        val stations = StationKind.standardOrder
        if (logical.size != stations.size * 2) return false
        if (segments.size != if (usesRoxZone) SEGMENTS_WITH_ROX else SEGMENTS_WITHOUT_ROX) return false

        logical.forEachIndexed { index, record ->
            if (index % 2 == 0) {
                val distance = record.plannedDistanceMeters ?: return false
                if (record.type != SegmentType.Run || abs(distance - STANDARD_RUN_METERS) >= 0.5) return false
            } else {
                if (record.type != SegmentType.Station || stationKind(record) != stations[index / 2]) return false
            }
        }
        return true
    }

/** 일시정지를 뺀 구간 시간(초). */
internal val SegmentRecord.activeSeconds: Double get() = activeDurationMs / 1000.0

/** 일시정지를 뺀 전체 시간(초). */
val CompletedWorkout.totalActiveSeconds: Double get() = totalActiveDurationMs / 1000.0

/**
 * 공식 코스 완주 기록으로 볼 수 있는 가장 짧은 시간(초).
 *
 * 세계 기록도 50분대다. 이보다 짧은 "완주" 는 화면을 넘겨 본 것이거나 시계가 잘못된 것이라
 * 순위·약점·예상 기록의 근거로 쓰지 않는다.
 */
const val MIN_PLAUSIBLE_FINISH_SECONDS: Double = 30.0 * 60.0

/** 실제 대회에서 나올 수 있는 완주 시간인지. */
fun isPlausibleFinish(seconds: Double): Boolean = seconds >= MIN_PLAUSIBLE_FINISH_SECONDS
