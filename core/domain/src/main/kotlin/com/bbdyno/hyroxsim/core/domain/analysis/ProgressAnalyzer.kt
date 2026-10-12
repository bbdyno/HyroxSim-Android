package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataSnapshot
import kotlin.math.roundToInt

/**
 * 진척 추적이 한 줄로 다루는 구간.
 *
 * 러닝 8회와 록스존 전부는 각각 하나로 묶는다. 한 회씩 쪼개면 스테이션보다 늘 작아
 * 보여서, 정작 시간을 가장 많이 잃는 곳이 눈에 띄지 않는다([GapItemKind] 와 같은 이유).
 */
sealed interface ProgressSegmentKind {
    /** 8회 러닝 합계. */
    data object Run : ProgressSegmentKind

    /** 록스존 전부의 합계. */
    data object RoxZone : ProgressSegmentKind

    /** 공식 스테이션 한 종목. */
    data class Station(val kind: StationKind) : ProgressSegmentKind

    /** 화면·정렬에서 쓰는 고정 순서(러닝 → 록스존 → 공식 스테이션 8개). */
    val orderIndex: Int
        get() = when (this) {
            Run -> 0
            RoxZone -> 1
            is Station -> 2 + standardStationIndex(kind)
        }
}

/** 차트 한 점. 기록 하나에서 뽑은 (날짜, 초). */
data class ProgressSeriesPoint(
    /** 원본 기록의 ID. 같은 날 두 번 뛰어도 점이 겹치지 않는다. */
    val id: String,
    val dateEpochMs: Long,
    val seconds: Double,
)

/**
 * 진척 추적이 읽어 들인 기록 하나.
 *
 * 원본 `CompletedWorkout` 이 아니라 "비교할 수 있는 형태로 정리된" 값이다. 여기 들어온
 * 기록은 이미 손상 검사와 표준 코스 검사를 통과했으므로, 화면은 다시 검사하지 않는다.
 */
data class ProgressRecord(
    val id: String,
    val finishedAtEpochMs: Long,
    val templateName: String,
    val division: HyroxDivision,
    /**
     * 구간 활성 시간의 합(일시정지 제외).
     *
     * 벽시계 시간이 아니라 구간 합을 쓴다. 구간별 추세와 총시간 추세가 같은 기준이어야
     * "어디서 줄었는지"가 총시간 변화와 맞아떨어진다.
     */
    val totalSeconds: Double,
    val runSeconds: Double,
    val roxZoneSeconds: Double,
    val stationSeconds: Map<StationKind, Double>,
    /** 러닝 구간 기록을 수행 순서대로. 표준 코스라면 8개. */
    val runSplits: List<Double>,
    /** 첫 러닝 페이스(초/km). 계획 거리를 모르면 null. */
    val firstRunPaceSecondsPerKm: Double?,
    /** 러닝 저하율 = 마지막 런 ÷ 첫 런. 1.0 이면 처음과 끝이 같은 속도다. */
    val runFadeRatio: Double?,
    /** 이 완주 시간의 퍼센타일(낮을수록 빠름). 참조 데이터가 없으면 null. */
    val percentile: Double?,
    /** 록스존을 따로 기록한 코스인지. */
    val usesRoxZone: Boolean,
) {
    val firstRunSeconds: Double? get() = runSplits.firstOrNull()
    val lastRunSeconds: Double? get() = runSplits.lastOrNull()

    fun seconds(kind: ProgressSegmentKind): Double? = when (kind) {
        ProgressSegmentKind.Run -> runSeconds
        ProgressSegmentKind.RoxZone -> if (usesRoxZone) roxZoneSeconds else null
        is ProgressSegmentKind.Station -> stationSeconds[kind.kind]
    }
}

