package com.bbdyno.hyroxsim.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 1dp 구분선. 카드·그림자 대신 이것으로 면을 나눈다. */
@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = HyroxColors.Hairline) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** 대문자 + 자간 캡션. */
@Composable
fun Caption(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = HyroxColors.TextSecondary,
    size: Int = 10,
    tracking: Double = 1.5,
    wide: Boolean = false,
    maxLines: Int = 2,
    textAlign: TextAlign? = null,
) {
    val style = if (wide) HyroxType.wide(size, FontWeight.ExtraBold).copy(letterSpacing = tracking.sp)
    else HyroxType.caption(size, tracking)
    Text(
        text.uppercase(),
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** 섹션 머리 캡션 (위 28, 아래 10 여백). */
@Composable
fun SectionCaption(text: String, modifier: Modifier = Modifier, color: Color = HyroxColors.TextSecondary) {
    Caption(text, color = color, modifier = modifier.padding(top = 28.dp, bottom = 10.dp))
}

/**
 * 한 줄에 반드시 들어가야 하는 글자. 폭에 안 맞으면 맞을 때까지 글자 크기를 줄인다 —
 * 큰 숫자와 넓은 제목이 좁은 화면이나 긴 번역에서 잘리지 않게 한다.
 */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = HyroxColors.TextPrimary,
    minScale: Float = 0.45f,
    textAlign: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxWidthPx = constraints.maxWidth
        val fitted = remember(text, style, maxWidthPx) {
            if (maxWidthPx == Int.MAX_VALUE || maxWidthPx <= 0) return@remember style
            var scale = 1f
            var candidate = style
            while (scale > minScale) {
                candidate = style.copy(
                    fontSize = style.fontSize * scale,
                    lineHeight = if (style.lineHeight.isSp) style.lineHeight * scale else style.lineHeight,
                )
                val width = measurer.measure(text, candidate, maxLines = 1, softWrap = false).size.width
                if (width <= maxWidthPx) break
                scale -= 0.04f
            }
            candidate
        }
        Text(
            text,
            style = fitted,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = textAlign,
            modifier = if (textAlign == TextAlign.Start) Modifier else Modifier.fillMaxWidth(),
        )
    }
}

/** 골드 채움 버튼. 화면의 주 동작 하나에만 쓴다. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 54.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .background(if (enabled) HyroxColors.Accent else HyroxColors.SurfaceElevated)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        FitText(
            text.uppercase(),
            style = HyroxType.wide(16, FontWeight.ExtraBold).copy(letterSpacing = 1.5.sp),
            color = if (enabled) Color.Black else HyroxColors.TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 테두리만 있는 보조 버튼. */
@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = HyroxColors.TextPrimary,
    height: Dp = 48.dp,
    enabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .border(1.dp, if (enabled) color.copy(alpha = 0.55f) else HyroxColors.Hairline)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        FitText(
            text.uppercase(),
            style = HyroxType.wide(13, FontWeight.ExtraBold).copy(letterSpacing = 1.2.sp),
            color = if (enabled) color else HyroxColors.TextTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 글자만 있는 작은 동작 (복원, 약관 등). */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = HyroxColors.TextSecondary,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        Text(text.uppercase(), style = HyroxType.caption(11, 1.2), color = color, maxLines = 1)
    }
}

/**
 * 헤어라인으로 나뉘는 목록 줄. 제목은 대문자, 오른쪽에 값이나 화살표.
 * 줄 아래 헤어라인까지 포함한다.
 */
@Composable
fun LinkRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueColor: Color = HyroxColors.TextSecondary,
    titleColor: Color = HyroxColors.TextPrimary,
    showArrow: Boolean = true,
    uppercaseTitle: Boolean = true,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .heightIn(min = if (subtitle == null) 50.dp else 58.dp)
                .padding(vertical = 10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (uppercaseTitle) title.uppercase() else title,
                    style = HyroxType.body(13, FontWeight.Bold),
                    color = titleColor,
                )
                if (subtitle != null) {
                    Text(subtitle, style = HyroxType.body(11, FontWeight.Medium), color = HyroxColors.TextSecondary)
                }
            }
            if (value != null) {
                Text(value, style = HyroxType.number(13, FontWeight.Bold), color = valueColor, maxLines = 1)
            }
            trailing?.invoke(this)
            if (showArrow && onClick != null) {
                Text("→", style = HyroxType.body(15, FontWeight.Bold), color = HyroxColors.TextSecondary)
            }
        }
        Hairline()
    }
}

