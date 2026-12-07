package com.bbdyno.hyroxsim.wear

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

val WearAthleticCondensedFontFamily: FontFamily = FontFamily(
    Typeface.create("sans-serif-condensed", Typeface.BOLD),
)

object WearColors {
    val Background = Color(0xFF090A0F)
    val Card = Color(0xFF141824)
    val CardRim = Color.White.copy(alpha = 0.08f)
    val Run = Color(0xFF38BDF8)
    val RoxZone = Color(0xFFFB923C)
    val Station = Color(0xFFFFE01B)
    val Official = Color(0xFF34D399)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF94A3B8)
    val Destructive = Color(0xFFFF453A)

    fun accentForTheme(themeId: String): Color = when (themeId) {
        "kintexCyan" -> Color(0xFF38BDF8)
        "podiumEmerald" -> Color(0xFF34D399)
        "nitroFlame" -> Color(0xFFFF6B2C)
        else -> Color(0xFFFFE01B)
    }
}

@Composable
fun WearHyroxTheme(
    themeId: String,
    content: @Composable () -> Unit,
) {
    val accent = WearColors.accentForTheme(themeId)
    MaterialTheme(
        colors = Colors(
            primary = accent,
            primaryVariant = accent,
            secondary = WearColors.Run,
            secondaryVariant = WearColors.Official,
            background = WearColors.Background,
            surface = WearColors.Card,
            error = WearColors.Destructive,
            onPrimary = Color.Black,
            onSecondary = Color.Black,
            onBackground = WearColors.TextPrimary,
            onSurface = WearColors.TextPrimary,
            onSurfaceVariant = WearColors.TextSecondary,
            onError = Color.White,
        ),
        content = content,
    )
}