/** 한 구간이 첫 기록에서 최근 기록까지 어떻게 움직였는지. */
data class ProgressSegmentTrend(
    val kind: ProgressSegmentKind,
    /** 가장 오래된 기록의 값(초). */
    val earliestSeconds: Double,
    /** 가장 최근 기록의 값(초). */
    val latestSeconds: Double,
    /** 지금까지의 최고 기록(초). */
    val bestSeconds: Double,
) {
    /** 최근 − 최초(초). 음수면 그만큼 빨라졌다. */
    val deltaSeconds: Double get() = latestSeconds - earliestSeconds
    val isImproving: Boolean get() = deltaSeconds < 0
}

/** 저장된 기록 전체를 시간순으로 정리한 결과. */
data class ProgressReport(
    /** 비교 기준이 된 디비전. 읽을 수 있는 기록이 하나도 없으면 null. */
    val division: HyroxDivision?,
    /** 오래된 → 최근 순. */
    val records: List<ProgressRecord>,
    /** 구간별 추세. 최근 기록에서 오래 걸린 순. */
    val segmentTrends: List<ProgressSegmentTrend>,
    /** 숫자를 믿을 수 없어 건너뛴 기록 수. */
    val skippedCorruptCount: Int,
    /** 표준 코스가 아니거나 디비전이 달라 같이 비교할 수 없어 뺀 기록 수. */
    val skippedIncompatibleCount: Int,
) {
    /** 추세를 말할 수 있을 만큼 기록이 쌓였는지. 한 건으로는 "변화"가 없다. */
    val hasEnoughRecords: Boolean get() = records.size >= ProgressAnalyzer.MINIMUM_RECORD_COUNT

    val earliest: ProgressRecord? get() = records.firstOrNull()
    val latest: ProgressRecord? get() = records.lastOrNull()

    /** 가장 빨랐던 기록. */
    val fastest: ProgressRecord? get() = records.minByOrNull { it.totalSeconds }

    /** 최근 − 최초 완주 시간(초). 음수면 빨라졌다. */
    val totalDeltaSeconds: Double?
        get() {
            if (!hasEnoughRecords) return null
            val first = earliest ?: return null
            val last = latest ?: return null
            return last.totalSeconds - first.totalSeconds
        }

    /** 최근 − 최초 퍼센타일. 음수면 순위가 올라갔다(퍼센타일은 낮을수록 빠름). */
    val percentileDelta: Double?
        get() {
            if (!hasEnoughRecords) return null
            val known = records.mapNotNull { it.percentile }
            if (known.size < ProgressAnalyzer.MINIMUM_RECORD_COUNT) return null
            return known.last() - known.first()
        }

    /** 스테이션과 록스존만. 러닝 합계(≈총시간의 절반)를 빼야 나머지가 한 차트에서 보인다. */
    val stationTrends: List<ProgressSegmentTrend>
        get() = segmentTrends.filter { it.kind != ProgressSegmentKind.Run }

    fun series(kind: ProgressSegmentKind): List<ProgressSeriesPoint> = records.mapNotNull { record ->
        record.seconds(kind)?.let { ProgressSeriesPoint(record.id, record.finishedAtEpochMs, it) }
    }

    /** 완주 시간 추세. */
    val totalSeries: List<ProgressSeriesPoint>
        get() = records.map { ProgressSeriesPoint(it.id, it.finishedAtEpochMs, it.totalSeconds) }

    companion object {
        /** 아직 아무것도 읽지 않은 상태. */
        val Empty = ProgressReport(
            division = null,
            records = emptyList(),
            segmentTrends = emptyList(),
            skippedCorruptCount = 0,
            skippedIncompatibleCount = 0,
        )
    }
}

/**
 * 완료된 기록들을 시간순으로 읽어 "무엇이 나아졌고 무엇이 그대로인지" 계산한다.
 *
 * 순수 함수다. 입력은 기록 목록과 참조 데이터뿐이고 시계도 저장소도 읽지 않는다.
 * 참조 데이터는 v4 퍼센타일 표([PaceDataSnapshot])를 먼저 쓰고, 없으면 [fallback]
 * (v3 버킷)으로 떨어진다. 둘 다 없으면 퍼센타일만 비고 나머지는 그대로 나온다.
 */
