package com.bbdyno.hyroxsim.core.domain.share

import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.SegmentRecord
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.groupIntoBlocks
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** 공유 이미지 레이아웃 (iOS `ShareTemplate`). 순서가 곧 화면 순서이고, 첫 번째만 무료다. */
enum class ShareTemplate(val id: String, val width: Int, val height: Int) {
    /** 기존 요약 카드 (9:16). */
    Classic("classic", 1080, 1920),

    /** 완주 시간을 화면 가득 (9:16, 스토리). */
    BigNumber("bigNumber", 1080, 1920),

    /** 구간 기록 표 (4:5, 게시물). */
    Splits("splits", 1080, 1350);

    /** 이 등급에서 쓸 수 있는 레이아웃인지. 화면은 등급을 직접 비교하지 않고 여기에 묻는다. */
    fun isUnlocked(gate: FeatureGate): Boolean = gate.canUseShareTemplate(ordinal)
}

/** 목표 대비. 띠의 칸 색과 표의 시간 색을 정한다. */
enum class ShareTone { Ahead, Behind, Neutral }

/**
 * 시간 표기. iOS `DurationFormatter` 와 같은 모양(소수점 버림, `hms` 는 항상 시간 자리,
 * `ms` 는 두 자리 분)이라 두 플랫폼의 공유 이미지에 같은 숫자가 찍힌다.
 */
internal object ShareDuration {
    private const val MAX_SECONDS = 35_999_999L

    private fun whole(seconds: Double): Long {
        if (seconds.isNaN()) return 0
        return seconds.toLong().coerceIn(0, MAX_SECONDS)
    }

