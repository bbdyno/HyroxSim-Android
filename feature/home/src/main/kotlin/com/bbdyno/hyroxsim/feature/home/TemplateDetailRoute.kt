package com.bbdyno.hyroxsim.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SquareToggle
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.design.R as DesignR

/** 템플릿 상세: 구성 요약, 목표, 록스존, 전체 코스 표, START. */
@Composable
fun TemplateDetailRoute(
    routeKey: String,
    onBack: () -> Unit,
    onStart: (templateKey: String) -> Unit,
    onOpenGoal: (templateKey: String) -> Unit,
    modifier: Modifier = Modifier,
    vm: TemplateDetailViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    // 목표 설정에서 돌아오면 다시 읽어 새 목표를 반영한다.
    LaunchedEffect(routeKey) { vm.load(routeKey) }

    val template = ui.template
    HyroxScreen(
        title = stringResource(R.string.detail_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("template_detail"),
        actions = {
            if (ui.isCustom) TextAction(stringResource(DesignR.string.common_delete), { confirmDelete = true }, color = HyroxColors.OverGoal)
        },
        bottomBar = {
            PrimaryButton(
                stringResource(R.string.detail_start_workout),
                onClick = { template?.let { onStart(it.id) } },
                enabled = template != null && template.segments.isNotEmpty(),
                modifier = Modifier.testTag("detail_start"),
            )
        },
    ) {
        if (template == null) {
            Caption(stringResource(R.string.detail_loading), modifier = Modifier.padding(top = 24.dp))
            return@HyroxScreen
        }
        Text(
            template.name.uppercase(),
            style = HyroxType.wide(22, FontWeight.ExtraBold),
            color = HyroxColors.TextPrimary,
            modifier = Modifier.padding(top = 20.dp),
        )
        Caption(
            stringResource(
                R.string.home_template_summary,
                template.stationCount,
                template.totalRunDistanceMeters / 1000,
                (template.estimatedDurationSeconds / 60).toInt(),
            ),
            size = 11, tracking = 1.2,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        )
        Hairline()
        LinkRow(
            title = stringResource(R.string.home_goal),
            subtitle = stringResource(
                if (ui.goalTotalSeconds == null) R.string.detail_goal_hint_set else R.string.detail_goal_hint_edit,
            ),
            value = HyroxFormat.hms((ui.goalTotalSeconds ?: template.estimatedDurationSeconds.toInt()).toDouble()),
            valueColor = if (ui.goalTotalSeconds == null) HyroxColors.TextSecondary else HyroxColors.Accent,
            onClick = { onOpenGoal(template.id) },
            modifier = Modifier.testTag("detail_goal"),
        )
        if (ui.isCustom) {
            LinkRow(
                title = stringResource(R.string.detail_rox_zone_title),
                subtitle = stringResource(
                    if (template.usesRoxZone) R.string.detail_rox_zone_on else R.string.detail_rox_zone_off,
                ),
                onClick = null,
                trailing = { SquareToggle(template.usesRoxZone, vm::onRoxZoneToggled) },
            )
        }

        SectionCaption(stringResource(R.string.detail_course_title))
        Hairline()
        CourseTable(template)
        Caption("", modifier = Modifier.padding(bottom = 16.dp))
    }

    if (confirmDelete && template != null) {
        DarkAlert(
            title = stringResource(R.string.detail_delete_title),
            message = stringResource(R.string.detail_delete_message, template.name),
            confirmLabel = stringResource(DesignR.string.common_delete),
            confirmColor = HyroxColors.OverGoal,
            dismissLabel = stringResource(DesignR.string.common_cancel),
            onConfirm = {
                confirmDelete = false
                vm.delete(onBack)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun CourseTable(template: WorkoutTemplate) {
    var runIndex = 0
    var stationIndex = 0
    Column(Modifier.fillMaxWidth()) {
        template.segments.forEach { segment ->
            val tag = when (segment.type) {
                SegmentType.Run -> "R${++runIndex}"
                SegmentType.Station -> "%02d".format(++stationIndex)
                SegmentType.RoxZone -> "·"
            }
            SegmentRow(tag, segment)
        }
    }
}

@Composable
private fun SegmentRow(tag: String, segment: WorkoutSegment) {
    val isRox = segment.type == SegmentType.RoxZone
    val color = when (segment.type) {
        SegmentType.Run -> HyroxColors.Run
        SegmentType.RoxZone -> HyroxColors.RoxZone
        SegmentType.Station -> HyroxColors.Station
    }
    val title = when (segment.type) {
        SegmentType.Run -> stringResource(DesignR.string.common_run_distance, HyroxLabels.distance(segment.distanceMeters ?: 0.0))
        SegmentType.RoxZone -> stringResource(DesignR.string.common_rox_zone)
        SegmentType.Station -> segment.stationKind?.displayName?.uppercase() ?: stringResource(DesignR.string.common_station)
    }
    val detail = if (segment.type == SegmentType.Station) {
        listOfNotNull(
            segment.stationTarget?.formatted?.takeIf { it != "—" },
            segment.weightKg?.let { kg ->
                val number = if (kg % 1.0 == 0.0) kg.toInt().toString() else kg.toString()
                listOfNotNull("$number kg", segment.weightNote).joinToString(" ")
            },
        ).joinToString("  ·  ").ifEmpty { null }
    } else null
    val goal = segment.goalDurationSeconds ?: WorkoutSegment.defaultGoal(segment.type, segment.distanceMeters)

    Row(
        Modifier.fillMaxWidth().heightIn(min = if (isRox) 26.dp else 40.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tag, style = HyroxType.number(10, FontWeight.Bold), color = color, modifier = Modifier.width(34.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (isRox) HyroxType.caption(10, 1.0) else HyroxType.body(13, FontWeight.SemiBold),
                color = if (isRox) HyroxColors.TextSecondary else HyroxColors.TextPrimary,
            )
            if (detail != null) Text(detail, style = HyroxType.body(11), color = HyroxColors.TextSecondary)
        }
        Text(
            HyroxFormat.ms(goal),
            style = HyroxType.number(if (isRox) 11 else 13, FontWeight.SemiBold),
            color = if (isRox) HyroxColors.TextSecondary else HyroxColors.TextPrimary,
        )
    }
    if (!isRox) Hairline()
}
