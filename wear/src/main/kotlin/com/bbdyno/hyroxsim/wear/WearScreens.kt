package com.bbdyno.hyroxsim.wear

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun WearHomeScreen(
    ui: WearUiState,
    onStartDivision: (HyroxDivision) -> Unit,
    onStartTemplate: (WorkoutTemplate) -> Unit,
    onSyncNow: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val accent = MaterialTheme.colors.primary

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(WearColors.Background),
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                ) {
                    Text(
                        text = "HYROX SIM",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = accent,
                    )
                    // Race D-Day & Goal Pill
                    val ddayText = when {
                        ui.daysToRace == null -> null
                        ui.daysToRace == 0L -> stringResource(R.string.wear_race_today)
                        ui.daysToRace > 0L -> stringResource(R.string.wear_race_dday, ui.daysToRace.toInt())
                        else -> null
                    }
                    val goalSec = ui.syncState.raceGoalSeconds
                    val pillText = listOfNotNull(
                        ddayText,
                        goalSec?.let { stringResource(R.string.wear_goal_prefix, formatHms(it.toDouble())) },
                    ).joinToString(" · ").ifBlank { "APEX 2.1" }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.14f))
                            .border(0.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable(role = Role.Button, onClick = onSyncNow)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = pillText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (ui.syncState.customTemplates.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.wear_custom_header),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = WearColors.Run,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(ui.syncState.customTemplates, key = { it.id }) { tpl ->
                    WearTemplateCard(
                        title = tpl.name,
                        subtitle = "${tpl.stationCount} STN · ${(tpl.totalRunDistanceMeters / 1000).toInt()} KM",
                        accent = WearColors.Run,
                        onClick = { onStartTemplate(tpl) },
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.wear_divisions_header),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = WearColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            items(HyroxDivision.entries, key = { it.raw }) { division ->
                val goalSec = ui.syncState.goals
                    .firstOrNull { it.divisionRaw == division.raw }
                    ?.let { (it.targetTotalMs / 1000L).toInt() }
                    ?: com.bbdyno.hyroxsim.core.domain.PaceReference.referenceTotalSeconds(division)
                WearTemplateCard(
                    title = division.shortName,
                    subtitle = "GOAL ${formatHms(goalSec.toDouble())}",
                    accent = accent,
                    onClick = { onStartDivision(division) },
                )
            }

            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(WearColors.Card)
                        .border(0.5.dp, WearColors.CardRim, RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onSyncNow)
                        .padding(vertical = 8.dp),
                ) {
                    Text(
                        text = if (ui.isRequestingSync) "…" else stringResource(R.string.wear_sync_phone),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = WearColors.Official,
                    )
                }
            }
        }
    }
}

@Composable
private fun WearTemplateCard(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WearColors.Card, shape)
            .border(0.5.dp, WearColors.CardRim, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title.uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = WearColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = WearColors.TextSecondary,
                maxLines = 1,
            )
        }
        Text(
            text = "▶",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
    }
}

@Composable
fun WearActiveWorkoutScreen(
    hud: WearActiveHud,
    onTogglePause: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
) {
    val accent = MaterialTheme.colors.primary
    val phaseColor = when (hud.segmentType) {
        SegmentType.Run -> WearColors.Run
        SegmentType.RoxZone -> WearColors.RoxZone
        SegmentType.Station -> WearColors.Station
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .background(WearColors.Background)
            .padding(horizontal = 14.dp, vertical = 16.dp),
    ) {
        // Top 16-segment progress strip
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        ) {
            WearProgressStrip(cells = hud.stripCells, accent = accent)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(phaseColor.copy(alpha = 0.16f))
                        .border(0.5.dp, phaseColor.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = hud.segmentTitle,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = phaseColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = hud.lapText,
                    style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    color = WearColors.TextSecondary,
                )
            }
        }

        // Large Tabular Timer + Goal Delta Pill
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hud.isPaused) {
                Text(
                    text = stringResource(R.string.wear_paused),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = WearColors.RoxZone,
                )
            }
            Text(
                text = formatTimer(hud.segmentElapsedMs),
                style = TextStyle(
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = WearAthleticCondensedFontFamily,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-0.4).sp,
                ),
                color = if (hud.isPaused) WearColors.TextSecondary else WearColors.TextPrimary,
                maxLines = 1,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = formatTimer(hud.totalElapsedMs),
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum"),
                    color = WearColors.TextSecondary,
                )
                val deltaSec = hud.deltaMs / 1000.0
                val deltaColor = if (deltaSec > 0) WearColors.RoxZone else accent
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(deltaColor.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = formatSigned(deltaSec),
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum"),
                        color = deltaColor,
                    )
                }
            }
        }

        // Capsule Controls: Pause / Next / Finish
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        ) {
            WearControlPill(
                label = if (hud.isPaused) "▶" else "❚❚",
                fg = WearColors.TextPrimary,
                bg = WearColors.Card,
                onClick = onTogglePause,
                modifier = Modifier.weight(1f),
            )
            WearControlPill(
                label = stringResource(R.string.wear_next),
                fg = Color.Black,
                bg = accent,
                onClick = onNext,
                modifier = Modifier.weight(1.5f),
            )
            WearControlPill(
                label = "■",
                fg = WearColors.Destructive,
                bg = WearColors.Card,
                onClick = onFinish,
                modifier = Modifier.weight(0.9f),
            )
        }
    }
}

