package com.bbdyno.hyroxsim.feature.builder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.DarkPicker
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.OutlineButton
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SquareToggle
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.design.UnderlineField
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.WorkoutSegment
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 커스텀 운동 만들기: 이름, 디비전, 록스존, 구간 편집(순서·삭제·추가), 저장.
 * 구간 편집은 런·스테이션만 다룬다 — 록스존은 저장할 때 자동으로 끼워 넣는다.
 */
@Composable
fun BuilderRoute(
    onBack: () -> Unit,
    onOpenPaywall: () -> Unit,
    modifier: Modifier = Modifier,
    vm: BuilderViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var pickDivision by remember { mutableStateOf(false) }
    var pickStation by remember { mutableStateOf(false) }

    val preview = WorkoutTemplate(
        name = ui.name,
        division = ui.division,
        segments = WorkoutTemplate.materialize(ui.logicalSegments, ui.usesRoxZone),
        usesRoxZone = ui.usesRoxZone,
    )

    HyroxScreen(
        title = stringResource(R.string.builder_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("builder"),
        actions = { TextAction(stringResource(R.string.builder_reset), vm::onResetToPreset) },
        bottomBar = {
            PrimaryButton(
                stringResource(if (ui.saving) R.string.builder_saving else R.string.builder_save),
                onClick = { vm.onSave(onSaved = onBack, onBlocked = onOpenPaywall) },
                enabled = !ui.saving && ui.logicalSegments.isNotEmpty(),
                modifier = Modifier.testTag("builder_save"),
            )
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(stringResource(R.string.builder_stat_segments), preview.segments.size.toString(), Modifier.weight(1f))
            Stat(stringResource(R.string.builder_stat_stations), preview.stationCount.toString(), Modifier.weight(1f))
            Stat(stringResource(R.string.builder_stat_run), "%.1f".format(preview.totalRunDistanceMeters / 1000), Modifier.weight(1f))
            Stat(stringResource(R.string.builder_stat_time), "~${(preview.estimatedDurationSeconds / 60).toInt()}", Modifier.weight(1f))
        }

        SectionCaption(stringResource(R.string.builder_name_label))
        UnderlineField(
            value = ui.name,
            onValueChange = vm::onNameChanged,
            placeholder = stringResource(R.string.builder_name_placeholder),
            modifier = Modifier.testTag("builder_name"),
        )

        Box(Modifier.height(12.dp))
        LinkRow(
            title = stringResource(R.string.builder_section_division),
            value = ui.division.shortName.uppercase(),
            valueColor = HyroxColors.Accent,
            onClick = { pickDivision = true },
        )
        LinkRow(
            title = stringResource(R.string.builder_rox_title),
            subtitle = stringResource(if (ui.usesRoxZone) R.string.builder_rox_on else R.string.builder_rox_off),
            onClick = null,
            trailing = { SquareToggle(ui.usesRoxZone, vm::onRoxZoneToggled) },
        )

        SectionCaption(stringResource(R.string.builder_section_segments))
        Hairline()
        var runIndex = 0
        var stationIndex = 0
        ui.logicalSegments.forEachIndexed { index, segment ->
            val tag = if (segment.type == SegmentType.Run) "R${++runIndex}" else "%02d".format(++stationIndex)
            EditableSegmentRow(
                tag = tag,
                segment = segment,
                canMoveUp = index > 0,
                canMoveDown = index < ui.logicalSegments.lastIndex,
                onUp = { vm.onMoveUp(index) },
                onDown = { vm.onMoveDown(index) },
                onDelete = { vm.onDeleteSegment(index) },
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton(stringResource(R.string.builder_add_run), vm::onAddRun, Modifier.weight(1f), color = HyroxColors.Run)
            OutlineButton(stringResource(R.string.builder_add_station), { pickStation = true }, Modifier.weight(1f), color = HyroxColors.Accent)
        }
    }

    if (pickDivision) {
        DarkPicker(
            title = stringResource(R.string.builder_section_division),
            options = HyroxDivision.entries.toList(),
            label = { it.displayName },
            selected = ui.division,
            onSelect = {
                vm.onDivisionChanged(it)
                pickDivision = false
            },
            onDismiss = { pickDivision = false },
        )
    }
    if (pickStation) {
        DarkPicker(
            title = stringResource(R.string.builder_add_station),
            options = StationKind.standardOrder,
            label = { it.displayName },
            selected = null,
            onSelect = {
                vm.onAddStation(it)
                pickStation = false
            },
            onDismiss = { pickStation = false },
        )
    }
    ui.saveError?.let { error ->
        DarkAlert(
            title = stringResource(R.string.builder_save_failed),
            message = error.ifBlank { null },
            confirmLabel = stringResource(DesignR.string.common_ok),
            onConfirm = vm::clearError,
            onDismiss = vm::clearError,
        )
    }
}

@Composable
private fun Stat(caption: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Caption(caption, tracking = 1.0, maxLines = 1, size = 9)
        FitText(value, style = HyroxType.number(22, FontWeight.Bold), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun EditableSegmentRow(
    tag: String,
    segment: WorkoutSegment,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val isStation = segment.type == SegmentType.Station
    val title = if (isStation) segment.stationKind?.displayName?.uppercase() ?: stringResource(DesignR.string.common_station)
    else stringResource(DesignR.string.common_run_distance, HyroxLabels.distance(segment.distanceMeters ?: 0.0))
    val detail = if (isStation) listOfNotNull(
        segment.stationTarget?.formatted?.takeIf { it != "—" },
        segment.weightKg?.let { kg -> (if (kg % 1.0 == 0.0) kg.toInt().toString() else kg.toString()) + " kg" },
    ).joinToString("  ·  ").ifEmpty { null } else null

    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            tag,
            style = HyroxType.number(10, FontWeight.Bold),
            color = if (isStation) HyroxColors.Station else HyroxColors.Run,
            modifier = Modifier.width(28.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = HyroxType.body(13, FontWeight.SemiBold), color = HyroxColors.TextPrimary)
            if (detail != null) Text(detail, style = HyroxType.body(11), color = HyroxColors.TextSecondary)
        }
        SquareIcon("↑", stringResource(R.string.builder_move_up), canMoveUp, HyroxColors.TextPrimary, onUp)
        SquareIcon("↓", stringResource(R.string.builder_move_down), canMoveDown, HyroxColors.TextPrimary, onDown)
        SquareIcon("✕", stringResource(DesignR.string.common_delete), true, HyroxColors.OverGoal, onDelete)
    }
    Hairline()
}

@Composable
private fun SquareIcon(symbol: String, label: String, enabled: Boolean, color: Color, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .background(HyroxColors.Surface, shape)
            .border(0.5.dp, HyroxColors.CardRim, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Text(symbol, style = HyroxType.body(14, FontWeight.Bold), color = if (enabled) color else HyroxColors.TextTertiary)
    }
}
