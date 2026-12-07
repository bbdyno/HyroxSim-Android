package com.bbdyno.hyroxsim.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.bbdyno.hyroxsim.core.design.AccentIconSquircle
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.persistence.repository.WorkoutSummary
import java.text.DateFormat
import java.util.Date
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 운동 기록 목록. APEX CARBON 22.dp 스쿼클 카드 리스트.
 */
@Composable
fun HistoryRoute(
    onBack: (() -> Unit)? = null,
    onOpenSummary: (String) -> Unit,
    onOpenPaywall: () -> Unit,
    modifier: Modifier = Modifier,
    vm: HistoryViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()

    HyroxScreen(
        title = stringResource(R.string.history_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        scrollable = false,
        modifier = modifier.testTag("history"),
    ) {
        if (ui.loaded && ui.visible.isEmpty()) {
            Caption(stringResource(R.string.history_empty), modifier = Modifier.padding(top = 32.dp))
            return@HyroxScreen
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(ui.visible, key = { it.id }) { summary ->
                HistoryRow(summary, onClick = { onOpenSummary(summary.id) })
            }
            if (ui.lockedCount > 0) {
                item(key = "locked") { LockedRow(ui.lockedCount, onOpenPaywall) }
            }
        }
    }
}

@Composable
private fun HistoryRow(summary: WorkoutSummary, onClick: () -> Unit) {
    val isWatch = summary.sourceRaw == "garmin" || summary.sourceRaw == "wear" || summary.sourceRaw == "watch"
    val tint = when (summary.sourceRaw) {
        "wear" -> HyroxColors.Official
        "garmin" -> HyroxColors.Run
        else -> HyroxColors.Accent
    }
    ApexCard(
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
        modifier = Modifier.testTag("history_row"),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccentIconSquircle(
                icon = if (isWatch) Icons.Rounded.Watch else Icons.Rounded.PhoneAndroid,
                tint = tint,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    summary.templateName.uppercase(),
                    style = HyroxType.body(13, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(Date(summary.finishedAtEpochMs)) + "  ·  " + sourceLabel(summary.sourceRaw),
                    style = HyroxType.body(11),
                    color = HyroxColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                HyroxFormat.hmsMs(summary.totalActiveDurationMs),
                style = HyroxType.number(17),
                color = HyroxColors.TextPrimary,
            )
            Text("→", style = HyroxType.body(15, FontWeight.Bold), color = HyroxColors.TextSecondary)
        }
    }
}

@Composable
private fun LockedRow(count: Int, onClick: () -> Unit) {
    ApexCard(
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
        modifier = Modifier.testTag("history_locked"),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccentIconSquircle(
                icon = Icons.Rounded.Lock,
                tint = HyroxColors.Accent,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.history_locked_title_format, count).uppercase(),
                    style = HyroxType.body(13, FontWeight.Bold),
                    color = HyroxColors.Accent,
                )
                Text(
                    stringResource(R.string.history_locked_detail),
                    style = HyroxType.body(11),
                    color = HyroxColors.TextSecondary,
                )
            }
            Text("PRO", style = HyroxType.number(12, FontWeight.Black), color = HyroxColors.Accent)
            Text("→", style = HyroxType.body(15, FontWeight.Bold), color = HyroxColors.Accent)
        }
    }
}

@Composable
private fun sourceLabel(sourceRaw: String): String = when (sourceRaw) {
    "garmin" -> stringResource(R.string.history_source_garmin)
    "wear" -> stringResource(R.string.history_source_wear)
    else -> stringResource(R.string.history_source_manual)
}
