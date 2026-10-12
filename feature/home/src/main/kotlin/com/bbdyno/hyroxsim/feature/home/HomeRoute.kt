package com.bbdyno.hyroxsim.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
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
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.TrainingSessions
import com.bbdyno.hyroxsim.core.domain.WorkoutTemplate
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
 * 홈 = "타이밍 타워" (iOS `HomeViewController`): 디비전 페이저, 큰 목표 시간, 구간 띠,
 * 계획 표, START, 그리고 헤어라인으로 나뉜 링크 줄.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeRoute(
    navigation: HomeNavigation,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    // 목표 설정·빌더에서 돌아오면 이 화면이 다시 구성된다.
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
                Text(
                    String.format(Locale.US, "%02d / %02d", ui.selectedIndex + 1, pageCount),
                    style = HyroxType.number(11, FontWeight.SemiBold),
                    color = HyroxColors.TextSecondary,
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
            Hairline(inset.padding(top = 14.dp))
            GoalBlock(
                page = page,
                lastRace = ui.lastRace,
                onEditGoal = { navigation.onOpenGoal(page.template.id) },
                modifier = inset.padding(top = 14.dp),
            )
            SegmentStrip(
                cells = ui.lastRace?.let(::stripCells)?.takeIf { it.size == page.blocks.size }
                    ?: List(page.blocks.size) { StripCell.Upcoming },
                modifier = inset.padding(top = 14.dp),
            )
            PlanTable(page, onMore = { navigation.onOpenDetail(page.template.id) }, modifier = inset.padding(top = 14.dp))
            PrimaryButton(
                stringResource(R.string.home_start),
                onClick = { navigation.onStart(page.template.id) },
                modifier = inset.padding(top = 14.dp).testTag("home_start"),
            )
        }

        // 훈련 세션. 무료는 첫 번째만 시작할 수 있다.
        SectionCaption(stringResource(R.string.home_section_training_sessions), inset)
        Hairline(inset)
        vm.sessions.forEachIndexed { index, kind ->
            val locked = !ui.gate.canStartTrainingSession(index)
            LinkRow(
                title = stringResource(HyroxLabels.sessionNameRes(kind)),
                subtitle = stringResource(HyroxLabels.sessionSummaryRes(kind)),
                value = if (locked) "PRO" else null,
                valueColor = HyroxColors.Accent,
                onClick = {
                    val division = page?.division
                    when {
                        locked -> navigation.onOpenPaywall(PremiumFeature.AllTrainingSessions)
                        division != null -> navigation.onOpenDetail(TrainingSessions.templateId(kind, division))
                    }
                },
                modifier = inset,
            )
        }

        if (ui.savedTemplates.isNotEmpty()) {
            SectionCaption(stringResource(R.string.home_section_saved_templates), inset)
            Hairline(inset)
            ui.savedTemplates.forEach { template ->
                LinkRow(
                    title = template.name,
                    subtitle = templateSummary(template),
                    onClick = { navigation.onOpenDetail(template.id) },
                    modifier = inset,
                )
            }
        }

        SectionCaption(stringResource(R.string.home_section_more), inset)
        Hairline(inset)
        LinkRow(
            title = stringResource(R.string.home_action_create_custom),
            value = if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) "+" else "PRO",
            valueColor = if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) HyroxColors.TextPrimary else HyroxColors.Accent,
            showArrow = false,
            onClick = {
                if (ui.gate.canCreateCustomTemplate(ui.savedTemplates.size)) navigation.onOpenBuilder()
                else navigation.onOpenPaywall(PremiumFeature.UnlimitedTemplates)
            },
            modifier = inset.testTag("home_builder"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_history),
            value = ui.historyCount.toString(),
            onClick = navigation.onOpenHistory,
            modifier = inset.testTag("home_history"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_level),
            onClick = navigation.onOpenLevel,
            modifier = inset.testTag("home_level"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_race_archive),
            onClick = navigation.onOpenRaceArchive,
            modifier = inset.testTag("home_race_archive"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_training_plan),
            subtitle = stringResource(R.string.home_action_training_plan_hint),
            onClick = navigation.onOpenTrainingPlan,
            modifier = inset.testTag("home_training_plan"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_team_strategy),
            subtitle = stringResource(R.string.home_action_team_strategy_hint),
            onClick = { navigation.onOpenTeamStrategy(page?.division?.raw ?: "") },
            modifier = inset.testTag("home_team_strategy"),
        )
        LinkRow(
            title = stringResource(R.string.home_action_settings),
            onClick = navigation.onOpenSettings,
            modifier = inset.testTag("home_settings"),
        )
    }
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
                style = HyroxType.number(54),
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
