package com.bbdyno.hyroxsim.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.AccentIconSquircle
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.CapsulePill
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxLabels
import com.bbdyno.hyroxsim.core.design.HyroxSpacing
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.SegmentStrip
import com.bbdyno.hyroxsim.core.design.StripCell
import com.bbdyno.hyroxsim.core.design.VSpace
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.TrainingSessions
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
import com.bbdyno.hyroxsim.core.domain.analysis.TrainingSessionKind
import com.bbdyno.hyroxsim.core.domain.resultBlocks
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import java.util.Locale

/** 홈에서 다른 화면으로 가는 길. */
data class HomeNavigation(
    val onOpenDetail: (templateKey: String) -> Unit,
    val onStart: (templateKey: String) -> Unit,
    val onOpenGoal: (templateKey: String) -> Unit,
    val onOpenBuilder: () -> Unit,
    val onOpenHistory: () -> Unit,
    val onOpenLevel: () -> Unit,
    val onOpenRaceArchive: () -> Unit,
    val onOpenTrainingPlan: () -> Unit,
    val onOpenTeamStrategy: (divisionRaw: String) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenPaywall: (PremiumFeature) -> Unit,
    val onOpenArena: () -> Unit = {},
)

/** 완료한 운동을 띠 칸 색으로 바꾼다. 목표가 없던 구간은 중립색. */
internal fun stripCells(workout: CompletedWorkout): List<StripCell> = workout.resultBlocks.map { block ->
    val delta = block.deltaSeconds
    when {
        delta == null -> StripCell.Neutral
        delta > 0 -> StripCell.Behind
        else -> StripCell.Ahead
    }
}

