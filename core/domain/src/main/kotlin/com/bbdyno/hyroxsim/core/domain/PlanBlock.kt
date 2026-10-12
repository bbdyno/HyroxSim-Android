package com.bbdyno.hyroxsim.core.domain

/** 띠의 한 칸에 해당하는 계획 단위: 런 블록(런 + 앞뒤 록스존) 또는 스테이션. */
data class PlanBlock(
    /** `R1`, `01` 같은 짧은 표지. */
    val tag: String,
    /** 런이면 거리(m), 스테이션이면 null. */
    val runDistanceMeters: Double?,
    val stationKind: StationKind?,
    val goalSeconds: Double,
    val isStation: Boolean,
    /** 이 칸에 들어간 세그먼트의 위치 (템플릿 기준). */
    val segmentIndices: List<Int>,
)

/** 표와 띠 옆에 들어가는 짧은 대문자 이름. */
val StationKind.courseLabel: String
    get() = when (this) {
        StationKind.SkiErg -> "SKIERG"
        StationKind.SledPush -> "SLED PUSH"
        StationKind.SledPull -> "SLED PULL"
        StationKind.BurpeeBroadJumps -> "BURPEE BJ"
        StationKind.Rowing -> "ROWING"
        StationKind.FarmersCarry -> "FARMERS"
        StationKind.SandbagLunges -> "LUNGES"
        StationKind.WallBalls -> "WALL BALLS"
        StationKind.Custom -> "STATION"
    }

/**
 * 템플릿을 띠 칸으로 나눈다. 런과 그 앞뒤 록스존은 한 칸, 스테이션은 한 칸씩.
 * 요약 화면의 "러닝 n + 록스존 / 스테이션" 묶음과 같은 규칙이다.
 */
val WorkoutTemplate.planBlocks: List<PlanBlock>
    get() = groupIntoBlocks(
        count = segments.size,
        typeAt = { segments[it].type },
        goalAt = { segments[it].goalDurationSeconds ?: WorkoutSegment.defaultGoal(segments[it].type, segments[it].distanceMeters) },
        distanceAt = { segments[it].distanceMeters },
        stationAt = { segments[it].stationKind },
    )

internal fun groupIntoBlocks(
    count: Int,
    typeAt: (Int) -> SegmentType,
    goalAt: (Int) -> Double,
    distanceAt: (Int) -> Double?,
    stationAt: (Int) -> StationKind?,
): List<PlanBlock> {
    val blocks = mutableListOf<PlanBlock>()
    var runGoal = 0.0
    var runDistance = 0.0
    val runIndices = mutableListOf<Int>()
    var runIndex = 0
    var stationIndex = 0

    fun flushRun() {
        if (runIndices.isEmpty()) return
        runIndex += 1
        blocks += PlanBlock(
            tag = "R$runIndex",
            runDistanceMeters = runDistance,
            stationKind = null,
            goalSeconds = runGoal,
            isStation = false,
            segmentIndices = runIndices.toList(),
        )
        runGoal = 0.0
        runDistance = 0.0
        runIndices.clear()
    }

    for (index in 0 until count) {
        when (typeAt(index)) {
            SegmentType.Run, SegmentType.RoxZone -> {
                runIndices += index
                runGoal += goalAt(index)
                if (typeAt(index) == SegmentType.Run) runDistance += distanceAt(index) ?: 0.0
            }
            SegmentType.Station -> {
                flushRun()
                stationIndex += 1
                blocks += PlanBlock(
                    tag = "%02d".format(stationIndex),
                    runDistanceMeters = null,
                    stationKind = stationAt(index),
                    goalSeconds = goalAt(index),
                    isStation = true,
                    segmentIndices = listOf(index),
                )
            }
        }
    }
    flushRun()
    return blocks
}

/** 완료한 운동의 한 칸: 계획 칸에 실제 기록을 붙인 것. */
data class ResultBlock(
    val tag: String,
    val runDistanceMeters: Double?,
    /** 스테이션 표시 이름 (기록에 남은 이름). */
    val stationName: String?,
    val stationKind: StationKind?,
    val isStation: Boolean,
    val actualSeconds: Double,
    /** 목표가 없던 구간이면 null. */
    val goalSeconds: Double?,
) {
    /** 실제 − 목표(초). 양수면 목표보다 느렸다. */
    val deltaSeconds: Double? get() = goalSeconds?.let { actualSeconds - it }
}

/** 기록을 런 블록 / 스테이션 칸으로 묶는다. 중간에 끝낸 운동이면 달린 데까지만 나온다. */
val CompletedWorkout.resultBlocks: List<ResultBlock>
    get() {
        val records = segments
        val blocks = groupIntoBlocks(
            count = records.size,
            typeAt = { records[it].type },
            goalAt = { records[it].goalDurationSeconds ?: 0.0 },
            distanceAt = { records[it].plannedDistanceMeters },
            stationAt = { index ->
                val name = resolvedStationDisplayName(records[index])
                StationKind.standardOrder.firstOrNull { it.displayName == name }
            },
        )
        return blocks.map { block ->
            val members = block.segmentIndices.map { records[it] }
            val hasGoal = members.all { it.goalDurationSeconds != null }
            ResultBlock(
                tag = block.tag,
                runDistanceMeters = block.runDistanceMeters,
                stationName = if (block.isStation) resolvedStationDisplayName(members.first()) else null,
                stationKind = block.stationKind,
                isStation = block.isStation,
                actualSeconds = members.sumOf { it.activeDurationMs } / 1000.0,
                goalSeconds = if (hasGoal) block.goalSeconds else null,
            )
        }
    }
