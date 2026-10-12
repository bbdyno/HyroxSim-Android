package com.bbdyno.hyroxsim.feature.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SegmentStrip
import com.bbdyno.hyroxsim.core.design.StripCell
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.ResultBlock
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.resultBlocks
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import java.text.DateFormat
import java.util.Date
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 운동 요약 (iOS `WorkoutSummaryViewController`): 총 시간, "M개 중 N개 구간이 목표보다
 * 빨랐다" 띠, 차이에 색을 입힌 구간 표.
 */
@Composable
fun SummaryRoute(
    workoutId: String,
    onBack: () -> Unit,
    onOpenLevel: (workoutId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPaywall: (PremiumFeature) -> Unit = {},
    vm: SummaryViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val gate by vm.gate.collectAsState()
    LaunchedEffect(workoutId) { vm.load(workoutId) }

    val workout = ui.workout
    val shareTitle = stringResource(R.string.summary_share)
    // 공유 레이아웃을 고르는 화면. 페이월에 다녀와도 열려 있게 저장한다.
    var pickingShare by rememberSaveable { mutableStateOf(false) }
    if (pickingShare && workout != null) {
        SharePicker(
            workout = workout,
            topPercent = ui.topPercent,
            gate = gate,
            shareText = shareText(workout),
            onClose = { pickingShare = false },
            onOpenPaywall = { onOpenPaywall(PremiumFeature.ShareTemplates) },
            modifier = modifier,
        )
        return
    }
    HyroxScreen(
        title = stringResource(R.string.summary_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("summary"),
        actions = {
            if (workout != null) {
                TextAction(
                    shareTitle, { pickingShare = true },
                    color = HyroxColors.Accent, modifier = Modifier.testTag("summary_share"),
                )
            }
        },
    ) {
        when {
            ui.loading -> Caption(stringResource(R.string.summary_loading), modifier = Modifier.padding(top = 24.dp))
            workout == null -> Caption(stringResource(R.string.summary_not_found), modifier = Modifier.padding(top = 24.dp))
            else -> SummaryBody(workout, onOpenLevel)
        }
    }
}

@Composable
private fun SummaryBody(workout: CompletedWorkout, onOpenLevel: (String) -> Unit) {
    val blocks = workout.resultBlocks
    val judged = blocks.filter { it.goalSeconds != null }
    val ahead = judged.count { (it.deltaSeconds ?: 0.0) <= 0 }
    val totalDelta = if (blocks.isNotEmpty() && judged.size == blocks.size) blocks.sumOf { it.deltaSeconds ?: 0.0 } else null

    Text(
        workout.templateName.uppercase(),
        style = HyroxType.wide(16, FontWeight.ExtraBold),
        color = HyroxColors.TextPrimary,
        modifier = Modifier.padding(top = 20.dp),
    )
    Caption(
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(workout.finishedAtEpochMs)),
        tracking = 1.0,
        modifier = Modifier.padding(top = 4.dp),
    )

    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Caption(stringResource(R.string.summary_total), color = HyroxColors.Accent)
            FitText(
                HyroxFormat.hmsMs(workout.totalActiveDurationMs),
                style = HyroxType.bigNumber(64),
                modifier = Modifier.fillMaxWidth().testTag("summary_total"),
            )
        }
        if (totalDelta != null) {
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp)) {
                Caption(stringResource(R.string.summary_vs_goal), tracking = 1.0)
                Text(
                    HyroxFormat.signed(totalDelta),
                    style = HyroxType.number(20),
                    color = if (totalDelta > 0) HyroxColors.OverGoal else HyroxColors.Accent,
                )
            }
        }
    }

    if (blocks.isNotEmpty()) {
        SegmentStrip(
            blocks.map { block ->
                val delta = block.deltaSeconds
                when {
                    delta == null -> StripCell.Neutral
                    delta > 0 -> StripCell.Behind
                    else -> StripCell.Ahead
                }
            },
            modifier = Modifier.padding(top = 12.dp),
        )
        if (judged.isNotEmpty()) {
            Caption(
                stringResource(R.string.summary_ahead_format, ahead, judged.size),
                tracking = 1.0,
                modifier = Modifier.padding(top = 8.dp).testTag("summary_ahead"),
            )
        }
    }

    SectionCaption(stringResource(R.string.summary_splits))
    Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        Caption("#", tracking = 1.0, modifier = Modifier.width(34.dp))
        Caption(stringResource(R.string.summary_col_segment), tracking = 1.0, modifier = Modifier.weight(1f))
        Caption(stringResource(R.string.summary_col_time), tracking = 1.0, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
        Caption(stringResource(R.string.summary_vs_goal), tracking = 1.0, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(78.dp))
    }
    Hairline()
    blocks.forEach { SplitRow(it) }

    SectionCaption(stringResource(R.string.summary_totals))
    Hairline()
    StatRow(stringResource(R.string.summary_stat_run_total), HyroxFormat.hmsMs(workout.runSegments.sumOf { it.activeDurationMs }))
    if (workout.roxZoneSegments.isNotEmpty()) {
        StatRow(stringResource(R.string.summary_stat_rox_total), HyroxFormat.hmsMs(workout.roxZoneSegments.sumOf { it.activeDurationMs }))
    }
    StatRow(stringResource(R.string.summary_stat_station_total), HyroxFormat.hmsMs(workout.stationSegments.sumOf { it.activeDurationMs }))
    workout.averageHeartRate?.let { StatRow(stringResource(R.string.summary_stat_avg_hr), stringResource(R.string.summary_stat_hr_unit, it)) }
    workout.maxHeartRate?.let { StatRow(stringResource(R.string.summary_stat_max_hr), stringResource(R.string.summary_stat_hr_unit, it)) }

    HeartRateZones(workout)

    if (workout.isStandardHyroxCourse && workout.division != null) {
        SectionCaption(stringResource(R.string.summary_level_caption))
        Hairline()
        LinkRow(
            title = stringResource(R.string.summary_level_row),
            subtitle = stringResource(R.string.summary_level_hint),
            titleColor = HyroxColors.Accent,
            onClick = { onOpenLevel(workout.id) },
            modifier = Modifier.testTag("summary_level"),
        )
    }
    Box(Modifier.height(24.dp))
}

