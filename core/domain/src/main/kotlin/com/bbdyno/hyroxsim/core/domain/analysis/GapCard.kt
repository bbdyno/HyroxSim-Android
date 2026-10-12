package com.bbdyno.hyroxsim.core.domain.analysis

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.pace.dataKey
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** "목표까지 되찾을 수 있는 시간" 카드의 한 줄. */
data class GapRow(
    /** 목록 키. `gap-run`, `gap-rox`, `gap-station-wallBalls`. */
    val id: String,
    /** 어떤 구간인지. 화면이 이름과 라벨 색(런 블루 / 록스존 오렌지 / 스테이션 골드)을 고른다. */
    val kind: GapItemKind,
    /** 되찾을 수 있는 시간(초). */
    val deltaSeconds: Double,
    /** 되찾을 수 있는 시간 (예: `−1:36`). */
    val deltaText: String,
    /** 전체 격차에서의 비중(%), 반올림한 정수. */
    val sharePercent: Int,
    /** 막대 길이. 가장 큰 손실 구간을 1.0 으로 둔 상대값. */
    val barRatio: Double,
)

/** 카드에 올리지 않고 한 줄로 접은 나머지 구간. */
data class GapRemainder(
    val count: Int,
    val seconds: Double,
    /** 예: `−1:00`. */
    val text: String,
)

/**
 * 요약 화면의 격차 분석 카드. 문구는 화면이 붙이고, 여기는 무엇을 보여 줄지만 정한다.
 *
 * - [Status.NoGoal]: 목표를 정하라는 안내만.
 * - [Status.NoReference]: 목표가 참조 기록 밖이라는 안내만.
 * - [Status.GoalMet]: 목표 시간 줄 + "목표보다 [headlineText] 빨랐다".
 * - [Status.Gaps]: 목표 시간 줄 + "되찾을 시간 [headlineText]" + [rows] + [remainder].
 */
data class GapCard(
    val status: Status,
    /** 목표 완주 시간(초). 분석이 있을 때만. */
    val targetTotalSeconds: Double? = null,
    /** 목표가 위치한 퍼센타일. 데이터가 알려 줄 때만. */
    val targetPercentile: Double? = null,
    /** [Status.Gaps] 면 되찾을 수 있는 시간 합, [Status.GoalMet] 면 목표보다 앞선 시간(초). */
    val headlineSeconds: Double? = null,
    /** [headlineSeconds] 를 부호 없이 적은 것 (예: `9:10`). */
    val headlineText: String? = null,
    /** 상위 3개 구간. */
    val rows: List<GapRow> = emptyList(),
    /** 생략한 나머지 구간 요약. */
    val remainder: GapRemainder? = null,
) {
    enum class Status {
        /** 공식 코스가 아닌 기록 — 참조 데이터가 맞지 않아 분석하지 않는다. */
        UnsupportedCourse,

        /** 목표가 없어 비교 대상이 없다. */
        NoGoal,

        /** 목표가 참조 데이터 범위 밖이다 (또는 참조 데이터를 못 읽었다). */
        NoReference,

        /** 이미 목표보다 빠르다. */
        GoalMet,

        /** 되찾을 구간이 있다. */
        Gaps,
    }

    /** 커스텀 코스에서는 카드 자체를 띄우지 않는다. */
    val isVisible: Boolean get() = status != Status.UnsupportedCourse

    /** 공유 카드에 얹을 구간 하이라이트(상위 3개). 분석이 없으면 빈 목록. */
    val highlights: List<GapRow> get() = if (status == Status.Gaps) rows else emptyList()
}

object GapCardBuilder {

    /** 카드에 노출할 구간 수. 나머지는 한 줄로 접는다. */
    const val ROW_LIMIT = 3

    /**
     * 격차 분석이 비교 대상으로 삼을 목표.
     *
     * 목표를 따로 주지 않으면 운동 시작 시점에 찍힌 구간 목표의 합을 목표로 본다.
     * 구간 목표가 하나도 없으면 null.
     */
    fun resolveTarget(workout: CompletedWorkout, explicitTarget: GapTarget? = null): GapTarget? {
        if (explicitTarget != null) return explicitTarget
        val goals = workout.segments.mapNotNull { it.goalDurationSeconds }
        return if (goals.isEmpty()) null else GapTarget.FinishTime(goals.sum())
    }

