package com.bbdyno.hyroxsim.feature.active

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.FitText
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxSpacing
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.SegmentStrip
import com.bbdyno.hyroxsim.core.design.StripCell
import com.bbdyno.hyroxsim.core.domain.SegmentType
import com.bbdyno.hyroxsim.core.domain.StationKind
import com.bbdyno.hyroxsim.core.domain.courseLabel
import java.util.Locale
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 운동 중 = "큰 숫자" (iOS `ActiveWorkoutViewController`): 위에 구간 띠, 구간 라벨, 화면을
 * 채우는 기울어진 구간 타이머, 눈에 띄는 목표 대비, 작은 통계 줄, 각진 조작부.
 *
 * 배경은 항상 블랙이다 — 세그먼트 종류는 상단 라벨 색으로만 구분한다.
 */
@Composable
fun ActiveWorkoutRoute(
    templateKey: String,
    onFinished: (savedWorkoutId: String?) -> Unit,
    modifier: Modifier = Modifier,
    vm: ActiveWorkoutViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()

    // 시스템 뒤로 가기는 달리던 운동을 버리게 된다. 끝내기는 이 화면의 버튼으로만 한다.
    BackHandler(enabled = !ui.finished) {}

    // 화면이 꺼지면 타이머를 볼 수 없고 앱이 뒤로 밀린다.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(templateKey) { vm.start(templateKey) }

    // 끝나면(마지막 구간을 넘겼거나 종료를 눌렀거나) 저장이 끝난 뒤 요약으로 넘어간다.
    LaunchedEffect(ui.finished, ui.savedWorkoutId) {
        if (ui.finished && (ui.savedWorkoutId != null || ui.totalSegments == 0)) onFinished(ui.savedWorkoutId)
    }

    Column(
        modifier
            .fillMaxSize()
            .background(HyroxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = HyroxSpacing.screen)
            .padding(top = 16.dp, bottom = 16.dp)
            .testTag("active"),
    ) {
        SegmentStrip(ui.strip.map(::cell), cellHeight = 12.dp)

        val accent = when (ui.segmentType) {
            SegmentType.Run -> HyroxColors.Run
            SegmentType.RoxZone -> HyroxColors.RoxZone
            SegmentType.Station -> HyroxColors.Station
        }
        Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Caption(
                segmentLabel(ui.segmentType, ui.segmentOrdinal, ui.stationKind),
                color = accent, size = 12, tracking = 0.6, maxLines = 1,
                modifier = Modifier.weight(1f).testTag("active_label"),
            )
            Text(
                String.format(Locale.US, "%02d / %02d", (ui.currentSegmentIndex + 1).coerceAtLeast(0), ui.totalSegments),
                style = HyroxType.number(11, FontWeight.SemiBold),
                color = HyroxColors.TextSecondary,
            )
        }
        FitText(
            ui.segmentDetail?.uppercase() ?: " ",
            style = HyroxType.wide(18, FontWeight.Bold),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )

        Spacer(Modifier.weight(0.6f))
        // 멈춰 있으면 캡션 자리에 알린다 — 큰 숫자를 가리지 않는다.
        Caption(
            stringResource(if (ui.isPaused) R.string.active_paused else R.string.active_segment_time),
            color = if (ui.isPaused) HyroxColors.OverGoal else HyroxColors.TextSecondary,
            size = if (ui.isPaused) 12 else 10,
            tracking = 0.6,
        )
        FitText(
            HyroxFormat.timer(ui.segmentElapsedMs),
            style = HyroxType.bigNumber(118).copy(lineHeight = 124.sp),
            color = if (ui.isPaused) HyroxColors.TextTertiary else HyroxColors.TextPrimary,
            modifier = Modifier.fillMaxWidth().testTag("active_timer"),
        )

        Hairline(Modifier.padding(top = 10.dp))
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Caption(stringResource(R.string.active_vs_goal))
                Text(
                    stringResource(R.string.active_goal_value, HyroxFormat.timer(ui.blockTargetMs)),
                    style = HyroxType.number(15, FontWeight.Bold),
                    color = HyroxColors.TextSecondary,
                )
            }
            FitText(
                HyroxFormat.signed(ui.blockDeltaMs / 1000.0),
                style = HyroxType.bigNumber(44),
                color = if (ui.blockDeltaMs > 0) HyroxColors.OverGoal else HyroxColors.Accent,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1.2f).testTag("active_delta"),
            )
        }
        Hairline()

        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Stat(stringResource(R.string.active_stat_hr), ui.currentHr?.toString() ?: "—", Modifier.weight(1f))
            Stat(stringResource(R.string.active_stat_total), HyroxFormat.timer(ui.totalElapsedMs), Modifier.weight(1.3f))
            Stat(
                stringResource(R.string.active_stat_total_delta),
                HyroxFormat.signed(ui.totalDeltaMs / 1000.0),
                Modifier.weight(1.3f),
                color = if (ui.totalDeltaMs > 0) HyroxColors.OverGoal else HyroxColors.Accent,
            )
        }

        val nextType = ui.nextType
        if (nextType != null) {
            Caption(
                stringResource(
                    R.string.active_next_format,
                    segmentLabel(nextType, 0, ui.nextStationKind),
                    HyroxFormat.timer(ui.nextTargetMs ?: 0),
                ),
                tracking = 0.5, maxLines = 1,
                modifier = Modifier.padding(top = 14.dp),
            )
        }

        Spacer(Modifier.weight(1f))
        Controls(
            ui = ui,
            onAdvance = vm::onAdvance,
            onPause = vm::onPause,
            onResume = vm::onResume,
            // 종료는 묻지 않고 바로 끝낸다 (iOS 와 같다). 넘어가는 것은 위의 LaunchedEffect 가 한다.
            onEnd = { vm.onEnd {} },
        )
    }
}

