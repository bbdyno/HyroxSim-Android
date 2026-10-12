package com.bbdyno.hyroxsim.feature.level

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.DarkPicker
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.domain.analysis.FinishPrediction
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessDiagnosis
import com.bbdyno.hyroxsim.core.domain.analysis.WeaknessItem
import com.bbdyno.hyroxsim.core.domain.courseLabel
import java.text.NumberFormat
import kotlin.math.abs
import com.bbdyno.hyroxsim.core.design.R as DesignR

private const val FITBOOST_URL = "https://play.google.com/store/apps/details?id=com.bbdyno.app.fitboost"

/**
 * 내 수준 (iOS `LevelViewController`): 상위 % 큰 숫자, 비교 대상, 분포 막대, 연령대, 다음 선,
 * 대회 예상 기록, 구간별 약점 표.
 */
@Composable
fun LevelRoute(
    workoutId: String?,
    raceId: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    vm: LevelViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    LaunchedEffect(workoutId, raceId) { vm.load(workoutId, raceId) }

    HyroxScreen(
        title = stringResource(R.string.level_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("level"),
    ) {
        val content = ui.content
        when {
            ui.loading -> Caption("…", modifier = Modifier.padding(top = 24.dp))
            content == null -> {
                Text(
                    stringResource(R.string.level_unavailable_title).uppercase(),
                    style = HyroxType.wide(18, FontWeight.ExtraBold),
                    color = HyroxColors.TextPrimary,
                    modifier = Modifier.padding(top = 32.dp).testTag("level_unavailable"),
                )
                Text(
                    stringResource(R.string.level_unavailable_message),
                    style = HyroxType.body(13),
                    color = HyroxColors.TextSecondary,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            else -> LevelBody(content, vm::selectAgeGroup)
        }
    }
}

@Composable
private fun LevelBody(content: LevelContent, onSelectAgeGroup: (String?) -> Unit) {
    val context = LocalContext.current
    val assessment = content.assessment
    var pickAge by remember { mutableStateOf(false) }

    Caption(
        "${content.division.shortName}  ·  ${HyroxFormat.hms(content.finishSeconds)}",
        size = 11, tracking = 1.5, modifier = Modifier.padding(top = 20.dp),
    )
    Caption(
        stringResource(R.string.level_top_caption),
        color = HyroxColors.Accent, size = 13, tracking = 2.0, wide = true,
        modifier = Modifier.padding(top = 14.dp),
    )
    FitText(
        HyroxFormat.percent(assessment.overallTopPercent, assessment.isOverallClamped),
        style = HyroxType.bigNumber(92),
        modifier = Modifier.fillMaxWidth().testTag("level_top"),
    )
    assessment.athletes?.let { athletes ->
        val count = NumberFormat.getIntegerInstance().format(athletes)
        val season = assessment.seasonLabel
        Text(
            if (season != null) stringResource(R.string.level_population_season_format, count, season)
            else stringResource(R.string.level_population_format, count),
            style = HyroxType.body(12),
            color = HyroxColors.TextSecondary,
            modifier = Modifier.testTag("level_population"),
        )
    }

    DistributionBar(content.markerPosition, Modifier.padding(top = 16.dp))
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Caption(stringResource(R.string.level_bar_fast), tracking = 1.0, modifier = Modifier.weight(1f))
        Caption(stringResource(R.string.level_bar_slow), tracking = 1.0)
    }

    Hairline(Modifier.padding(top = 18.dp))
    val standing = assessment.ageGroup
    LinkRow(
        title = stringResource(R.string.level_age_group),
        subtitle = content.ageGroup ?: stringResource(R.string.level_age_group_choose),
        value = standing?.let {
            stringResource(R.string.level_top_format, HyroxFormat.percent(it.topPercent, it.isClamped))
        },
        valueColor = HyroxColors.Accent,
        onClick = { pickAge = true },
        modifier = Modifier.testTag("level_age_group"),
    )
    assessment.nextMilestone?.let { milestone ->
        LinkRow(
            title = stringResource(R.string.level_milestone_format, HyroxFormat.percent(milestone.topPercent)),
            subtitle = HyroxFormat.hms(milestone.finishSeconds),
            value = "−" + HyroxFormat.ms(milestone.gapSeconds),
            valueColor = HyroxColors.Accent,
            onClick = null,
        )
    }

    content.prediction?.let { PredictionBlock(it) }
    content.diagnosis?.let { diagnosis ->
        WeaknessTable(diagnosis)
        if (diagnosis.recoverableSeconds >= 1) {
            Text(
                stringResource(R.string.level_recoverable_format, HyroxFormat.ms(diagnosis.recoverableSeconds)),
                style = HyroxType.body(13, FontWeight.SemiBold),
                color = HyroxColors.Accent,
                modifier = Modifier.padding(top = 14.dp).testTag("level_recoverable"),
            )
        }
    }

    if (content.suggestsStrengthWork) {
        Hairline(Modifier.padding(top = 18.dp))
        LinkRow(
            title = stringResource(R.string.level_fitboost_title),
            subtitle = stringResource(R.string.level_fitboost_detail),
            uppercaseTitle = false,
            onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FITBOOST_URL))) }
            },
            modifier = Modifier.testTag("level_fitboost"),
        )
    }

    Text(
        stringResource(R.string.level_footnote, content.datasetVersion),
        style = HyroxType.body(11),
        color = HyroxColors.TextTertiary,
        modifier = Modifier.padding(top = 20.dp, bottom = 24.dp),
    )

    if (pickAge) {
        val clear = stringResource(R.string.level_age_group_clear)
        DarkPicker(
            title = stringResource(R.string.level_age_group),
            options = content.ageGroupOptions + clear,
            label = { it },
            selected = content.ageGroup,
            onSelect = {
                onSelectAgeGroup(if (it == clear) null else it)
                pickAge = false
            },
            onDismiss = { pickAge = false },
        )
    }
}