/** 화면 상단 줄: 뒤로 + 넓은 서체 제목 + 오른쪽 동작. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    closeStyle: Boolean = false,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        if (onBack != null) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .size(width = 44.dp, height = 48.dp)
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = backLabel },
            ) {
                Text(
                    if (closeStyle) "✕" else "←",
                    style = HyroxType.body(20, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                )
            }
        }
        FitText(
            title.uppercase(),
            style = HyroxType.wide(15, FontWeight.ExtraBold).copy(letterSpacing = 2.sp),
            modifier = Modifier.weight(1f),
            minScale = 0.6f,
        )
        actions?.invoke(this)
    }
}

/**
 * 표준 화면 틀: 블랙 배경, 상단 줄, 세로 스크롤 본문, (있으면) 아래 고정 영역.
 * 시스템 바 영역을 스스로 피한다.
 */
@Composable
fun HyroxScreen(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    closeStyle: Boolean = false,
    scrollable: Boolean = true,
    actions: (@Composable RowScope.() -> Unit)? = null,
    bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = HyroxSpacing.screen),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(HyroxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        ScreenHeader(
            title, onBack = onBack, backLabel = backLabel, closeStyle = closeStyle, actions = actions,
            modifier = Modifier.padding(horizontal = HyroxSpacing.screen),
        )
        Hairline()
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(contentPadding),
            content = content,
        )
        if (bottomBar != null) {
            Hairline()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = HyroxSpacing.screen, vertical = 12.dp),
                content = bottomBar,
            )
        }
    }
}

/** 띠의 한 칸 상태. */
enum class StripCell(val color: Color) {
    Ahead(HyroxColors.Accent),
    Behind(HyroxColors.OverGoal),
    Current(Color.White),
    Upcoming(HyroxColors.StripUpcoming),
    Neutral(HyroxColors.StripNeutral),
}

/**
 * 레이스 전체를 한 줄로 보여 주는 구간 띠. 런 블록과 스테이션이 번갈아 한 칸씩.
 * 칸 색으로 목표 대비 앞섬/뒤짐, 현재 위치, 남은 구간을 표시한다.
 */
@Composable
fun SegmentStrip(cells: List<StripCell>, modifier: Modifier = Modifier, cellHeight: Dp = 10.dp) {
    val gapPx = with(LocalDensity.current) { 2.dp.toPx() }
    Canvas(modifier.fillMaxWidth().height(cellHeight)) {
        if (cells.isEmpty()) return@Canvas
        val count = cells.size
        val width = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(1f)
        cells.forEachIndexed { index, cell ->
            drawRect(cell.color, topLeft = Offset(index * (width + gapPx), 0f), size = Size(width, size.height))
        }
    }
}

/** 각진 선택 칩 묶음 (세그먼트 컨트롤 대용). 한 줄을 같은 폭으로 나눈다. */
@Composable
fun <T> SquareSegmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().border(1.dp, HyroxColors.Hairline)) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .background(if (isSelected) HyroxColors.Accent else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(option) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                FitText(
                    label(option).uppercase(),
                    style = HyroxType.caption(11, 1.0, FontWeight.ExtraBold),
                    color = if (isSelected) Color.Black else HyroxColors.TextSecondary,
                    textAlign = TextAlign.Center,
                    minScale = 0.6f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 각진 ON/OFF 토글. */
@Composable
fun SquareToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 56.dp, height = 30.dp)
            .background(if (checked) HyroxColors.Accent else Color.Transparent)
            .border(1.dp, if (checked) HyroxColors.Accent else HyroxColors.TextTertiary)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) },
    ) {
        Text(
            if (checked) "ON" else "OFF",
            style = HyroxType.caption(11, 1.0, FontWeight.ExtraBold),
            color = if (checked) Color.Black else HyroxColors.TextSecondary,
        )
    }
}

/** 밑줄만 있는 입력 칸. */
@Composable
fun UnderlineField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    textAlign: TextAlign = TextAlign.Start,
    style: TextStyle = HyroxType.body(16, FontWeight.SemiBold),
    isError: Boolean = false,
) {
    Column(modifier) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = style.copy(color = HyroxColors.TextPrimary, textAlign = textAlign),
            cursorBrush = SolidColor(HyroxColors.Accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            decorationBox = { inner ->
                Box(
                    contentAlignment = if (textAlign == TextAlign.End) Alignment.CenterEnd else Alignment.CenterStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                ) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = style, color = HyroxColors.TextTertiary, maxLines = 1)
                    }
                    inner()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Hairline(color = if (isError) HyroxColors.OverGoal else HyroxColors.Hairline)
    }
}

@Composable
fun VSpace(height: Dp) = Spacer(Modifier.height(height))

@Composable
fun HSpace(width: Dp) = Spacer(Modifier.width(width))
