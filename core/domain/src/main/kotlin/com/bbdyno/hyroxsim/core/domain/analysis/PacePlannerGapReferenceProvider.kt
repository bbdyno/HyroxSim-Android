package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.PacePlanner
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.pace.dataKey
import kotlin.math.roundToInt

/**
 * `PacePlanner` 로 구간별 기준 기록을 만드는 프로바이더.
 *
 * 페이스 플래너와 같은 계산을 쓴다. 목표 시간 → `PacePlanner.computePlan` → 8회 러닝
 * 합계·스테이션 8개. 러닝 시간에 섞여 있는 록스존은 플래너가 알려주는 비율로 떼어 낸다
 * (플래너가 화면에 러닝/록스존을 나눠 보여줄 때 쓰는 그 비율).
 *
 * 플래너를 건드리는 코드는 이 파일 맨 아래 "플래너 접근" 구역에만 있다. 플래너 API 가
 * 바뀌면 거기만 고치면 된다.
 */
class PacePlannerGapReferenceProvider(
    private val planner: PacePlanner,
    private val mode: PacePlanner.RunMode = PacePlanner.RunMode.Adaptive,
) : GapReferenceProvider {

    override fun reference(target: GapTarget, division: HyroxDivision): GapReference? {
        val goalSeconds = resolveGoalSeconds(target, division) ?: return null
        if (goalSeconds <= 0) return null
        val split = plannerSplit(planner, goalSeconds, division, mode) ?: return null

        val stations = mutableMapOf<StationKind, Double>()
        for ((key, seconds) in split.stationSecondsByDataKey) {
            val kind = StationKind.standardOrder.firstOrNull { it.dataKey == key } ?: continue
            stations[kind] = seconds.toDouble()
        }
        if (stations.size != StationKind.standardOrder.size) return null

        return GapReference(
            totalSeconds = split.totalSeconds.toDouble(),
            runSeconds = split.runSeconds.toDouble(),
            roxZoneSeconds = split.roxZoneSeconds.toDouble(),
            stationSeconds = stations,
            percentile = split.percentile,
            // 목표가 데이터 바깥이면 스테이션 배분은 가장자리 버킷에 고정된 값이다.
            // 그대로 격차를 계산하면 차이가 전부 러닝으로 쏠린 가짜 분석이 나온다.
            isExtrapolated = !split.isInDataRange || split.totalSeconds != goalSeconds,
        )
    }

    private fun resolveGoalSeconds(target: GapTarget, division: HyroxDivision): Int? = when (target) {
        is GapTarget.FinishTime ->
            if (target.seconds.isFinite() && target.seconds > 0) target.seconds.roundToInt() else null

        is GapTarget.Percentile ->
            if (target.value.isFinite() && target.value > 0 && target.value <= 100) {
                finishSeconds(target.value, plannerCurve(planner, division))
            } else {
                null
            }
    }

    /**
     * 퍼센타일 → 완주 시간(초). 버킷 중앙값끼리 선형 보간한다.
     *
     * 버킷은 시간 오름차순이고 퍼센타일도 같이 오름차순이다(느릴수록 순위가 낮다).
     */
    private fun finishSeconds(percentile: Double, curve: List<CurvePoint>): Int? {
        val first = curve.firstOrNull() ?: return null
        val last = curve.last()

        if (percentile <= first.percentile) return (first.minutes * 60).roundToInt()

        for ((index, point) in curve.withIndex()) {
            if (point.percentile < percentile) continue
            if (index == 0) return (point.minutes * 60).roundToInt()

            val previous = curve[index - 1]
            val span = point.percentile - previous.percentile
            if (span <= 0) return (point.minutes * 60).roundToInt()

            val t = (percentile - previous.percentile) / span
            val minutes = previous.minutes + (point.minutes - previous.minutes) * t
            return (minutes * 60).roundToInt()
        }

        return (last.minutes * 60).roundToInt()
    }

    companion object {
        /** 번들 데이터를 읽어 프로바이더를 만든다. 리소스가 없거나 못 읽으면 예외. */
        fun bundled(mode: PacePlanner.RunMode = PacePlanner.RunMode.Adaptive): PacePlannerGapReferenceProvider =
            PacePlannerGapReferenceProvider(plannerBundled(), mode)
    }
}

/**
 * 완주 시간 → 퍼센타일. v4 표를 못 읽을 때 쓰는 대체 소스(v3 버킷)를 끼우는 자리다.
 *
 * 분석기가 `PacePlanner` 를 직접 받지 않는 이유: 플래너 접근을 이 파일에 모아 두기 위해서다.
 */
fun interface FinishPercentileSource {
    fun percentile(totalSeconds: Double, division: HyroxDivision): Double?
}

/** 플래너의 완주 시간 → 퍼센타일을 진척 분석의 대체 소스로 쓴다. */
fun PacePlanner.asFinishPercentileSource(): FinishPercentileSource =
    FinishPercentileSource { totalSeconds, division -> plannerPercentile(this, totalSeconds, division) }

// ---------------------------------------------------------------------------------------
// 플래너 접근 — `PacePlanner` / `PacePlan` 의 멤버를 읽는 곳은 아래 네 함수뿐이다.
// ---------------------------------------------------------------------------------------

/** 플래너가 내놓은 계획을 격차 분석이 쓰는 모양으로 줄인 것. */
private class PlannerSplit(
    val totalSeconds: Int,
    val runSeconds: Int,
    val roxZoneSeconds: Int,
    val stationSecondsByDataKey: Map<String, Int>,
    val percentile: Double?,
    /** 목표가 데이터가 실제로 덮는 완주 시간 범위 안인지. */
    val isInDataRange: Boolean,
)

/** 버킷 하나의 (중앙 시간, 중앙 퍼센타일). */
private class CurvePoint(val minutes: Double, val percentile: Double)

private fun plannerBundled(): PacePlanner = PacePlanner.loadBundled()

private fun plannerSplit(
    planner: PacePlanner,
    goalSeconds: Int,
    division: HyroxDivision,
    mode: PacePlanner.RunMode,
): PlannerSplit? {
    val plan = planner.computePlan(goalSeconds, division, mode) ?: return null
    val buckets = planner.data.divisions[division.raw]?.buckets
    val first = buckets?.firstOrNull() ?: return null
    val last = buckets.last()

    // `runTimes` 는 록스존을 포함한 러닝 구간이다. 화면과 같은 비율로 분리한다.
    val (run, rox) = plan.splitRunRox(plan.runTotal)
    return PlannerSplit(
        totalSeconds = plan.computedTotal,
        runSeconds = run,
        roxZoneSeconds = rox,
        stationSecondsByDataKey = plan.stationTimes,
        percentile = plan.percentile,
        // 첫 버킷의 아래 끝 ~ 마지막 버킷의 위 끝 (iOS `PacePlanner.goalRange`).
        isInDataRange = goalSeconds >= first.loMin * 60 && goalSeconds <= last.hiMin * 60,
    )
}

private fun plannerCurve(planner: PacePlanner, division: HyroxDivision): List<CurvePoint> =
    planner.data.divisions[division.raw]?.buckets.orEmpty().map {
        CurvePoint(
            minutes = (it.loMin + it.hiMin) / 2.0,
            percentile = (it.pctRange[0] + it.pctRange[1]) / 2.0,
        )
    }

private fun plannerPercentile(planner: PacePlanner, totalSeconds: Double, division: HyroxDivision): Double? =
    planner.interpolate(totalSeconds / 60, division)?.percentile
