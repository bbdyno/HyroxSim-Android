package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlin.math.max

/**
 * 분석 단위. 러닝 8회와 록스존 전부는 각각 한 항목으로 묶는다.
 * 한 회씩 쪼개면 스테이션보다 항상 작아 보여서, 정작 가장 큰 손실이 눈에 띄지 않는다.
 */
sealed interface GapItemKind {
    /** 8회 러닝 합계. */
    data object Run : GapItemKind

    /** 록스존 전부의 합계. */
    data object RoxZone : GapItemKind

    /** 공식 스테이션 한 종목. */
    data class Station(val kind: StationKind) : GapItemKind
}

/** 격차 분석의 한 줄. "이 구간에서 목표 대비 몇 초를 잃었는가". */
data class GapItem(
    val kind: GapItemKind,
    /** 내 기록(초). */
    val actualSeconds: Double,
    /** 목표 구간 평균(초). */
    val referenceSeconds: Double,
    /** 전체 격차에서 이 구간이 차지하는 비중(0...1). 목표보다 빨랐던 구간은 0. */
    val share: Double,
) {
    /** 목표 대비 차이(초). 양수면 그만큼 느렸다 = 되찾을 수 있는 시간. */
    val deltaSeconds: Double get() = actualSeconds - referenceSeconds

    /** 목표보다 느렸는지 여부. */
    val isBehind: Boolean get() = deltaSeconds > 0
}

/** 한 기록에 대한 격차 분석 결과. */
data class GapAnalysis(
    /** 비교 대상이 된 목표. */
    val target: GapTarget,
    /** 목표의 완주 시간(초). */
    val targetTotalSeconds: Double,
    /** 목표가 위치한 퍼센타일(알 수 있을 때). */
    val targetPercentile: Double?,
    /** 내 구간 합계(초). 구간의 합이므로 항목 차이의 총합과 정확히 맞는다. */
    val actualTotalSeconds: Double,
    /** 차이 큰 순으로 정렬된 구간 목록. */
    val items: List<GapItem>,
    /** 참조 데이터 범위를 벗어난 목표라 구간 배분이 외삽인 경우 `true`. */
    val isReferenceExtrapolated: Boolean,
) {
    /** 목표 대비 전체 차이(초). 양수면 목표보다 느렸다. */
    val totalGapSeconds: Double get() = actualTotalSeconds - targetTotalSeconds

    /**
     * 느렸던 구간들에서만 모은 되찾을 수 있는 시간(초).
     *
     * [totalGapSeconds] 와 다를 수 있다. 어떤 구간은 이미 목표보다 빨랐기 때문이다.
     */
    val recoverableSeconds: Double get() = items.sumOf { max(0.0, it.deltaSeconds) }

    /** 이미 목표를 넘어선 기록인지 여부. */
    val isGoalAlreadyMet: Boolean get() = totalGapSeconds <= 0

    /** 느렸던 구간만 차이 큰 순으로. */
    val behindItems: List<GapItem> get() = items.filter { it.isBehind }
}

/**
 * 완료된 기록을 목표 구간 기록과 맞대어 "어디서 얼마를 줄여야 하는지" 계산한다.
 *
 * 순수 함수다. 입력은 기록·목표·참조 데이터뿐이고 시계도 저장소도 읽지 않는다.
 */
class GapAnalyzer(private val referenceProvider: GapReferenceProvider) {

    /**
     * 격차 분석을 계산한다.
     *
     * @param division 비교에 쓸 디비전. 생략하면 기록에 붙은 디비전을 쓴다.
     * @return 표준 HYROX 코스가 아니거나, 디비전을 알 수 없거나, 참조 데이터가 없으면 null.
     */
    fun analyze(workout: CompletedWorkout, target: GapTarget, division: HyroxDivision? = null): GapAnalysis? {
        val resolvedDivision = division ?: workout.division ?: return null
        if (!workout.isStandardHyroxCourse) return null
        val reference = referenceProvider.reference(target, resolvedDivision) ?: return null

        val stationKinds = workout.orderedStationKinds
        val stationRecords = workout.stationSegments
        if (stationKinds.size != stationRecords.size) return null

        val runActual = workout.runSegments.sumOf { it.activeSeconds }
        val roxActual = workout.roxZoneSegments.sumOf { it.activeSeconds }
        val hasRoxZone = workout.roxZoneSegments.isNotEmpty()

        // (종류, 내 기록, 기준)
        val raw = mutableListOf<Triple<GapItemKind, Double, Double>>()

        if (hasRoxZone) {
            raw += Triple(GapItemKind.Run, runActual, reference.runSeconds)
            raw += Triple(GapItemKind.RoxZone, roxActual, reference.roxZoneSeconds)
        } else {
            // 록스존 없이 달린 코스에서는 전환 시간이 러닝 기록 안에 들어 있다.
            // 기준도 러닝+록스존을 합쳐야 같은 것끼리 비교된다.
            raw += Triple(GapItemKind.Run, runActual, reference.runSeconds + reference.roxZoneSeconds)
        }

        for ((kind, record) in stationKinds.zip(stationRecords)) {
            val referenceSeconds = reference.stationSeconds[kind] ?: return null
            raw += Triple(GapItemKind.Station(kind), record.activeSeconds, referenceSeconds)
        }

        // 비중의 분모는 "느렸던 구간의 손실 합". 전체 격차를 분모로 쓰면 이미 목표보다
        // 빨랐던 구간이 손실을 상쇄해서 비중이 100%를 넘어 버린다.
        val totalLoss = raw.sumOf { max(0.0, it.second - it.third) }

        val items = raw
            .map { (kind, actual, ref) ->
                val delta = actual - ref
                GapItem(
                    kind = kind,
                    actualSeconds = actual,
                    referenceSeconds = ref,
                    share = if (totalLoss > 0) max(0.0, delta) / totalLoss else 0.0,
                )
            }
            // 차이가 같으면 공식 순서(러닝 → 록스존 → 스테이션 8개)로 고정해
            // 같은 입력이 항상 같은 순서를 내도록 한다.
            .sortedWith(compareByDescending<GapItem> { it.deltaSeconds }.thenBy { orderIndex(it.kind) })

        return GapAnalysis(
            target = target,
            targetTotalSeconds = reference.totalSeconds,
            targetPercentile = reference.percentile,
            actualTotalSeconds = raw.sumOf { it.second },
            items = items,
            isReferenceExtrapolated = reference.isExtrapolated,
        )
    }

    private fun orderIndex(kind: GapItemKind): Int = when (kind) {
        GapItemKind.Run -> 0
        GapItemKind.RoxZone -> 1
        is GapItemKind.Station -> 2 + standardStationIndex(kind.kind)
    }
}

/** 공식 순서에서의 위치. 공식 종목이 아니면 맨 뒤. */
internal fun standardStationIndex(kind: StationKind): Int =
    StationKind.standardOrder.indexOf(kind).let { if (it >= 0) it else StationKind.standardOrder.size }
