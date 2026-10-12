package com.bbdyno.hyroxsim.core.domain

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.UUID

@Serializable
data class WorkoutTemplate(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val division: HyroxDivision? = null,
    val segments: List<WorkoutSegment>,
    val usesRoxZone: Boolean = true,
    val createdAtEpochMs: Long = Instant.now().toEpochMilli(),
    val isBuiltIn: Boolean = false,
) {
    val totalRunDistanceMeters: Double
        get() = segments.filter { it.type == SegmentType.Run }
            .mapNotNull { it.distanceMeters }
            .sum()

    val stationCount: Int
        get() = segments.count { it.type == SegmentType.Station }

    val estimatedDurationSeconds: Double
        get() = segments.sumOf {
            it.goalDurationSeconds ?: WorkoutSegment.defaultGoal(it.type, it.distanceMeters)
        }

    val logicalSegments: List<WorkoutSegment>
        get() = segments.filter { it.type != SegmentType.RoxZone }

    /** 세그먼트마다 목표 시간(초)을 입힌 사본. 길이가 다르면 그대로 돌려준다. */
    fun withTargets(targetSeconds: List<Int>): WorkoutTemplate {
        if (targetSeconds.size != segments.size) return this
        return copy(
            segments = segments.mapIndexed { index, segment ->
                segment.copy(goalDurationSeconds = targetSeconds[index].toDouble())
            },
        )
    }

    companion object {
        const val BUILTIN_PREFIX = "builtin:"

        /** 디비전 프리셋의 고정 ID. 화면 이동 키와 목표 저장 키로 같이 쓴다. */
        fun builtInId(division: HyroxDivision): String = BUILTIN_PREFIX + division.raw

        /**
         * Canonical HYROX preset: 8×(Run + Station) with ROX Zone transitions
         * between every (run, station) and (station, run) pair. Totals 31 segments.
         */
        fun hyroxPreset(division: HyroxDivision): WorkoutTemplate {
            val stationSpecs = HyroxDivisionSpec.stationsFor(division)
            val logical = buildList {
                repeat(8) { i ->
                    add(WorkoutSegment.run(1000.0))
                    val spec = stationSpecs[i]
                    add(
                        WorkoutSegment.station(
                            kind = spec.kind,
                            target = spec.target,
                            weightKg = spec.weightKg,
                            weightNote = spec.weightNote,
                        )
                    )
                }
            }
            // 프리셋은 저장하지 않고 매번 조립한다. ID 가 매번 달라지면 저장해 둔 목표를 다시
            // 찾을 수 없으므로 템플릿과 세그먼트 ID 를 디비전에서 고정으로 만든다.
            val templateId = builtInId(division)
            val materialized = materialize(logical, usesRoxZone = true)
                .mapIndexed { index, segment -> segment.copy(id = "$templateId#$index") }
            return WorkoutTemplate(
                id = templateId,
                createdAtEpochMs = 0L,
                name = "HYROX ${division.displayName}",
                division = division,
                segments = materialized,
                usesRoxZone = true,
                isBuiltIn = true,
            )
        }

        fun materialize(
            logicalSegments: List<WorkoutSegment>,
            usesRoxZone: Boolean,
            preservedRoxZones: List<WorkoutSegment> = emptyList(),
        ): List<WorkoutSegment> {
            if (!usesRoxZone) return logicalSegments
            val out = mutableListOf<WorkoutSegment>()
            var preservedIdx = 0
            logicalSegments.forEachIndexed { i, seg ->
                out.add(seg)
                if (i < logicalSegments.lastIndex && needsRoxZoneBetween(seg, logicalSegments[i + 1])) {
                    out.add(
                        preservedRoxZones.getOrNull(preservedIdx++) ?: WorkoutSegment.roxZone()
                    )
                }
            }
            return out
        }

        private fun needsRoxZoneBetween(a: WorkoutSegment, b: WorkoutSegment): Boolean = when {
            a.type == SegmentType.Run && b.type == SegmentType.Station -> true
            a.type == SegmentType.Station && b.type == SegmentType.Run -> true
            else -> false
        }
    }
}
