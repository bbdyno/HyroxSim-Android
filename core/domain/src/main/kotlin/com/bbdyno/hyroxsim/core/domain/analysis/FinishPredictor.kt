package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset

/** 대회 예상 완주 기록. */
data class FinishPrediction(
    val division: HyroxDivision,
    /** 예상 완주 시간(초). */
    val seconds: Double,
    /** 예상 범위. 근거가 된 기록 가운데 가장 빠른 것과 느린 것. */
    val fastestSeconds: Double,
    val slowestSeconds: Double,
    val confidence: Confidence,
    /** 근거가 된 기록 수. */
    val basedOn: Int,
    /** 근거가 된 가장 최근 기록의 시각(epoch ms). */
    val latestEpochMs: Long,
    /** 주당 변화(초). 음수면 빨라지는 중. 기록이 2개 미만이거나 기간이 1주 미만이면 null. */
    val trendSecondsPerWeek: Double?,
    /** 예상 기록이 실제 대회 참가자 중 상위 몇 % 인지. */
    val topPercent: Double?,
    /** 등록한 대회 목표가 있으면, 예상 − 목표(초). 양수면 목표보다 느리다. */
    val gapToGoalSeconds: Double?,
) {
    /** 예측을 얼마나 믿을 만한지. 근거가 된 기록 수로만 정한다. */
    enum class Confidence { Low, Medium, High }
}

/**
 * 최근 공식 코스 기록으로 대회 기록을 예상한다.
 *
 * 일부러 단순하다. 훈련 세션이나 커스텀 운동은 쓰지 않는다 — 공식 코스를 처음부터 끝까지
 * 달린 기록만이 대회 기록과 같은 것을 잰다. 예상값은 최근 3개 기록의 가중 평균(최신일수록
 * 무겁게)이고, 추세를 미래로 늘려 잡지 않는다.
 */
object FinishPredictor {

    /** 이보다 오래된 기록은 지금 체력을 말해 주지 않는다고 본다. */
    const val LOOKBACK_DAYS = 180
    private val weights = listOf(3.0, 2.0, 1.0)
    private const val DAY_MS = 86_400_000L

    fun predict(
        workouts: List<CompletedWorkout>,
        division: HyroxDivision,
        dataset: PaceDataset? = null,
        goalSeconds: Double? = null,
        nowEpochMs: Long,
    ): FinishPrediction? {
        val cutoff = nowEpochMs - LOOKBACK_DAYS * DAY_MS
        val races = workouts
            .filter { it.division == division && it.finishedAtEpochMs >= cutoff && it.finishedAtEpochMs <= nowEpochMs }
            .filter { it.isStandardHyroxCourse && isPlausibleFinish(it.totalActiveSeconds) }
            .sortedByDescending { it.finishedAtEpochMs }
        val latest = races.firstOrNull() ?: return null

        val recent = races.take(weights.size)
        val times = recent.map { it.totalActiveSeconds }
        val usedWeights = weights.take(times.size)
        val seconds = times.zip(usedWeights).sumOf { (t, w) -> t * w } / usedWeights.sum()

        val confidence = when (races.size) {
            1 -> FinishPrediction.Confidence.Low
            2 -> FinishPrediction.Confidence.Medium
            else -> FinishPrediction.Confidence.High
        }

        var topPercent: Double? = null
        if (dataset != null && dataset.division == division) {
            topPercent = PercentileCurve.of(dataset.gridP, dataset.overallS)?.topPercent(seconds)?.value
        }

        return FinishPrediction(
            division = division,
            seconds = seconds,
            fastestSeconds = times.min(),
            slowestSeconds = times.max(),
            confidence = confidence,
            basedOn = recent.size,
            latestEpochMs = latest.finishedAtEpochMs,
            trendSecondsPerWeek = trend(recent),
            topPercent = topPercent,
            gapToGoalSeconds = goalSeconds?.let { seconds - it },
        )
    }

    /** 근거 기록의 처음과 끝을 이은 기울기. */
    private fun trend(recent: List<CompletedWorkout>): Double? {
        if (recent.size < 2) return null
        val newest = recent.first()
        val oldest = recent.last()
        val weeks = (newest.finishedAtEpochMs - oldest.finishedAtEpochMs) / (7.0 * DAY_MS)
        if (weeks < 1) return null
        return (newest.totalActiveSeconds - oldest.totalActiveSeconds) / weeks
    }
}