private fun cell(progress: BlockProgress): StripCell = when (progress) {
    BlockProgress.Ahead -> StripCell.Ahead
    BlockProgress.Behind -> StripCell.Behind
    BlockProgress.Current -> StripCell.Current
    BlockProgress.Upcoming -> StripCell.Upcoming
    BlockProgress.Neutral -> StripCell.Neutral
}

@Composable
private fun segmentLabel(type: SegmentType, ordinal: Int, station: StationKind?): String = when (type) {
    SegmentType.Run -> stringResource(DesignR.string.common_run).let { if (ordinal > 0) "$it $ordinal" else it }
    SegmentType.RoxZone -> stringResource(DesignR.string.common_rox_zone)
    SegmentType.Station -> station?.takeIf { it != StationKind.Custom }?.courseLabel
        ?: stringResource(DesignR.string.common_station)
}

@Composable
private fun Stat(caption: String, value: String, modifier: Modifier = Modifier, color: Color = HyroxColors.TextPrimary) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Caption(caption, tracking = 0.5, maxLines = 1)
        FitText(value, style = HyroxType.number(22, FontWeight.Bold), color = color, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Controls(
    ui: ActiveWorkoutUiState,
    onAdvance: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
) {
    val size = 64.dp
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(size),
    ) {
        SquareControl(
            symbol = if (ui.isPaused) "▶" else "❚❚",
            label = stringResource(if (ui.isPaused) R.string.active_resume else R.string.active_pause),
            color = HyroxColors.TextPrimary,
            onClick = { if (ui.isPaused) onResume() else onPause() },
            modifier = Modifier.size(size).testTag("active_pause"),
        )
        SlideToAdvance(
            enabled = ui.isRunning,
            label = stringResource(if (ui.isPaused) R.string.active_paused else R.string.active_slide_to_advance),
            onAdvance = onAdvance,
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("active_slide"),
        )
        SquareControl(
            symbol = "■",
            label = stringResource(R.string.active_end),
            color = HyroxColors.Destructive,
            onClick = onEnd,
            modifier = Modifier.size(size).testTag("active_end"),
        )
    }
}

@Composable
private fun SquareControl(symbol: String, label: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(shape)
            .background(HyroxColors.Surface, shape)
            .border(0.5.dp, HyroxColors.CardRim, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        Text(symbol, style = HyroxType.body(18, FontWeight.Bold), color = color)
        FitText(
            label.uppercase(),
            style = HyroxType.caption(8, 0.3, FontWeight.Bold),
            color = color,
            textAlign = TextAlign.Center,
            minScale = 0.6f,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

/**
 * 밀어서 넘기기. 손잡이를 트랙의 70% 넘게 끌어야 다음 구간으로 넘어간다 — 달리다 스친
 * 손가락으로 구간이 넘어가지 않게 한다.
 */
@Composable
private fun SlideToAdvance(enabled: Boolean, label: String, onAdvance: () -> Unit, modifier: Modifier = Modifier) {
    var trackWidthPx by remember { mutableIntStateOf(0) }
    var trackHeightPx by remember { mutableIntStateOf(0) }
    var offsetPx by remember { mutableFloatStateOf(0f) }
    val maxOffset = (trackWidthPx - trackHeightPx).coerceAtLeast(0).toFloat()
    val knobSize = with(LocalDensity.current) { trackHeightPx.toDp() }
    val capsuleShape = RoundedCornerShape(50)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .clip(capsuleShape)
            .background(HyroxColors.Surface, capsuleShape)
            .border(0.5.dp, HyroxColors.CardRim, capsuleShape)
            .onSizeChanged {
                trackWidthPx = it.width
                trackHeightPx = it.height
            },
    ) {
        FitText(
            label.uppercase(),
            style = HyroxType.wide(12, FontWeight.Bold).copy(letterSpacing = 0.4.sp),
            color = if (enabled) HyroxColors.TextSecondary else HyroxColors.TextTertiary,
            textAlign = TextAlign.Center,
            minScale = 0.55f,
            modifier = Modifier.fillMaxWidth().padding(start = knobSize + 8.dp, end = 8.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset { IntOffset(offsetPx.toInt(), 0) }
                .width(knobSize)
                .fillMaxHeight()
                .padding(4.dp)
                .clip(capsuleShape)
                .background(if (enabled) HyroxColors.Accent else HyroxColors.SurfaceElevated, capsuleShape)
                .draggable(
                    enabled = enabled,
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta -> offsetPx = (offsetPx + delta).coerceIn(0f, maxOffset) },
                    onDragStopped = {
                        if (maxOffset > 0 && offsetPx >= maxOffset * 0.7f) onAdvance()
                        offsetPx = 0f
                    },
                ),
        ) {
            Text("→", style = HyroxType.body(22, FontWeight.Bold), color = if (enabled) Color.Black else HyroxColors.TextTertiary)
        }
    }
}
