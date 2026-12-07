package com.bbdyno.hyroxsim.feature.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.PlayCircle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.AccentIconSquircle
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SegmentStrip
import com.bbdyno.hyroxsim.core.design.StripCell
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.design.VSpace
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.ResultBlock
import com.bbdyno.hyroxsim.core.domain.analysis.isStandardHyroxCourse
import com.bbdyno.hyroxsim.core.domain.resultBlocks
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import java.text.DateFormat
import java.util.Date
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 운동 요약: APEX CARBON 스쿼클 카드 기반 총 시간, 띠, 구간 표, 그리고 2D/3D 경기장 리플레이 진입.
 */
@Composable
fun SummaryRoute(
    workoutId: String,
    onBack: () -> Unit,
    onOpenLevel: (workoutId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenArenaReplay: (workoutId: String) -> Unit = {},
    onOpenPaywall: (PremiumFeature) -> Unit = {},
    vm: SummaryViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val gate by vm.gate.collectAsState()
    LaunchedEffect(workoutId) { vm.load(workoutId) }

    val workout = ui.workout
    val shareTitle = stringResource(R.string.summary_share)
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
            else -> SummaryBody(workout, onOpenLevel, onOpenArenaReplay)
        }
    }
}

@Composable
private fun SummaryBody(
    workout: CompletedWorkout,
    onOpenLevel: (String) -> Unit,
    onOpenArenaReplay: (String) -> Unit,
) {
    val blocks = workout.resultBlocks
    val judged = blocks.filter { it.goalSeconds != null }
    val ahead = judged.count { (it.deltaSeconds ?: 0.0) <= 0 }
    val totalDelta = if (blocks.isNotEmpty() && judged.size == blocks.size) blocks.sumOf { it.deltaSeconds ?: 0.0 } else null

    VSpace(16.dp)
    ApexCard {
        Text(
            workout.templateName.uppercase(),
            style = HyroxType.wide(15, FontWeight.ExtraBold),
            color = HyroxColors.TextPrimary,
        )
        Caption(
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(workout.finishedAtEpochMs)),
            tracking = 1.0,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Caption(stringResource(R.string.summary_total), color = HyroxColors.Accent)
                FitText(
                    HyroxFormat.hmsMs(workout.totalActiveDurationMs),
                    style = HyroxType.bigNumber(58),
                    modifier = Modifier.fillMaxWidth().testTag("summary_total"),
                )
            }
            if (totalDelta != null) {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)) {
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
    }

    VSpace(12.dp)
    ApexCard(
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = { onOpenArenaReplay(workout.id) },
        modifier = Modifier.testTag("summary_arena_replay"),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccentIconSquircle(icon = Icons.Rounded.PlayCircle, tint = HyroxColors.Run)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Caption(stringResource(R.string.summary_arena_replay_caption), color = HyroxColors.Run)
                Text(
                    stringResource(R.string.summary_arena_replay_row),
                    style = HyroxType.body(14, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                )
                Text(
                    stringResource(R.string.summary_arena_replay_hint),
                    style = HyroxType.body(11),
                    color = HyroxColors.TextSecondary,
                )
            }
            Text("→", style = HyroxType.body(16, FontWeight.Bold), color = HyroxColors.Run)
        }
    }

    if (workout.isStandardHyroxCourse && workout.division != null) {
        VSpace(10.dp)
        ApexCard(
            padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            onClick = { onOpenLevel(workout.id) },
            modifier = Modifier.testTag("summary_level"),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconSquircle(icon = Icons.Rounded.Leaderboard, tint = HyroxColors.Official)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Caption(stringResource(R.string.summary_level_caption), color = HyroxColors.Official)
                    Text(
                        stringResource(R.string.summary_level_row),
                        style = HyroxType.body(14, FontWeight.Bold),
                        color = HyroxColors.TextPrimary,
                    )
                    Text(
                        stringResource(R.string.summary_level_hint),
                        style = HyroxType.body(11),
                        color = HyroxColors.TextSecondary,
                    )
                }
                Text("→", style = HyroxType.body(16, FontWeight.Bold), color = HyroxColors.Official)
            }
        }
    }

    SectionCaption(stringResource(R.string.summary_splits))
    ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Caption("#", tracking = 1.0, modifier = Modifier.width(34.dp))
            Caption(stringResource(R.string.summary_col_segment), tracking = 1.0, modifier = Modifier.weight(1f))
            Caption(stringResource(R.string.summary_col_time), tracking = 1.0, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
            Caption(stringResource(R.string.summary_vs_goal), tracking = 1.0, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(78.dp))
        }
        Hairline()
        blocks.forEachIndexed { index, block ->
            SplitRow(block, showDivider = index < blocks.lastIndex)
        }
    }

    SectionCaption(stringResource(R.string.summary_totals))
    ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        StatRow(stringResource(R.string.summary_stat_run_total), HyroxFormat.hmsMs(workout.runSegments.sumOf { it.activeDurationMs }))
        if (workout.roxZoneSegments.isNotEmpty()) {
            StatRow(stringResource(R.string.summary_stat_rox_total), HyroxFormat.hmsMs(workout.roxZoneSegments.sumOf { it.activeDurationMs }))
        }
        StatRow(
            stringResource(R.string.summary_stat_station_total),
            HyroxFormat.hmsMs(workout.stationSegments.sumOf { it.activeDurationMs }),
            showDivider = workout.averageHeartRate != null || workout.maxHeartRate != null,
        )
        workout.averageHeartRate?.let {
            StatRow(
                stringResource(R.string.summary_stat_avg_hr),
                stringResource(R.string.summary_stat_hr_unit, it),
                showDivider = workout.maxHeartRate != null,
            )
        }
        workout.maxHeartRate?.let {
            StatRow(stringResource(R.string.summary_stat_max_hr), stringResource(R.string.summary_stat_hr_unit, it), showDivider = false)
        }
    }

    HeartRateZones(workout)
    Box(Modifier.height(28.dp))
}

@Composable
private fun SplitRow(block: ResultBlock, showDivider: Boolean = true) {
    val delta = block.deltaSeconds
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            block.tag,
            style = HyroxType.number(10, FontWeight.Bold),
            color = if (block.isStation) HyroxColors.Station else HyroxColors.Run,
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
    if (showDivider) Hairline()
}

@Composable
private fun StatRow(label: String, value: String, showDivider: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = HyroxType.body(12, FontWeight.Bold), color = HyroxColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = HyroxType.number(14, FontWeight.Bold), color = HyroxColors.TextPrimary)
    }
    if (showDivider) Hairline()
}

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
    ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        zones.forEachIndexed { index, (name, count) ->
            val fraction = count.toFloat() / total
            Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = HyroxType.number(11, FontWeight.Bold), color = HyroxColors.TextSecondary, modifier = Modifier.width(34.dp))
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(HyroxColors.Track)) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (index >= 3) HyroxColors.OverGoal else HyroxColors.Accent.copy(alpha = 0.45f + 0.18f * index)),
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
}

private fun shareText(workout: CompletedWorkout): String = buildString {
    appendLine("HyroxSim — ${workout.templateName}")
    appendLine(HyroxFormat.hmsMs(workout.totalActiveDurationMs))
    workout.resultBlocks.forEach { block ->
        val name = if (block.isStation) block.stationName ?: "Station" else "Run ${block.tag.removePrefix("R")}"
        appendLine("${block.tag}  $name  ${HyroxFormat.ms(block.actualSeconds)}")
    }
}
