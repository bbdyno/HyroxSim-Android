package com.bbdyno.hyroxsim.feature.goalsetup

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.CapsulePill
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.OutlineButton
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.VSpace
import com.bbdyno.hyroxsim.core.domain.RangeStatus
import com.bbdyno.hyroxsim.core.domain.SmartTimeBudget
import com.bbdyno.hyroxsim.core.domain.VenueQuickMatch
import com.bbdyno.hyroxsim.core.domain.planBlocks
import java.text.NumberFormat
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * Season 8–9 Smart Goal Architect: 경기장 퀵매치, 1탭 백분위 프리셋, 3분할 스마트 시간 예산 카드.
 */
@Composable
fun GoalSetupRoute(
    templateId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    vm: GoalSetupViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()

    LaunchedEffect(templateId) {
        vm.load(templateId)
        vm.refreshPairing()
    }

    val template = ui.template
    HyroxScreen(
        title = stringResource(R.string.goal_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("goal_setup"),
        bottomBar = {
            val status = ui.status
            if (status != null) {
                Text(
                    stringResource(
                        when (status) {
                            GoalSaveStatus.SavedAndSynced -> R.string.goal_saved_synced
                            GoalSaveStatus.SavedNotPaired -> R.string.goal_saved_not_paired
                            GoalSaveStatus.SavedSyncFailed -> R.string.goal_saved_sync_failed
                            GoalSaveStatus.Failed -> R.string.goal_save_failed
                        },
                    ),
                    style = HyroxType.body(12, FontWeight.SemiBold),
                    color = if (status == GoalSaveStatus.Failed) HyroxColors.OverGoal else HyroxColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            PrimaryButton(
                stringResource(
                    when {
                        ui.saving -> R.string.goal_saving
                        ui.isPaired -> R.string.goal_save_and_sync
                        else -> R.string.goal_save_only
                    },
                ),
                onClick = { vm.onSave(onBack) },
                enabled = !ui.saving && ui.canSave,
                modifier = Modifier.testTag("goal_save"),
            )
        },
    ) {
        if (template == null) {
            Caption(stringResource(R.string.goal_loading), modifier = Modifier.padding(top = 24.dp))
            return@HyroxScreen
        }

        Caption(template.name, size = 11, tracking = 1.2, modifier = Modifier.padding(top = 16.dp))

        // Venue Quick-Match Chips
        SectionCaption(stringResource(R.string.goal_venue_match))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ui.venueMatches.forEach { venue ->
                val selected = venue.id == ui.selectedVenue.id
                CapsulePill(
                    text = "${venue.flagEmoji} ${venue.label}",
                    tint = if (selected) HyroxColors.Official else HyroxColors.TextSecondary,
                    filled = selected,
                    onClick = { vm.onVenueSelected(venue) },
                    modifier = Modifier.testTag("goal_venue_${venue.id}"),
                )
            }
        }

        // 1-Tap Season 8–9 Percentile Goal Tier Chips
        if (ui.tierPresets.isNotEmpty()) {
            SectionCaption(stringResource(R.string.goal_tier_presets))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ui.tierPresets.forEach { preset ->
                    val isMatched = kotlin.math.abs(ui.totalSeconds - preset.targetSeconds) <= 10
                    val tint = if (preset.isSeoulS9) HyroxColors.Run else HyroxColors.Accent
                    CapsulePill(
                        text = "${preset.label} · ${HyroxFormat.hms(preset.targetSeconds.toDouble())}",
                        tint = if (isMatched) tint else HyroxColors.TextSecondary,
                        filled = isMatched,
                        onClick = { vm.onTierPresetSelected(preset) },
                        modifier = Modifier.testTag("goal_preset_${preset.id}"),
                    )
                }
            }
        }

        VSpace(14.dp)
        ApexCard {
            Caption(stringResource(R.string.goal_finish_time), color = HyroxColors.Accent)
            ui.plan?.goalRange?.let { range ->
                Text(
                    stringResource(
                        R.string.goal_data_range_hint,
                        HyroxFormat.hms(range.minTotalS.toDouble()),
                        HyroxFormat.hms(range.maxTotalS.toDouble()),
                    ),
                    style = HyroxType.body(11),
                    color = HyroxColors.TextTertiary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FitText(
                HyroxFormat.hms(ui.totalSeconds.toDouble()),
                style = HyroxType.bigNumber(66),
                modifier = Modifier.fillMaxWidth().testTag("goal_total"),
            )
            Slider(
                value = ui.totalSeconds.toFloat(),
                onValueChange = { vm.onTotalChanged((it / 15).toInt() * 15) },
                valueRange = ui.minSeconds.toFloat()..ui.maxSeconds.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = HyroxColors.Accent,
                    activeTrackColor = HyroxColors.Accent,
                    inactiveTrackColor = HyroxColors.Track,
                ),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-300 to "−5:00", -60 to "−1:00", 60 to "+1:00", 300 to "+5:00").forEach { (delta, label) ->
                    OutlineButton(label, { vm.onNudge(delta) }, Modifier.weight(1f), height = 38.dp)
                }
            }
        }

        val warning = when (ui.rangeStatus) {
            RangeStatus.FasterThanData -> ui.plan?.goalRange?.let {
                stringResource(R.string.goal_warning_too_fast, HyroxFormat.hms(it.minTotalS.toDouble()))
            }
            RangeStatus.SlowerThanData -> ui.plan?.goalRange?.let {
                stringResource(R.string.goal_warning_too_slow, HyroxFormat.hms(it.maxTotalS.toDouble()))
            }
            RangeStatus.InRange, null ->
                if (ui.isUnbalanced) stringResource(R.string.goal_warning_unbalanced) else null
        }
        if (warning != null) {
            Text(
                warning,
                style = HyroxType.body(12, FontWeight.SemiBold),
                color = HyroxColors.Destructive,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("goal_range_warning"),
            )
        }

        // Live 3-Part Smart Time Budget Card
        ui.budget?.let { budget ->
            VSpace(12.dp)
            SmartBudgetCard(budget = budget, venue = ui.selectedVenue)
        }

        ui.topPercent?.let { topPercent ->
            SectionCaption(stringResource(R.string.goal_standing))
            ApexCard(padding = PaddingValues(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(ui.tier ?: "—", style = HyroxType.wide(18, FontWeight.Black), color = HyroxColors.Accent)
                        ui.athletes?.let { athletes ->
                            Text(
                                stringResource(R.string.goal_of_athletes, NumberFormat.getIntegerInstance().format(athletes)),
                                style = HyroxType.body(11),
                                color = HyroxColors.TextSecondary,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.goal_top_format, HyroxFormat.percent(topPercent)),
                        style = HyroxType.bigNumber(30),
                        color = HyroxColors.TextPrimary,
                    )
                }
            }
        }

        SectionCaption(stringResource(R.string.goal_plan))
        ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Caption("#", tracking = 1.0, modifier = Modifier.width(34.dp))
                Caption(stringResource(R.string.goal_col_segment), tracking = 1.0, modifier = Modifier.weight(1f))
                Caption(stringResource(R.string.goal_col_goal), tracking = 1.0)
            }
            Hairline()
            val blocks = template.withTargets(ui.perSegmentSeconds).planBlocks
            blocks.forEachIndexed { idx, block ->
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    Text(HyroxFormat.ms(block.goalSeconds), style = HyroxType.number(13, FontWeight.SemiBold), color = HyroxColors.TextPrimary)
                }
                if (idx < blocks.lastIndex) Hairline()
            }
        }
        if (template.usesRoxZone) {
            Text(
                stringResource(R.string.goal_run_includes_rox),
                style = HyroxType.body(11),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Box(Modifier.height(24.dp))
    }
}

