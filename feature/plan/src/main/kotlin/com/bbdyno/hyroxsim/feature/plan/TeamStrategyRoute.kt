package com.bbdyno.hyroxsim.feature.plan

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
import com.bbdyno.hyroxsim.core.design.DarkPicker
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SquareSegmented
import com.bbdyno.hyroxsim.core.design.UnderlineField
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.courseLabel
import com.bbdyno.hyroxsim.core.domain.team.RelayDivision
import com.bbdyno.hyroxsim.core.domain.team.TeamEntry
import com.bbdyno.hyroxsim.core.domain.team.TeamFormat
import com.bbdyno.hyroxsim.core.domain.team.isDoubles
import kotlin.math.roundToInt
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 더블스·릴레이 전략 추천. 스테이션마다 누가 더 강한지 고르면 분담을 추천한다 — 더블스는
 * 강한 쪽이 65%, 릴레이는 1인당 2구간.
 */
@Composable
fun TeamStrategyRoute(
    divisionRaw: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    vm: TeamStrategyViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    var pickDivision by remember { mutableStateOf(false) }
    LaunchedEffect(divisionRaw) { vm.start(divisionRaw) }

    val entry = ui.entry
    val names = entry.defaultMemberNames
    val evenLabel = stringResource(R.string.team_strategy_even)
    val doublesLabel = stringResource(R.string.team_format_doubles)
    val relayLabel = stringResource(R.string.team_format_relay)

    HyroxScreen(
        title = stringResource(R.string.team_strategy_screen_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("team_strategy"),
    ) {
        SquareSegmented(
            options = listOf(TeamFormat.Doubles, TeamFormat.Relay),
            selected = entry.format,
            label = { if (it == TeamFormat.Doubles) doublesLabel else relayLabel },
            onSelect = vm::setFormat,
            modifier = Modifier.padding(top = 18.dp).testTag("team_format"),
        )
        Box(Modifier.height(8.dp))
        LinkRow(
            title = stringResource(R.string.team_division),
            value = entry.displayName.uppercase(),
            valueColor = HyroxColors.Accent,
            onClick = { pickDivision = true },
        )
        GoalField(ui.goalSeconds, vm::setGoalSeconds)

        Text(
            stringResource(
                if (entry.format == TeamFormat.Doubles) R.string.team_strategy_intro_doubles else R.string.team_strategy_intro_relay,
            ),
            style = HyroxType.body(12),
            color = HyroxColors.TextSecondary,
            modifier = Modifier.padding(top = 14.dp),
        )

        SectionCaption(stringResource(R.string.team_strategy_title), color = HyroxColors.Accent)
        Hairline()
        StationKind.standardOrder.forEachIndexed { index, kind ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("%02d".format(index + 1), style = HyroxType.number(10, FontWeight.Bold), color = HyroxColors.Accent, modifier = Modifier.width(30.dp))
                    Text(kind.courseLabel, style = HyroxType.body(13, FontWeight.Bold), color = HyroxColors.TextPrimary)
                }
                SquareSegmented(
                    options = listOf<Int?>(null) + names.indices,
                    selected = ui.strongerSlot.getOrNull(index),
                    label = { slot -> slot?.let { names[it] } ?: evenLabel },
                    onSelect = { vm.setStronger(index, it) },
                    modifier = Modifier.testTag("team_station_$index"),
                )
            }
            Hairline()
        }

        val strategy = ui.strategy
        val reference = ui.reference
        if (strategy != null && reference != null) {
            SectionCaption(stringResource(R.string.team_section_stations), color = HyroxColors.Accent)
            Hairline()
            StationKind.standardOrder.forEachIndexed { index, kind ->
                val shares = strategy.stationShares[index]
                val text = if (entry.format == TeamFormat.Relay) {
                    names[shares.indexOfFirst { it >= 0.999 }.coerceAtLeast(0)]
                } else {
                    names.indices.joinToString("  ·  ") { "${names[it]} ${(shares[it] * 100).roundToInt()}%" }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        kind.courseLabel,
                        style = HyroxType.body(12, FontWeight.Bold),
                        color = if (strategy.honored[index]) HyroxColors.TextPrimary else HyroxColors.OverGoal,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        HyroxFormat.ms(reference.seconds(kind)),
                        style = HyroxType.number(12, FontWeight.SemiBold),
                        color = HyroxColors.TextSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(54.dp),
                    )
                    Text(
                        text,
                        style = HyroxType.number(13, FontWeight.ExtraBold),
                        color = HyroxColors.Accent,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(132.dp).testTag("team_share_$index"),
                    )
                }
                Hairline()
            }

            SectionCaption(stringResource(R.string.team_section_workload))
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                names.forEachIndexed { slot, name ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Caption(name, tracking = 1.0)
                        Text(
                            "${(strategy.memberLoadShares[slot] * 100).roundToInt()}%",
                            style = HyroxType.number(22, FontWeight.Bold),
                            color = HyroxColors.TextPrimary,
                        )
                    }
                }
            }
            Hairline()

            if (strategy.unhonoredStationIndices.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.team_strategy_unhonored_format,
                        strategy.unhonoredStationIndices.joinToString(", ") { StationKind.standardOrder[it].displayName },
                    ),
                    style = HyroxType.body(12, FontWeight.SemiBold),
                    color = HyroxColors.OverGoal,
                    modifier = Modifier.padding(top = 12.dp).testTag("team_unhonored"),
                )
            }
            Text(
                if (reference.isEstimated && entry.format == TeamFormat.Relay)
                    stringResource(R.string.team_note_estimated, reference.division.displayName)
                else stringResource(R.string.team_note_reference, reference.division.displayName),
                style = HyroxType.body(11),
                color = HyroxColors.TextTertiary,
                modifier = Modifier.padding(top = 14.dp, bottom = 24.dp),
            )
        }
    }

    if (pickDivision) {
        when (entry) {
            is TeamEntry.Doubles -> DarkPicker(
                title = stringResource(R.string.team_division),
                options = HyroxDivision.entries.filter { it.isDoubles },
                label = { it.displayName },
                selected = entry.division,
                onSelect = {
                    vm.setDoublesDivision(it)
                    pickDivision = false
                },
                onDismiss = { pickDivision = false },
            )
            is TeamEntry.Relay -> DarkPicker(
                title = stringResource(R.string.team_division),
                options = RelayDivision.entries.toList(),
                label = { it.displayName },
                selected = entry.division,
                onSelect = {
                    vm.setRelayDivision(it)
                    pickDivision = false
                },
                onDismiss = { pickDivision = false },
            )
        }
    }
}

@Composable
private fun GoalField(goalSeconds: Int, onChange: (Int) -> Unit) {
    var text by remember(goalSeconds) { mutableStateOf(HyroxFormat.hms(goalSeconds.toDouble())) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.team_section_goal),
            style = HyroxType.body(13, FontWeight.Bold),
            color = HyroxColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        UnderlineField(
            value = text,
            onValueChange = { input ->
                text = input.filter { it.isDigit() || it == ':' }.take(8)
                HyroxFormat.parseDuration(text)?.takeIf { it >= 600 }?.let(onChange)
            },
            placeholder = "h:mm:ss",
            keyboardType = KeyboardType.Number,
            textAlign = TextAlign.End,
            style = HyroxType.number(16, FontWeight.Bold),
            isError = HyroxFormat.parseDuration(text) == null,
            modifier = Modifier.width(110.dp).testTag("team_goal"),
        )
    }
    Hairline()
}
