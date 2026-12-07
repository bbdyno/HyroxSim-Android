package com.bbdyno.hyroxsim.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.design.UnderlineField
import com.bbdyno.hyroxsim.core.domain.TrainingSessions
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPhase
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPlanBuilder
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPlanItem
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingPlanWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 대회까지 훈련 계획 (iOS `TrainingPlanViewController`). 대회 날짜를 넣으면 거꾸로 세어 주간
 * 계획을 보여 준다. 세션을 누르면 바로 열 수 있다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainingPlanRoute(
    onBack: () -> Unit,
    onOpenTemplate: (templateKey: String) -> Unit,
    modifier: Modifier = Modifier,
    vm: TrainingPlanViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var pickDate by remember { mutableStateOf(false) }

    HyroxScreen(
        title = stringResource(R.string.training_plan_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("training_plan"),
        actions = {
            if (ui.raceDate != null) TextAction(stringResource(R.string.training_plan_clear), vm::clearRace)
        },
    ) {
        val raceDate = ui.raceDate
        if (raceDate == null) {
            Text(
                stringResource(R.string.training_plan_empty_title).uppercase(),
                style = HyroxType.wide(20, FontWeight.ExtraBold),
                color = HyroxColors.TextPrimary,
                modifier = Modifier.padding(top = 28.dp),
            )
            Text(
                stringResource(R.string.training_plan_empty_message),
                style = HyroxType.body(13),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(top = 10.dp, bottom = 20.dp),
            )
            PrimaryButton(
                stringResource(R.string.training_plan_pick_date),
                onClick = { pickDate = true },
                modifier = Modifier.testTag("plan_pick_date"),
            )
            return@HyroxScreen
        }

        // 대회까지 남은 날.
        val days = ui.daysToRace ?: 0
        Caption(
            stringResource(R.string.training_plan_race_day_caption),
            color = HyroxColors.Accent, modifier = Modifier.padding(top = 20.dp),
        )
        FitText(
            when {
                days < 0 -> "—"
                days == 0L -> stringResource(R.string.training_plan_race_today)
                else -> "D-$days"
            },
            style = HyroxType.bigNumber(72),
            modifier = Modifier.fillMaxWidth().testTag("plan_countdown"),
        )
        Hairline(Modifier.padding(top = 8.dp))
        LinkRow(
            title = stringResource(R.string.training_plan_race_date),
            value = raceDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            valueColor = HyroxColors.TextPrimary,
            onClick = { pickDate = true },
        )
        GoalRow(ui.goalSeconds, vm::setGoalSeconds)

        val plan = ui.plan
        if (plan == null) {
            Text(
                stringResource(R.string.training_plan_past),
                style = HyroxType.body(13),
                color = HyroxColors.OverGoal,
                modifier = Modifier.padding(top = 20.dp),
            )
            return@HyroxScreen
        }

        Text(
            if (plan.isTruncated) stringResource(R.string.training_plan_intro_truncated, TrainingPlanBuilder.MAX_WEEKS)
            else stringResource(R.string.training_plan_intro),
            style = HyroxType.body(12),
            color = HyroxColors.TextSecondary,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (ui.usesWeakness) {
            Text(
                stringResource(R.string.training_plan_weakness_note),
                style = HyroxType.body(12, FontWeight.SemiBold),
                color = HyroxColors.Accent,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        plan.weeks.forEach { week ->
            WeekBlock(week, ui, onOpenTemplate)
        }
        Text(
            stringResource(R.string.training_plan_footnote),
            style = HyroxType.body(11),
            color = HyroxColors.TextTertiary,
            modifier = Modifier.padding(top = 20.dp, bottom = 24.dp),
        )
    }

    if (pickDate) {
        val initial = (ui.raceDate ?: LocalDate.now().plusWeeks(8)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextAction(stringResource(DesignR.string.common_ok), {
                    state.selectedDateMillis?.let {
                        vm.setRaceDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    pickDate = false
                }, color = HyroxColors.Accent, modifier = Modifier.testTag("plan_date_ok"))
            },
            dismissButton = { TextAction(stringResource(DesignR.string.common_cancel), { pickDate = false }) },
            colors = DatePickerDefaults.colors(containerColor = HyroxColors.Surface),
        ) {
            DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = HyroxColors.Surface))
        }
    }
}

@Composable
private fun GoalRow(goalSeconds: Int?, onChange: (Int?) -> Unit) {
    var text by remember(goalSeconds) { mutableStateOf(goalSeconds?.let { HyroxFormat.hms(it.toDouble()) }.orEmpty()) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.training_plan_goal).uppercase(),
            style = HyroxType.body(13, FontWeight.Bold),
            color = HyroxColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        UnderlineField(
            value = text,
            onValueChange = { input ->
                text = input.filter { it.isDigit() || it == ':' }.take(8)
                // 형식이 맞을 때만 저장한다. 비우면 목표를 지운다.
                if (text.isBlank()) onChange(null) else HyroxFormat.parseDuration(text)?.let(onChange)
            },
            placeholder = "h:mm:ss",
            keyboardType = KeyboardType.Number,
            textAlign = TextAlign.End,
            style = HyroxType.number(16, FontWeight.Bold),
            isError = text.isNotBlank() && HyroxFormat.parseDuration(text) == null,
            modifier = Modifier.width(110.dp).testTag("plan_goal"),
        )
    }
}

@Composable
private fun WeekBlock(week: TrainingPlanWeek, ui: TrainingPlanUiState, onOpenTemplate: (String) -> Unit) {
    val title = if (week.index == 0) stringResource(R.string.training_plan_this_week)
    else stringResource(
        R.string.training_plan_week_of_format,
        week.startDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
    )
    val phase = stringResource(
        when (week.phase) {
            TrainingPhase.Base -> R.string.training_plan_phase_base
            TrainingPhase.Build -> R.string.training_plan_phase_build
            TrainingPhase.Peak -> R.string.training_plan_phase_peak
            TrainingPhase.Taper -> R.string.training_plan_phase_taper
            TrainingPhase.RaceWeek -> R.string.training_plan_phase_race_week
        },
    )
    Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Caption(title, color = if (week.index == 0) HyroxColors.Accent else HyroxColors.TextPrimary, tracking = 0.5, modifier = Modifier.weight(1f))
        Caption(
            phase + "  ·  " + if (week.weeksToRace == 0) stringResource(R.string.training_plan_race_week_tag)
            else stringResource(R.string.training_plan_weeks_out_format, week.weeksToRace),
            tracking = 0.5, maxLines = 1,
        )
    }
    Hairline()
    week.items.forEach { item ->
        when (item) {
            TrainingPlanItem.FullSimulation -> LinkRow(
                title = stringResource(R.string.training_plan_full_simulation),
                subtitle = stringResource(R.string.training_plan_full_simulation_detail),
                titleColor = HyroxColors.Accent,
                onClick = { onOpenTemplate(WorkoutTemplate.builtInId(ui.division)) },
            )
            is TrainingPlanItem.Session -> {
                val startable = item.kind in TrainingSessions.startable
                LinkRow(
                    title = stringResource(HyroxLabels.sessionNameRes(item.kind)),
                    subtitle = stringResource(HyroxLabels.sessionSummaryRes(item.kind)),
                    // 체력 테스트는 전용 평가 화면이 아직 안드로이드에 없다 — 안내만 한다.
                    onClick = if (startable) ({ onOpenTemplate(TrainingSessions.templateId(item.kind, ui.division)) }) else null,
                )
            }
            TrainingPlanItem.Race -> LinkRow(
                title = stringResource(R.string.training_plan_race_day),
                value = ui.raceDate?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                valueColor = HyroxColors.Accent,
                titleColor = HyroxColors.Accent,
                onClick = null,
            )
        }
    }
    Box(Modifier.height(0.dp))
}