@Composable
private fun SplitRow(block: ResultBlock) {
    val delta = block.deltaSeconds
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            block.tag,
            style = HyroxType.number(10, FontWeight.Bold),
            color = if (block.isStation) HyroxColors.Accent else HyroxColors.TextSecondary,
            modifier = Modifier.width(34.dp),
        )
        Text(
            HyroxLabels.block(block),
            style = HyroxType.body(13, FontWeight.SemiBold),
            color = HyroxColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            HyroxFormat.ms(block.actualSeconds),
            style = HyroxType.number(13, FontWeight.SemiBold),
            color = HyroxColors.TextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
        Text(
            delta?.let(HyroxFormat::signed) ?: "—",
            style = HyroxType.number(13, FontWeight.Bold),
            color = when {
                delta == null -> HyroxColors.TextTertiary
                delta > 0 -> HyroxColors.OverGoal
                else -> HyroxColors.Accent
            },
            textAlign = TextAlign.End,
            modifier = Modifier.width(78.dp),
        )
    }
    Hairline()
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = HyroxType.body(12, FontWeight.Bold), color = HyroxColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = HyroxType.number(14, FontWeight.Bold), color = HyroxColors.TextPrimary)
    }
    Hairline()
}

/** 심박 존 분포. 기록된 샘플을 심박수 구간으로 나눈 대략의 값이다. */
@Composable
private fun HeartRateZones(workout: CompletedWorkout) {
    val samples = workout.segments.flatMap { it.measurements.heartRateSamples }
    if (samples.isEmpty()) return
    val zones = listOf(
        "Z1" to samples.count { it.bpm < 130 },
        "Z2" to samples.count { it.bpm in 130..149 },
        "Z3" to samples.count { it.bpm in 150..164 },
        "Z4" to samples.count { it.bpm in 165..179 },
        "Z5" to samples.count { it.bpm >= 180 },
    )
    val total = zones.sumOf { it.second }.coerceAtLeast(1)
    SectionCaption(stringResource(R.string.summary_hr_zones))
    Hairline()
    zones.forEachIndexed { index, (name, count) ->
        val fraction = count.toFloat() / total
        Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = HyroxType.number(11, FontWeight.Bold), color = HyroxColors.TextSecondary, modifier = Modifier.width(34.dp))
            Box(Modifier.weight(1f).height(10.dp).background(HyroxColors.Track)) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(10.dp)
                        // 강도가 높을수록 골드에서 오렌지로.
                        .background(if (index >= 3) HyroxColors.OverGoal else HyroxColors.Accent.copy(alpha = 0.4f + 0.2f * index)),
                )
            }
            Text(
                "${(fraction * 100).toInt()}%",
                style = HyroxType.number(11, FontWeight.Bold),
                color = HyroxColors.TextSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}

private fun shareText(workout: CompletedWorkout): String = buildString {
    appendLine("HyroxSim — ${workout.templateName}")
    appendLine(HyroxFormat.hmsMs(workout.totalActiveDurationMs))
    workout.resultBlocks.forEach { block ->
        val name = if (block.isStation) block.stationName ?: "Station" else "Run ${block.tag.removePrefix("R")}"
        appendLine("${block.tag}  $name  ${HyroxFormat.ms(block.actualSeconds)}")
    }
}