/** 전체 참가자 분포 위의 내 위치. 왼쪽이 가장 빠르다. */
@Composable
private fun DistributionBar(position: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val barHeight = size.height * 0.36f
        val top = (size.height - barHeight) / 2
        drawRect(HyroxColors.Track, topLeft = Offset(0f, top), size = Size(size.width, barHeight))
        val x = (size.width * position).coerceIn(0f, size.width)
        drawRect(HyroxColors.Accent.copy(alpha = 0.35f), topLeft = Offset(x, top), size = Size(size.width - x, barHeight))
        val markerWidth = 4.dp.toPx()
        drawRect(
            Color.White,
            topLeft = Offset((x - markerWidth / 2).coerceIn(0f, size.width - markerWidth), 0f),
            size = Size(markerWidth, size.height),
        )
    }
}

@Composable
private fun PredictionBlock(prediction: FinishPrediction) {
    SectionCaption(stringResource(R.string.level_prediction_caption), color = HyroxColors.Accent)
    Hairline()
    FitText(
        HyroxFormat.hms(prediction.seconds),
        style = HyroxType.bigNumber(56),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("level_prediction"),
    )
    Text(
        if (prediction.basedOn > 1) stringResource(
            R.string.level_prediction_basis_format,
            prediction.basedOn,
            HyroxFormat.hms(prediction.fastestSeconds),
            HyroxFormat.hms(prediction.slowestSeconds),
        ) else stringResource(R.string.level_prediction_basis_single),
        style = HyroxType.body(12),
        color = HyroxColors.TextSecondary,
    )
    val notes = buildList<Pair<String, Color>> {
        prediction.topPercent?.let {
            add(stringResource(R.string.level_top_format, HyroxFormat.percent(it)) to HyroxColors.TextPrimary)
        }
        prediction.trendSecondsPerWeek?.takeIf { abs(it) >= 1 }?.let { trend ->
            val amount = HyroxFormat.ms(abs(trend))
            add(
                if (trend < 0) stringResource(R.string.level_prediction_trend_faster_format, amount) to HyroxColors.Accent
                else stringResource(R.string.level_prediction_trend_slower_format, amount) to HyroxColors.OverGoal,
            )
        }
        prediction.gapToGoalSeconds?.let { gap ->
            val amount = HyroxFormat.ms(abs(gap))
            add(
                if (gap <= 0) stringResource(R.string.level_prediction_goal_ahead_format, amount) to HyroxColors.Accent
                else stringResource(R.string.level_prediction_goal_behind_format, amount) to HyroxColors.OverGoal,
            )
        }
        if (prediction.confidence == FinishPrediction.Confidence.Low) {
            add(stringResource(R.string.level_prediction_low_confidence) to HyroxColors.TextSecondary)
        }
    }
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        notes.forEach { (text, color) -> Text(text, style = HyroxType.body(12, FontWeight.SemiBold), color = color) }
    }
}

@Composable
private fun WeaknessTable(diagnosis: WeaknessDiagnosis) {
    SectionCaption(stringResource(R.string.level_weakness_caption), color = HyroxColors.Accent)
    Text(
        stringResource(R.string.level_weakness_explain),
        style = HyroxType.body(11),
        color = HyroxColors.TextSecondary,
        modifier = Modifier.padding(bottom = 10.dp),
    )
    val timeWidth = 54.dp
    val deltaWidth = 66.dp
    val levelWidth = 54.dp
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Caption(stringResource(R.string.level_column_segment), size = 9, tracking = 1.0, maxLines = 1, modifier = Modifier.weight(1f))
        Caption(stringResource(R.string.level_column_time), size = 9, tracking = 1.0, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(timeWidth))
        Caption(stringResource(R.string.level_column_delta), size = 9, tracking = 0.6, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(deltaWidth))
        Caption(stringResource(R.string.level_column_level), size = 9, tracking = 1.0, maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(levelWidth))
    }
    Hairline()
    diagnosis.items.forEach { item ->
        val color = when {
            item.lostSeconds >= WeaknessDiagnosis.THRESHOLD -> HyroxColors.OverGoal
            item.lostSeconds <= -WeaknessDiagnosis.THRESHOLD -> HyroxColors.Accent
            else -> HyroxColors.TextSecondary
        }
        val title = when (val kind = item.kind) {
            WeaknessItem.Kind.Running -> stringResource(R.string.level_running)
            is WeaknessItem.Kind.Station -> kind.kind.courseLabel
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                style = HyroxType.body(12, FontWeight.Bold),
                color = HyroxColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
            )
            Text(HyroxFormat.ms(item.actualSeconds), style = HyroxType.number(13, FontWeight.SemiBold), color = HyroxColors.TextPrimary, textAlign = TextAlign.End, modifier = Modifier.width(timeWidth))
            Text(HyroxFormat.signed(item.lostSeconds), style = HyroxType.number(13, FontWeight.ExtraBold), color = color, textAlign = TextAlign.End, modifier = Modifier.width(deltaWidth))
            Text(HyroxFormat.percent(item.levelTopPercent), style = HyroxType.number(13, FontWeight.SemiBold), color = HyroxColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.width(levelWidth))
        }
        Hairline()
    }
    Box(Modifier.height(0.dp))
}
