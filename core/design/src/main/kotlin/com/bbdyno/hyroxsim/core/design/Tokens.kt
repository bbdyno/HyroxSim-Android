package com.bbdyno.hyroxsim.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * iOS `DesignTokens.swift` 와 같은 값. 블랙 배경 + 골드 액센트, 각진 면과 헤어라인.
 * 화면에서 색을 직접 적지 않고 여기서 가져다 쓴다.
 */
object HyroxColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF141414)
    val SurfaceElevated = Color(0xFF1F1F1F)

    val Accent = Color(0xFFFFD700)
    val AccentDim = Color(0x4DFFD700)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8C8C8C)
    val TextTertiary = Color(0xFF595959)

    /** 세그먼트 종류 색. 작은 라벨에만 쓴다 — 운동 중 배경은 항상 블랙. */
    val Run = Color(0xFF4D99FF)
    val RoxZone = Color(0xFFFF9933)
    val Station = Accent

    /** 목표보다 뒤질 때. 앞설 때는 [Accent]. */
    val OverGoal = Color(0xFFFF7A33)
    val Destructive = Color(0xFFFF3B30)

    val Track = Color(0xFF242424)
    val Hairline = Color(0xFF292929)

    val StripUpcoming = Color(0xFF333333)
    val StripNeutral = Color(0xFF737373)
}

object HyroxSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp

    /** 화면 좌우 여백. */
    val screen = 24.dp
}

object HyroxType {

    /**
     * 제목·캡션용 넓은 서체. iOS 의 expanded 폭 시스템 서체에 해당한다. 안드로이드에는 폭 축이
     * 있는 시스템 서체가 없어서 가로 배율로 넓힌다 (글자 측정에도 반영된다).
     */
    fun wide(size: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        textGeometricTransform = TextGeometricTransform(scaleX = 1.14f),
        letterSpacing = 0.2.sp,
    )

    /** 대문자 캡션. 자간을 넓힌다. */
    fun caption(size: Int = 10, tracking: Double = 1.5, weight: FontWeight = FontWeight.Bold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
    )

    /** 표 안의 숫자. 자릿수가 바뀌어도 폭이 흔들리지 않게 고정폭 숫자를 쓴다. */
    fun number(size: Int, weight: FontWeight = FontWeight.ExtraBold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        fontFeatureSettings = "tnum",
    )

    /** 화면의 주인공 숫자: 기울어진 가장 굵은 숫자. */
    fun bigNumber(size: Int) = TextStyle(
        fontSize = size.sp,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic,
        fontFamily = FontFamily.SansSerif,
        fontFeatureSettings = "tnum",
        letterSpacing = (-1).sp,
    )

    fun body(size: Int = 13, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        lineHeight = (size * 1.4).sp,
    )
}

private val HyroxDarkColorScheme = darkColorScheme(
    primary = HyroxColors.Accent,
    onPrimary = Color.Black,
    secondary = HyroxColors.Accent,
    background = HyroxColors.Background,
    onBackground = HyroxColors.TextPrimary,
    surface = HyroxColors.Background,
    onSurface = HyroxColors.TextPrimary,
    surfaceVariant = HyroxColors.Surface,
    onSurfaceVariant = HyroxColors.TextSecondary,
    outline = HyroxColors.Hairline,
    error = HyroxColors.Destructive,
)

/** 둥근 모서리를 쓰지 않는다. */
private val SquareShapes = RoundedCornerShape(0.dp).let { Shapes(it, it, it, it, it) }

/** 항상 다크 — iOS 의 `overrideUserInterfaceStyle = .dark` 와 같다. */
@Composable
fun HyroxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = HyroxDarkColorScheme, shapes = SquareShapes, content = content)
}