    /** `1:27:57`, `0:04:22`. */
    fun hms(seconds: Double): String {
        val total = whole(seconds)
        return String.format(Locale.US, "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    }

    /** `04:22`, `50:30`. */
    fun ms(seconds: Double): String {
        val total = whole(seconds)
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }

    /** `+1:47`, `-0:28`. */
    fun signedMs(seconds: Double): String {
        val total = whole(abs(seconds))
        return String.format(Locale.US, "%s%d:%02d", if (seconds < 0) "-" else "+", total / 60, total % 60)
    }
}

/** 기록을 "런 묶음(런 + 앞뒤 록스존) → 스테이션" 순서로 나눈 한 칸. iOS 요약의 `sections` 와 같다. */
internal data class ShareBlock(
    val isStation: Boolean,
    /** 스테이션 순번 (1부터). 런 묶음이면 0. */
    val stationNumber: Int,
    val records: List<SegmentRecord>,
) {
    val activeSeconds: Double get() = records.sumOf { it.activeDurationMs } / 1000.0

    /** 목표가 있는 구간만 더한다. 하나도 없으면 0. */
    val goalSeconds: Double get() = records.sumOf { it.goalDurationSeconds ?: 0.0 }

    val tone: ShareTone get() = toneOf(activeSeconds, goalSeconds)
}

/** 목표가 없으면(0 이하) 중립. 정확히 같아도 중립. */
internal fun toneOf(actual: Double, goal: Double?): ShareTone {
    if (goal == null || goal <= 0) return ShareTone.Neutral
    val delta = actual - goal
    return when {
        delta < 0 -> ShareTone.Ahead
        delta > 0 -> ShareTone.Behind
        else -> ShareTone.Neutral
    }
}

internal val CompletedWorkout.shareBlocks: List<ShareBlock>
    get() {
        var station = 0
        return groupIntoBlocks(
            count = segments.size,
            typeAt = { segments[it].type },
            goalAt = { segments[it].goalDurationSeconds ?: 0.0 },
            distanceAt = { segments[it].plannedDistanceMeters },
            stationAt = { null },
        ).map { block ->
            if (block.isStation) station += 1
            ShareBlock(
                isStation = block.isStation,
                stationNumber = if (block.isStation) station else 0,
                records = block.segmentIndices.map { segments[it] },
            )
        }
    }

/** 화면 언어에 따라 달라지는 글자. 도메인은 문자열 리소스를 모르므로 화면이 채워 준다. */
data class ShareCardLabels(
    /** 러닝 합계 줄 제목 ("RUNNING + ROXZONE"). */
    val running: String,
    /** "Top %s" — `%s` 자리에 퍼센트가 들어간다. */
    val topFormat: String,
    /** "Goal %s". */
    val goalFormat: String,
)

/**
 * 스토리·구간 표 레이아웃이 그리는 값 (iOS `ShareCardData`). 기록에서 바로 만든다.
 */
data class ShareCardData(
    val eventTitle: String,
    val division: String?,
    val dateText: String,
    val totalTime: String,
    /** 목표 대비 (예: "−00:28"). 모든 구간에 목표가 있을 때만. */
    val delta: String?,
    val deltaIsAhead: Boolean,
    /** 띠: 런 묶음과 스테이션이 한 칸씩. */
    val cells: List<ShareTone>,
    /** 러닝 합계 + 스테이션, 코스 순서. */
    val splits: List<Split>,
    /** "TOP 18%". 수준 데이터가 없거나 공식 코스가 아니면 null. */
    val topPercentText: String?,
) {
    data class Split(val title: String, val time: String, val tone: ShareTone)

    /** 디비전 · 날짜. */
    val metaLine: String get() = listOfNotNull(division, dateText).joinToString(" · ")

    companion object {
        /**
         * @param topPercent 전체 상위 %. 순위를 낼 수 없으면 null.
         * @param dateText 완주한 날짜 (화면 언어로 적은 것).
         */
        fun from(
            workout: CompletedWorkout,
            topPercent: Double?,
            dateText: String,
            labels: ShareCardLabels,
        ): ShareCardData {
            val totalSeconds = workout.totalActiveDurationMs / 1000.0
            val goals = workout.segments.mapNotNull { it.goalDurationSeconds }
            val hasFullGoal = goals.isNotEmpty() && goals.size == workout.segments.size
            val gap = totalSeconds - goals.sum()

            val blocks = workout.shareBlocks
            val rows = mutableListOf<Split>()
            val running = workout.segments
                .filter { it.type == SegmentType.Run || it.type == SegmentType.RoxZone }
                .sumOf { it.activeDurationMs } / 1000.0
            if (running > 0) rows += Split(labels.running, ShareDuration.ms(running), ShareTone.Neutral)
            for (block in blocks) {
                if (!block.isStation) continue
                val record = block.records.first()
                val duration = ShareDuration.hms(block.activeSeconds)
                rows += Split(
                    title = stationTitle(workout, record, block.stationNumber).uppercase(),
                    // 한 시간을 넘지 않는 구간은 "0:" 을 떼어 러닝 합계와 같은 모양으로.
                    time = if (duration.startsWith("0:") && duration.length > 5) duration.drop(2) else duration,
                    tone = toneOf(block.activeSeconds, record.goalDurationSeconds),
                )
            }

            return ShareCardData(
                eventTitle = workout.templateName,
                division = workout.division?.shortName,
                dateText = dateText,
                totalTime = ShareDuration.hms(totalSeconds),
                delta = if (hasFullGoal) (if (gap <= 0) "−" else "+") + ShareDuration.ms(abs(gap)) else null,
                deltaIsAhead = !hasFullGoal || gap <= 0,
                cells = blocks.map { it.tone },
                splits = rows,
                topPercentText = topPercent?.let { labels.topFormat.format(percentText(it)).uppercase() },
            )
        }

        /** "18%", 1% 미만이면 "0.6%". */
        internal fun percentText(value: Double): String {
            if (value >= 1) return "${value.roundToLong()}%"
            val text = String.format(Locale.US, "%.1f", value)
            return (if (text.endsWith(".0")) text.dropLast(2) else text) + "%"
        }

        internal fun stationTitle(workout: CompletedWorkout, record: SegmentRecord, number: Int): String =
            workout.resolvedStationDisplayName(record) ?: "Station $number"
    }
}

/**
 * 요약 레이아웃이 그리는 값 (iOS `SummaryShareCardContent`).
 *
 * 화면 스냅샷 대신 값으로 받는 이유: 요약 화면이 바뀌어도 공유 이미지는 항상 같은 구도로 나온다.
 */
data class SummaryShareCardContent(
    val title: String,
    val division: String?,
    val dateText: String,
    val totalTimeText: String,
    /** "Goal 1:25:50". 목표가 하나도 없으면 null. */
    val goalText: String?,
    val deltaText: String?,
    val deltaTone: ShareTone,
    /** 오래 걸린 스테이션 3개. */
    val highlights: List<Highlight>,
) {
    data class Highlight(
        val title: String,
        val valueText: String,
        /** 막대 길이. 가장 큰 항목을 1.0 으로 둔 상대값. */
        val ratio: Double,
    )

    companion object {
        const val HIGHLIGHT_LIMIT = 3

        /** @param dateText 완주한 날짜와 시각 (화면 언어로 적은 것). */
        fun from(workout: CompletedWorkout, dateText: String, labels: ShareCardLabels): SummaryShareCardContent {
            // iOS 요약과 같이 일시정지를 포함한 전체 시간을 쓴다.
            val totalSeconds = workout.totalDurationMs / 1000.0
            val goals = workout.segments.mapNotNull { it.goalDurationSeconds }
            val goalSeconds = if (goals.isEmpty()) null else goals.sum()
            val hasDelta = goalSeconds != null && goalSeconds > 0

            val stations = workout.stationSegments.mapIndexed { index, record ->
                ShareCardData.stationTitle(workout, record, index + 1) to record.activeDurationMs / 1000.0
            }
            val slowest = stations.sortedByDescending { it.second }.take(HIGHLIGHT_LIMIT)
            val longest = slowest.firstOrNull()?.second ?: 0.0

            return SummaryShareCardContent(
                title = workout.templateName,
                division = workout.division?.displayName,
                dateText = dateText,
                totalTimeText = ShareDuration.hms(totalSeconds),
                goalText = goalSeconds?.let { labels.goalFormat.format(ShareDuration.hms(it)) },
                deltaText = when {
                    goalSeconds == null -> null
                    hasDelta -> ShareDuration.signedMs(totalSeconds - goalSeconds)
                    else -> "—"
                },
                deltaTone = toneOf(totalSeconds, goalSeconds),
                highlights = if (longest > 0) {
                    slowest.map { (name, seconds) ->
                        Highlight(title = name, valueText = ShareDuration.ms(seconds), ratio = seconds / longest)
                    }
                } else {
                    emptyList()
                },
            )
        }
    }
}
