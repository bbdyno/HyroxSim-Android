package com.bbdyno.hyroxsim.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * APEX CARBON design tokens + reactive 4-theme Pro Accent engine.
 */
object HyroxColors {
    val Background = Color(0xFF090A0F)
    val Surface = Color(0xFF131620)
    val SurfaceElevated = Color(0xFF1B1F2E)
    val CardRim = Color.White.copy(alpha = 0.07f)

    internal var activeThemeState by mutableStateOf(HyroxProTheme.ApexVolt)

    val Accent: Color get() = activeThemeState.accent
    val AccentDim: Color get() = Accent.copy(alpha = 0.28f)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF94A3B8)
    val TextTertiary = Color(0xFF64748B)

    /** Multi-accent category tokens. */
    val Run = Color(0xFF38BDF8)
    val VoltGold = Color(0xFFFFE01B)
    val RoxZone = Color(0xFFFB923C)
    val Official = Color(0xFF34D399)
    val Station = VoltGold

    /** Over-goal delta & warning tint. */
    val OverGoal = Color(0xFFFB923C)
    val Destructive = Color(0xFFFF453A)

    val Track = Color(0xFF1E2230)
    val Hairline = Color.White.copy(alpha = 0.07f)

    val StripUpcoming = Color(0xFF262B3D)
    val StripNeutral = Color(0xFF64748B)

    fun applyTheme(theme: HyroxProTheme) {
        activeThemeState = theme
    }
}

val LocalHyroxProTheme = staticCompositionLocalOf { HyroxProTheme.ApexVolt }

object HyroxSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp

    /** Screen horizontal inset. */
    val screen = 20.dp
    val cardRadius = 22.dp
}

object HyroxType {

    fun wide(size: Int, weight: FontWeight = FontWeight.Bold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        textGeometricTransform = TextGeometricTransform(scaleX = 1.08f),
        letterSpacing = 0.2.sp,
    )

    fun caption(size: Int = 10, tracking: Double = 1.4, weight: FontWeight = FontWeight.Bold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        letterSpacing = tracking.sp,
    )

    fun number(size: Int, weight: FontWeight = FontWeight.ExtraBold) = TextStyle(
        fontSize = size.sp,
        fontWeight = weight,
        fontFeatureSettings = "tnum",
    )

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

private val ApexShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun HyroxTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        HyroxThemeStore.init(context)
    }
    val theme by HyroxThemeStore.themeFlow.collectAsState()
    LaunchedEffect(theme) {
        HyroxColors.applyTheme(theme)
    }
    val colorScheme = darkColorScheme(
        primary = theme.accent,
        onPrimary = Color.Black,
        secondary = HyroxColors.Run,
        tertiary = HyroxColors.Official,
        background = HyroxColors.Background,
        onBackground = HyroxColors.TextPrimary,
        surface = HyroxColors.Surface,
        onSurface = HyroxColors.TextPrimary,
        surfaceVariant = HyroxColors.SurfaceElevated,
        onSurfaceVariant = HyroxColors.TextSecondary,
        outline = HyroxColors.CardRim,
        error = HyroxColors.Destructive,
    )
    CompositionLocalProvider(LocalHyroxProTheme provides theme) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = ApexShapes,
            content = content,
        )
    }
}
