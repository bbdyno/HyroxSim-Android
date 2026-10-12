package com.bbdyno.hyroxsim.feature.racearchive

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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.DarkPicker
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.OutlineButton
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.design.UnderlineField
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 대회 기록 편집 (iOS `RaceResultEditorViewController`). 사진에서 읽은 값도 여기서 확인하고
 * 고친 다음에야 저장된다 — 읽지 못한 칸은 비어 있다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RaceEditorRoute(
    resultId: String?,
    onBack: () -> Unit,
    onShowLevel: (raceId: String) -> Unit,
    modifier: Modifier = Modifier,
    vm: RaceEditorViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var pickDivision by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(resultId) { vm.load(resultId) }

    HyroxScreen(
        title = stringResource(if (ui.isNew) R.string.race_archive_editor_title_new else R.string.race_archive_editor_title_edit),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("race_editor"),
        actions = {
            TextAction(
                stringResource(DesignR.string.common_save),
                { if (vm.save() != null) onBack() },
                color = HyroxColors.Accent,
                modifier = Modifier.testTag("race_save"),
            )
        },
        bottomBar = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!ui.isNew) {
                    OutlineButton(
                        stringResource(R.string.race_archive_editor_delete),
                        { confirmDelete = true },
                        Modifier.weight(1f),
                        color = HyroxColors.OverGoal,
                        height = 54.dp,
                    )
                }
                PrimaryButton(
                    stringResource(R.string.race_archive_editor_show_level),
                    onClick = { vm.save()?.let(onShowLevel) },
                    enabled = ui.hasAllStations,
                    modifier = Modifier.weight(1.4f).testTag("race_show_level"),
                )
            }
        },
    ) {
        if (ui.fromScan) {
            Text(
                stringResource(R.string.race_archive_editor_scan_note),
                style = HyroxType.body(12, FontWeight.SemiBold),
                color = HyroxColors.Accent,
                modifier = Modifier.padding(top = 16.dp).testTag("race_scan_note"),
            )
        }

        SectionCaption(stringResource(R.string.race_archive_editor_name))
        UnderlineField(
            value = ui.name,
            onValueChange = vm::onName,
            placeholder = stringResource(R.string.race_archive_editor_name_placeholder),
            modifier = Modifier.testTag("race_name"),
        )
        Box(Modifier.height(10.dp))
        LinkRow(
            title = stringResource(R.string.race_archive_editor_date),
            value = ui.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
            valueColor = HyroxColors.TextPrimary,
            onClick = { pickDate = true },
        )
        LinkRow(
            title = stringResource(R.string.race_archive_editor_division),
            value = ui.division.shortName.uppercase(),
            valueColor = HyroxColors.Accent,
            onClick = { pickDivision = true },
            modifier = Modifier.testTag("race_division"),
        )

        SectionCaption(stringResource(R.string.race_archive_editor_section_totals))
        Hairline()
        TimeRow(stringResource(R.string.race_archive_editor_total), ui.total, vm::onTotal, "h:mm:ss", "race_total")
        TimeRow(stringResource(R.string.race_archive_editor_run_total), ui.runTotal, vm::onRunTotal, "mm:ss", "race_run_total")
        TimeRow(stringResource(R.string.race_archive_editor_roxzone), ui.roxzone, vm::onRoxzone, "m:ss", "race_roxzone")

        SectionCaption(stringResource(R.string.race_archive_editor_section_stations))
        Hairline()
        StationKind.standardOrder.forEachIndexed { index, kind ->
            TimeRow(
                label = "%02d  %s".format(index + 1, kind.displayName),
                value = ui.stations[kind].orEmpty(),
                onChange = { vm.onStation(kind, it) },
                placeholder = "m:ss",
                tag = "race_station_${kind.raw}",
            )
        }
        Text(
            stringResource(R.string.race_archive_editor_hint),
            style = HyroxType.body(11),
            color = HyroxColors.TextSecondary,
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
        )
    }

    if (pickDivision) {
        DarkPicker(
            title = stringResource(R.string.race_archive_editor_division),
            options = HyroxDivision.entries.toList(),
            label = { it.displayName },
            selected = ui.division,
            onSelect = {
                vm.onDivision(it)
                pickDivision = false
            },
            onDismiss = { pickDivision = false },
        )
    }
    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = ui.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextAction(stringResource(DesignR.string.common_ok), {
                    state.selectedDateMillis?.let { vm.onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    pickDate = false
                }, color = HyroxColors.Accent)
            },
            dismissButton = { TextAction(stringResource(DesignR.string.common_cancel), { pickDate = false }) },
            colors = DatePickerDefaults.colors(containerColor = HyroxColors.Surface),
        ) {
            DatePicker(state = state, colors = DatePickerDefaults.colors(containerColor = HyroxColors.Surface))
        }
    }
    if (confirmDelete) {
        DarkAlert(
            title = stringResource(R.string.race_archive_editor_delete_confirm_title),
            message = stringResource(R.string.race_archive_editor_delete_confirm_message),
            confirmLabel = stringResource(DesignR.string.common_delete),
            confirmColor = HyroxColors.OverGoal,
            dismissLabel = stringResource(DesignR.string.common_cancel),
            onConfirm = {
                confirmDelete = false
                if (vm.delete()) onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    ui.error?.let { error ->
        DarkAlert(
            title = stringResource(
                if (error == EditorError.SaveFailed) R.string.race_archive_save_failed_title
                else R.string.race_archive_editor_error_title,
            ),
            message = when (error) {
                is EditorError.BadTime -> stringResource(R.string.race_archive_editor_error_bad_time, error.text)
                EditorError.MissingTotal -> stringResource(R.string.race_archive_editor_error_missing_total)
                EditorError.MissingName -> stringResource(R.string.race_archive_editor_error_missing_name)
                EditorError.SaveFailed -> null
            },
            confirmLabel = stringResource(DesignR.string.common_ok),
            onConfirm = vm::clearError,
            onDismiss = vm::clearError,
        )
    }
}

@Composable
private fun TimeRow(label: String, value: String, onChange: (String) -> Unit, placeholder: String, tag: String) {
    val invalid = value.isNotBlank() && HyroxFormat.parseDuration(value) == null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label.uppercase(),
            style = HyroxType.body(12, FontWeight.Bold),
            color = HyroxColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        UnderlineField(
            value = value,
            onValueChange = { text -> onChange(text.filter { it.isDigit() || it == ':' }.take(8)) },
            placeholder = placeholder,
            keyboardType = KeyboardType.Number,
            textAlign = TextAlign.End,
            style = HyroxType.number(16, FontWeight.Bold),
            isError = invalid,
            modifier = Modifier.width(104.dp).testTag(tag),
        )
    }
}