@Composable
private fun WearControlPill(
    label: String,
    fg: Color,
    bg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .background(bg, shape)
            .border(0.5.dp, WearColors.CardRim, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
    ) {
        Text(
            text = label.uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun WearProgressStrip(cells: List<WearCellState>, accent: Color) {
    Canvas(modifier = Modifier.fillMaxWidth(0.76f).height(6.dp)) {
        if (cells.isEmpty()) return@Canvas
        val gap = 2.dp.toPx()
        val count = cells.size
        val w = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        cells.forEachIndexed { idx, cell ->
            val color = when (cell) {
                WearCellState.Ahead -> accent
                WearCellState.Behind -> WearColors.RoxZone
                WearCellState.Current -> Color.White
                WearCellState.Neutral -> WearColors.TextSecondary
                WearCellState.Upcoming -> Color(0xFF262B3D)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(idx * (w + gap), 0f),
                size = Size(w, size.height),
                cornerRadius = r,
            )
        }
    }
}

@Composable
fun WearSummaryScreen(
    summary: WearSummaryState,
    onDone: () -> Unit,
) {
    val workout = summary.workout
    val accent = MaterialTheme.colors.primary
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().background(WearColors.Background),
        ) {
            item {
                Text(
                    text = stringResource(R.string.wear_summary_title),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = accent,
                )
            }
            if (workout != null) {
                item {
                    Text(
                        text = formatHms(workout.totalActiveDurationMs / 1000.0),
                        style = TextStyle(
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = WearAthleticCondensedFontFamily,
                            fontFeatureSettings = "tnum",
                            letterSpacing = (-0.4).sp,
                        ),
                        color = WearColors.TextPrimary,
                    )
                }
                if (summary.totalTargetMs > 0L) {
                    val deltaSec = (workout.totalActiveDurationMs - summary.totalTargetMs) / 1000.0
                    val deltaColor = if (deltaSec > 0) WearColors.RoxZone else accent
                    item {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(deltaColor.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = formatSigned(deltaSec),
                                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = deltaColor,
                            )
                        }
                    }
                }
                item {
                    val runMs = workout.runSegments.sumOf { it.activeDurationMs }
                    val roxMs = workout.roxZoneSegments.sumOf { it.activeDurationMs }
                    val stnMs = workout.stationSegments.sumOf { it.activeDurationMs }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(WearColors.Card)
                            .border(0.5.dp, WearColors.CardRim, RoundedCornerShape(16.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        SplitMini(stringResource(R.string.wear_summary_run), formatHms(runMs / 1000.0), WearColors.Run)
                        SplitMini(stringResource(R.string.wear_summary_rox), formatHms(roxMs / 1000.0), WearColors.RoxZone)
                        SplitMini(stringResource(R.string.wear_summary_stn), formatHms(stnMs / 1000.0), WearColors.Station)
                    }
                }
                item {
                    Text(
                        text = stringResource(if (summary.syncedToPhone) R.string.wear_synced_ok else R.string.wear_saved_local),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (summary.syncedToPhone) WearColors.Official else WearColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                Spacer(Modifier.height(2.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .clickable(role = Role.Button, onClick = onDone),
                ) {
                    Text(
                        text = stringResource(R.string.wear_done).uppercase(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        color = Color.Black,
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitMini(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = color)
        Text(
            value,
            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = WearColors.TextPrimary,
        )
    }
}

private fun formatHms(seconds: Double): String {
    val total = seconds.roundToLong().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

private fun formatTimer(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatSigned(seconds: Double): String {
    if (abs(seconds) < 1) return "±0:00"
    val total = abs(seconds).roundToLong()
    val sign = if (seconds > 0) "+" else "−"
    return String.format(Locale.US, "%s%d:%02d", sign, total / 60, total % 60)
}