    /**
     * 등록해 둔 다가오는 대회의 목표 시간을 격차 분석 기준으로 쓴다.
     * 디비전이 다르거나 목표가 없으면 null — 이때는 운동에 찍힌 구간 목표 합을 쓴다.
     */
    fun raceTarget(
        raceGoalSeconds: Int?,
        raceDivision: HyroxDivision?,
        workout: CompletedWorkout,
    ): GapTarget? {
        if (raceGoalSeconds == null || raceGoalSeconds <= 0) return null
        if (raceDivision != workout.division) return null
        return GapTarget.FinishTime(raceGoalSeconds.toDouble())
    }

    /**
     * 화면에 그릴 격차 분석 카드 상태.
     *
     * 판정 순서가 곧 우선순위다. 커스텀 코스에는 목표를 설정하라는 안내조차 의미가 없으므로
     * 코스 판정을 먼저 한다.
     *
     * @param explicitTarget 다가오는 대회 목표처럼 밖에서 정한 목표 ([raceTarget]).
     * @param referenceProvider 참조 데이터를 못 읽었으면 null — 격차 분석만 빠진다.
     */
    fun build(
        workout: CompletedWorkout,
        explicitTarget: GapTarget? = null,
        referenceProvider: GapReferenceProvider?,
    ): GapCard {
        if (!workout.isStandardHyroxCourse) return GapCard(GapCard.Status.UnsupportedCourse)

        val target = resolveTarget(workout, explicitTarget) ?: return GapCard(GapCard.Status.NoGoal)

        val analysis = referenceProvider?.let { GapAnalyzer(it).analyze(workout, target) }
        if (analysis == null || analysis.isReferenceExtrapolated) return GapCard(GapCard.Status.NoReference)

        val behind = analysis.behindItems

        if (behind.isEmpty() || analysis.isGoalAlreadyMet) {
            val ahead = abs(analysis.totalGapSeconds)
            return GapCard(
                status = GapCard.Status.GoalMet,
                targetTotalSeconds = analysis.targetTotalSeconds,
                targetPercentile = analysis.targetPercentile,
                headlineSeconds = ahead,
                headlineText = reclaimTimeText(ahead, signed = false),
            )
        }

        val maxDelta = behind.first().deltaSeconds
        val rows = behind.take(ROW_LIMIT).map { item ->
            GapRow(
                id = rowIdentifier(item.kind),
                kind = item.kind,
                deltaSeconds = item.deltaSeconds,
                deltaText = reclaimTimeText(item.deltaSeconds),
                sharePercent = (item.share * 100).roundToInt(),
                barRatio = if (maxDelta > 0) min(1.0, max(0.0, item.deltaSeconds / maxDelta)) else 0.0,
            )
        }

        val remaining = behind.drop(ROW_LIMIT)
        val remainder = if (remaining.isEmpty()) {
            null
        } else {
            val seconds = remaining.sumOf { it.deltaSeconds }
            GapRemainder(count = remaining.size, seconds = seconds, text = reclaimTimeText(seconds))
        }

        return GapCard(
            status = GapCard.Status.Gaps,
            targetTotalSeconds = analysis.targetTotalSeconds,
            targetPercentile = analysis.targetPercentile,
            headlineSeconds = analysis.recoverableSeconds,
            headlineText = reclaimTimeText(analysis.recoverableSeconds, signed = false),
            rows = rows,
            remainder = remainder,
        )
    }

    /** 되찾을 수 있는 시간 표기 (`m:ss`). 부호는 유니코드 마이너스를 써서 숫자 폭을 맞춘다. */
    fun reclaimTimeText(seconds: Double, signed: Boolean = true): String {
        // NaN·무한대가 들어와도 이상한 숫자가 나가지 않도록 막는다.
        val magnitude = abs(seconds)
        val total = if (magnitude.isFinite()) min(magnitude.roundToLong(), 359_999L) else 0L
        val body = String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
        return if (signed) "−$body" else body
    }

    private fun rowIdentifier(kind: GapItemKind): String = when (kind) {
        GapItemKind.Run -> "gap-run"
        GapItemKind.RoxZone -> "gap-rox"
        is GapItemKind.Station -> "gap-station-${kind.kind.dataKey ?: kind.kind.displayName}"
    }
}