/**
 * 홈: APEX CARBON 타이밍 타워 + 경기장 아레나 배너 + 22dp 스쿼클 카드.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeRoute(
    navigation: HomeNavigation,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    LaunchedEffect(Unit) { vm.refreshGoals() }

    Column(
        modifier
            .fillMaxSize()
            .background(HyroxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp, bottom = 32.dp)
            .testTag("home"),
    ) {
        val inset = Modifier.padding(horizontal = HyroxSpacing.screen)
        val pageCount = ui.pages.size

        Row(inset.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Caption("HYROX SIM", size = 11, tracking = 4.0, wide = true, modifier = Modifier.weight(1f))
            if (pageCount > 0) {
                CapsulePill(
                    text = String.format(Locale.US, "%02d / %02d", ui.selectedIndex + 1, pageCount),
                    tint = HyroxColors.TextSecondary,
                )
            }
        }

        if (pageCount > 0) {
            val pagerState = rememberPagerState(initialPage = ui.selectedIndex, pageCount = { pageCount })
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage }.collect(vm::onPageSelected)
            }
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { index ->
                val page = ui.pages[index]
                DivisionPageCell(page, onClick = { navigation.onOpenDetail(page.template.id) }, modifier = inset)
            }
        }

        val page = ui.selected
        if (page != null) {
            VSpace(14.dp)
            ApexCard(modifier = inset, padding = PaddingValues(18.dp)) {
                GoalBlock(
                    page = page,
                    lastRace = ui.lastRace,
                    onEditGoal = { navigation.onOpenGoal(page.template.id) },
                )
                SegmentStrip(
                    cells = ui.lastRace?.let(::stripCells)?.takeIf { it.size == page.blocks.size }
                        ?: List(page.blocks.size) { StripCell.Upcoming },
                    modifier = Modifier.padding(top = 14.dp),
                )
                PlanTable(page, onMore = { navigation.onOpenDetail(page.template.id) }, modifier = Modifier.padding(top = 14.dp))
                PrimaryButton(
                    stringResource(R.string.home_start),
                    onClick = { navigation.onStart(page.template.id) },
                    modifier = Modifier.padding(top = 14.dp).testTag("home_start"),
                )
            }
        }

        // Official 89-Venue 2D/3D Arena Banner
        VSpace(12.dp)
        ApexCard(
            modifier = inset.testTag("home_arena_banner"),
            padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            onClick = navigation.onOpenArena,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconSquircle(icon = Icons.Rounded.Map, tint = HyroxColors.Official)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Caption(stringResource(R.string.home_arena_badge), color = HyroxColors.Official, size = 10)
                    Text(
                        stringResource(R.string.home_arena_title),
                        style = HyroxType.body(14, FontWeight.Bold),
                        color = HyroxColors.TextPrimary,
                    )
                    Text(
                        stringResource(R.string.home_arena_subtitle),
                        style = HyroxType.body(11),
                        color = HyroxColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("→", style = HyroxType.body(16, FontWeight.Bold), color = HyroxColors.Official)
            }
        }

        // 훈련 세션
        SectionCaption(stringResource(R.string.home_section_training_sessions), inset)
        ApexCard(modifier = inset, padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            vm.sessions.forEachIndexed { index, kind ->
                val locked = !ui.gate.canStartTrainingSession(index)
                val tint = sessionTint(kind)
                val icon = sessionIcon(kind)
                LinkRow(
                    title = stringResource(HyroxLabels.sessionNameRes(kind)),
                    subtitle = stringResource(HyroxLabels.sessionSummaryRes(kind)),
                    value = if (locked) "PRO" else null,
                    valueColor = HyroxColors.Accent,
                    leading = { AccentIconSquircle(icon = icon, tint = tint) },
                    onClick = {
                        val division = page?.division
                        when {
                            locked -> navigation.onOpenPaywall(PremiumFeature.AllTrainingSessions)
                            division != null -> navigation.onOpenDetail(TrainingSessions.templateId(kind, division))
                        }
                    },
                )
            }
        }

        if (ui.savedTemplates.isNotEmpty()) {
            SectionCaption(stringResource(R.string.home_section_saved_templates), inset)
            ApexCard(modifier = inset, padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                ui.savedTemplates.forEach { template ->
                    LinkRow(
                        title = template.name,
                        subtitle = templateSummary(template),
                        leading = { AccentIconSquircle(icon = Icons.Rounded.FitnessCenter, tint = HyroxColors.VoltGold) },
                        onClick = { navigation.onOpenDetail(template.id) },
                    )
                }
            }
        }

        SectionCaption(stringResource(R.string.home_section_more), inset)
        ApexCard(modifier = inset, padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            LinkRow(
                title = stringResource(R.string.home_action_create_custom),
                value = if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) "+" else "PRO",
                valueColor = if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) HyroxColors.TextPrimary else HyroxColors.Accent,
                showArrow = false,
                leading = { AccentIconSquircle(icon = Icons.Rounded.AddCircleOutline, tint = HyroxColors.VoltGold) },
                onClick = {
                    if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) navigation.onOpenBuilder()
                    else navigation.onOpenPaywall(PremiumFeature.UnlimitedTemplates)
                },
                modifier = Modifier.testTag("home_builder"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_history),
                value = ui.historyCount.toString(),
                leading = { AccentIconSquircle(icon = Icons.Rounded.History, tint = HyroxColors.Run) },
                onClick = navigation.onOpenHistory,
                modifier = Modifier.testTag("home_history"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_level),
                leading = { AccentIconSquircle(icon = Icons.Rounded.Leaderboard, tint = HyroxColors.Official) },
                onClick = navigation.onOpenLevel,
                modifier = Modifier.testTag("home_level"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_race_archive),
                leading = { AccentIconSquircle(icon = Icons.Rounded.EmojiEvents, tint = HyroxColors.VoltGold) },
                onClick = navigation.onOpenRaceArchive,
                modifier = Modifier.testTag("home_race_archive"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_training_plan),
                subtitle = stringResource(R.string.home_action_training_plan_hint),
                leading = { AccentIconSquircle(icon = Icons.Rounded.CalendarMonth, tint = HyroxColors.Run) },
                onClick = navigation.onOpenTrainingPlan,
                modifier = Modifier.testTag("home_training_plan"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_team_strategy),
                subtitle = stringResource(R.string.home_action_team_strategy_hint),
                leading = { AccentIconSquircle(icon = Icons.Rounded.Groups, tint = HyroxColors.RoxZone) },
                onClick = { navigation.onOpenTeamStrategy(page?.division?.raw ?: "") },
                modifier = Modifier.testTag("home_team_strategy"),
            )
            LinkRow(
                title = stringResource(R.string.home_action_settings),
                leading = { AccentIconSquircle(icon = Icons.Rounded.Settings, tint = HyroxColors.TextSecondary) },
                onClick = navigation.onOpenSettings,
                modifier = Modifier.testTag("home_settings"),
            )
        }
    }
}

private fun sessionTint(kind: TrainingSessionKind): Color = when (kind) {
    TrainingSessionKind.CompromisedRun -> HyroxColors.Run
    TrainingSessionKind.HalfSimulation -> HyroxColors.Official
    TrainingSessionKind.StationIntervals -> HyroxColors.VoltGold
    TrainingSessionKind.RoxZoneDrill -> HyroxColors.RoxZone
    TrainingSessionKind.WallBallLadder -> HyroxColors.VoltGold
    TrainingSessionKind.PftBenchmark -> HyroxColors.Run
}

private fun sessionIcon(kind: TrainingSessionKind) = when (kind) {
    TrainingSessionKind.CompromisedRun -> Icons.Rounded.DirectionsRun
    TrainingSessionKind.HalfSimulation -> Icons.Rounded.Timer
    TrainingSessionKind.StationIntervals -> Icons.Rounded.FitnessCenter
    TrainingSessionKind.RoxZoneDrill -> Icons.Rounded.Map
    TrainingSessionKind.WallBallLadder -> Icons.Rounded.FitnessCenter
    TrainingSessionKind.PftBenchmark -> Icons.Rounded.Leaderboard
}

@Composable
private fun templateSummary(template: WorkoutTemplate): String = stringResource(
    R.string.home_template_summary,
    template.stationCount,
    template.totalRunDistanceMeters / 1000,
    (template.estimatedDurationSeconds / 60).toInt(),
)

@Composable
private fun DivisionPageCell(page: DivisionPage, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (title, format) = HyroxLabels.divisionTitle(page.division)
    val minutes = page.goalSeconds / 60
    val meta = stringResource(R.string.home_division_meta, page.template.stationCount, minutes)
    Column(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FitText(title, style = HyroxType.wide(24, FontWeight.ExtraBold), modifier = Modifier.fillMaxWidth(), minScale = 0.6f)
        Caption(if (format != null) "$format  ·  $meta" else meta, size = 11, tracking = 1.2, maxLines = 1)
    }
}

@Composable
private fun GoalBlock(page: DivisionPage, lastRace: CompletedWorkout?, onEditGoal: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).clickable(role = Role.Button, onClick = onEditGoal).testTag("home_goal")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Caption(stringResource(R.string.home_goal), color = HyroxColors.Accent)
                Caption(stringResource(R.string.home_goal_edit), color = HyroxColors.TextTertiary)
            }
            FitText(
                HyroxFormat.hms(page.goalSeconds.toDouble()),
                style = HyroxType.number(52),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 12.dp, bottom = 10.dp)) {
            if (lastRace == null) {
                Caption(stringResource(R.string.home_no_race_yet), tracking = 1.0)
            } else {
                Caption(stringResource(R.string.home_last_race), tracking = 1.0)
                Text(
                    HyroxFormat.hmsMs(lastRace.totalActiveDurationMs),
                    style = HyroxType.number(15, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                )
                val blocks = lastRace.resultBlocks
                if (blocks.isNotEmpty() && blocks.all { it.goalSeconds != null }) {
                    val delta = blocks.sumOf { it.deltaSeconds ?: 0.0 }
                    Text(
                        HyroxFormat.signed(delta),
                        style = HyroxType.number(12),
                        color = if (delta > 0) HyroxColors.OverGoal else HyroxColors.Accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanTable(page: DivisionPage, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val shown = 5
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Caption("#", tracking = 1.0, modifier = Modifier.width(34.dp))
            Caption(stringResource(R.string.home_plan_segment), tracking = 1.0, modifier = Modifier.weight(1f))
            Caption(stringResource(R.string.home_plan_goal), tracking = 1.0)
        }
        Hairline()
        page.blocks.take(shown).forEach { block ->
            Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Text(
                    HyroxFormat.ms(block.goalSeconds),
                    style = HyroxType.number(13, FontWeight.SemiBold),
                    color = HyroxColors.TextPrimary,
                    textAlign = TextAlign.End,
                )
            }
        }
        val more = page.blocks.size - shown
        if (more > 0) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp).clickable(role = Role.Button, onClick = onMore),
            ) {
                Caption(stringResource(R.string.home_plan_more, more), tracking = 1.0)
            }
        }
        Hairline()
    }
}