class ProgressAnalyzer(
    private val paceData: PaceDataSnapshot? = null,
    private val fallback: FinishPercentileSource? = null,
) {

    /**
     * 기록들을 시간순으로 정리한다.
     *
     * @param workouts 저장된 기록. 순서는 상관없다.
     * @param division 비교할 디비전. 생략하면 가장 최근에 읽을 수 있었던 기록의 디비전을 쓴다.
     *   디비전을 섞으면 무게도 횟수도 다른 경기를 같은 선으로 잇게 된다.
     */
    fun analyze(workouts: List<CompletedWorkout>, division: HyroxDivision? = null): ProgressReport {
        var corrupt = 0
        var incompatible = 0
        val readable = mutableListOf<CompletedWorkout>()

        for (workout in workouts) {
            if (!isReadable(workout)) {
                corrupt += 1
                continue
            }
            if (workout.division == null || !workout.isStandardHyroxCourse) {
                incompatible += 1
                continue
            }
            readable += workout
        }

        val sorted = readable.sortedBy { it.finishedAtEpochMs }
        val targetDivision = division ?: sorted.lastOrNull()?.division
            ?: return ProgressReport(
                division = null,
                records = emptyList(),
                segmentTrends = emptyList(),
                skippedCorruptCount = corrupt,
                skippedIncompatibleCount = incompatible,
            )

        val records = mutableListOf<ProgressRecord>()
        for (workout in sorted) {
            if (workout.division != targetDivision) {
                incompatible += 1
                continue
            }
            val record = makeRecord(workout, targetDivision)
            if (record == null) {
                // 표준 코스 검사를 통과했는데 스테이션을 못 읽는 경우다 — 숫자를 지어내는
                // 대신 손상으로 센다.
                corrupt += 1
                continue
            }
            records += record
        }

        return ProgressReport(
            division = targetDivision,
            records = records,
            segmentTrends = trends(records),
            skippedCorruptCount = corrupt,
            skippedIncompatibleCount = incompatible,
        )
    }

    private fun makeRecord(workout: CompletedWorkout, division: HyroxDivision): ProgressRecord? {
        val stationKinds = workout.orderedStationKinds
        val stationRecords = workout.stationSegments
        if (stationKinds.size != stationRecords.size) return null

        val stationSeconds = mutableMapOf<StationKind, Double>()
        for ((kind, record) in stationKinds.zip(stationRecords)) {
            // 같은 종목이 두 번 나오는 코스는 표준이 아니므로 여기 오지 않는다.
            stationSeconds[kind] = record.activeSeconds
        }
        if (stationSeconds.size != stationRecords.size) return null

        val runRecords = workout.runSegments
        val runSplits = runRecords.map { it.activeSeconds }
        val roxSegments = workout.roxZoneSegments
        val totalSeconds = workout.totalActiveSeconds

        val firstRunDistance = runRecords.firstOrNull()?.plannedDistanceMeters ?: STANDARD_RUN_DISTANCE_METERS
        val firstRun = runSplits.firstOrNull()
        val firstRunPace =
            if (firstRun != null && firstRunDistance > 0) firstRun / (firstRunDistance / 1000) else null

        val fade =
            if (runSplits.size >= 2 && runSplits.first() > 0) runSplits.last() / runSplits.first() else null

        return ProgressRecord(
            id = workout.id,
            finishedAtEpochMs = workout.finishedAtEpochMs,
            templateName = workout.templateName,
            division = division,
            totalSeconds = totalSeconds,
            runSeconds = runSplits.sum(),
            roxZoneSeconds = roxSegments.sumOf { it.activeSeconds },
            stationSeconds = stationSeconds,
            runSplits = runSplits,
            firstRunPaceSecondsPerKm = firstRunPace,
            runFadeRatio = fade,
            percentile = percentile(totalSeconds, division),
            usesRoxZone = roxSegments.isNotEmpty(),
        )
    }

    /** v4 표를 먼저 읽고, 없으면 v3 버킷으로 떨어진다. */
    private fun percentile(seconds: Double, division: HyroxDivision): Double? {
        if (!seconds.isFinite() || seconds <= 0) return null
        paceData?.datasetOrNull(division)?.let { return it.percentileForGoalSeconds(seconds.roundToInt()) }
        return fallback?.percentile(seconds, division)
    }

    companion object {
        /** 추세를 그리기 위한 최소 기록 수. */
        const val MINIMUM_RECORD_COUNT = 2

        /**
         * 이보다 긴 기록은 숫자를 믿지 않는다. 가장 느린 공식 기록도 4시간을 넘지 않고,
         * 종료 신호를 놓친 채 밤새 열려 있던 세션이 실제로 이 모양으로 저장된 적이 있다.
         */
        const val MAXIMUM_PLAUSIBLE_TOTAL_SECONDS: Double = 12.0 * 60 * 60

        /** 첫 러닝 페이스를 계산할 때 쓰는 기본 거리. 공식 코스의 한 랩. */
        const val STANDARD_RUN_DISTANCE_METERS: Double = 1000.0

        /**
         * 홈에 진척 화면으로 가는 줄을 보여 줄지. 저장된 운동이 하나라도 있으면 보여 준다
         * (iOS `HomeViewModel.showsProgressEntry`). 추세가 아직 없으면 화면 안에서
         * [ProgressReport.hasEnoughRecords] 로 안내한다.
         */
        fun showsHomeEntry(savedWorkoutCount: Int): Boolean = savedWorkoutCount > 0

        internal fun trends(records: List<ProgressRecord>): List<ProgressSegmentTrend> {
            if (records.size < MINIMUM_RECORD_COUNT) return emptyList()
            val earliest = records.first()
            val latest = records.last()

            val kinds = mutableListOf<ProgressSegmentKind>(ProgressSegmentKind.Run)
            if (records.all { it.usesRoxZone }) kinds += ProgressSegmentKind.RoxZone
            kinds += StationKind.standardOrder.map { ProgressSegmentKind.Station(it) }

            return kinds.mapNotNull { kind ->
                val first = earliest.seconds(kind) ?: return@mapNotNull null
                val last = latest.seconds(kind) ?: return@mapNotNull null
                val best = records.mapNotNull { it.seconds(kind) }.minOrNull() ?: minOf(first, last)
                ProgressSegmentTrend(kind, earliestSeconds = first, latestSeconds = last, bestSeconds = best)
            }.sortedWith(
                // 시간을 가장 많이 쓰는 구간이 위로. 월볼·버피·런지가 여기 올라온다.
                compareByDescending<ProgressSegmentTrend> { it.latestSeconds }.thenBy { it.kind.orderIndex },
            )
        }

        /**
         * 숫자를 믿을 수 있는 기록인지.
         *
         * 워치가 죽은 뒤 복구된 기록, 종료 신호를 놓친 세션, 마이그레이션이 덜 된 행에서
         * 음수·며칠짜리 구간이 실제로 나온다. 한 건이 그렇다고 화면 전체를 비우는 대신
         * 그 건만 빼고 몇 건을 뺐는지 알려 준다.
         */
        fun isReadable(workout: CompletedWorkout): Boolean {
            if (workout.segments.isEmpty()) return false
            if (workout.finishedAtEpochMs < workout.startedAtEpochMs) return false
            if (workout.segments.any { it.activeDurationMs < 0 }) return false

            val total = workout.totalActiveSeconds
            return total.isFinite() && total > 0 && total <= MAXIMUM_PLAUSIBLE_TOTAL_SECONDS
        }
    }
}