@Composable
private fun SmartBudgetCard(budget: SmartTimeBudget, venue: VenueQuickMatch) {
    ApexCard(modifier = Modifier.testTag("goal_budget_card")) {
        Caption(stringResource(R.string.goal_budget_title), color = HyroxColors.TextSecondary)
        VSpace(10.dp)
        val total = budget.totalSeconds.toFloat()
        val runWeight = (budget.runSeconds / total).coerceAtLeast(0.05f)
        val roxWeight = (budget.roxZoneSeconds / total).coerceAtLeast(0.03f)
        val stnWeight = (budget.stationSeconds / total).coerceAtLeast(0.05f)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50)),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(Modifier.weight(runWeight).height(10.dp).background(HyroxColors.Run))
            Box(Modifier.weight(roxWeight).height(10.dp).background(HyroxColors.RoxZone))
            Box(Modifier.weight(stnWeight).height(10.dp).background(HyroxColors.VoltGold))
        }

        VSpace(14.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BudgetColumn(
                title = stringResource(R.string.goal_budget_run),
                time = HyroxFormat.hms(budget.runSeconds.toDouble()),
                sub = stringResource(R.string.goal_budget_pace_format, HyroxFormat.ms(budget.runPaceSecondsPerKm.toDouble())),
                color = HyroxColors.Run,
                modifier = Modifier.weight(1f),
            )
            BudgetColumn(
                title = stringResource(R.string.goal_budget_rox),
                time = HyroxFormat.hms(budget.roxZoneSeconds.toDouble()),
                sub = stringResource(R.string.goal_budget_rox_venue, venue.label, budget.roxTransitMeters),
                color = HyroxColors.RoxZone,
                modifier = Modifier.weight(1f),
            )
            BudgetColumn(
                title = stringResource(R.string.goal_budget_station),
                time = HyroxFormat.hms(budget.stationSeconds.toDouble()),
                sub = "${(budget.stationSeconds * 100 / budget.totalSeconds)}%",
                color = HyroxColors.VoltGold,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BudgetColumn(
    title: String,
    time: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            style = HyroxType.caption(9, 0.5, FontWeight.ExtraBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = time,
            style = HyroxType.number(16, FontWeight.Black),
            color = HyroxColors.TextPrimary,
            maxLines = 1,
        )
        Text(
            text = sub,
            style = HyroxType.body(10, FontWeight.SemiBold),
            color = HyroxColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
