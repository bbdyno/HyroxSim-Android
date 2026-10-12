package com.bbdyno.hyroxsim.feature.goalsetup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.bbdyno.hyroxsim.core.design.OutlineButton
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.domain.RangeStatus
import com.bbdyno.hyroxsim.core.domain.planBlocks
import java.text.NumberFormat
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 목표 설정 (iOS `PacePlannerViewController`): 완주 목표를 정하면 실제 대회 데이터에서 그 기록의
 * 순위와 구간별 시간을 뽑아 보여 준다. 저장하면 워치가 연결돼 있을 때 가민에도 보낸다.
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

        Caption(template.name, size = 11, tracking = 1.2, modifier = Modifier.padding(top = 20.dp))
        Caption(stringResource(R.string.goal_finish_time), color = HyroxColors.Accent, modifier = Modifier.padding(top = 14.dp))
        // 이 화면이 계획할 수 있는 구간을 먼저 알려 준다.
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
            style = HyroxType.bigNumber(72),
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
                OutlineButton(label, { vm.onNudge(delta) }, Modifier.weight(1f), height = 40.dp)
            }
        }

        // 데이터 범위를 벗어났거나 분배가 목표에 못 맞은 경우의 경고. 이때는 저장할 수 없다.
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

        ui.topPercent?.let { topPercent ->
            SectionCaption(stringResource(R.string.goal_standing))
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Hairline()
        }

        SectionCaption(stringResource(R.string.goal_plan))
        Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Caption("#", tracking = 1.0, modifier = Modifier.width(34.dp))
            Caption(stringResource(R.string.goal_col_segment), tracking = 1.0, modifier = Modifier.weight(1f))
            Caption(stringResource(R.string.goal_col_goal), tracking = 1.0)
        }
        Hairline()
        template.withTargets(ui.perSegmentSeconds).planBlocks.forEach { block ->
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Text(HyroxFormat.ms(block.goalSeconds), style = HyroxType.number(13, FontWeight.SemiBold), color = HyroxColors.TextPrimary)
            }
            Hairline()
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
