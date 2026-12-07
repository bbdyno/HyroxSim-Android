package com.bbdyno.hyroxsim.core.design

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 4 selectable APEX CARBON Pro accent themes persisted in SharedPreferences
 * and synced to Wear OS.
 */
enum class HyroxProTheme(
    val id: String,
    val displayName: String,
    val accent: Color,
    val accentArgb: Long,
) {
    ApexVolt(
        id = "apexVolt",
        displayName = "Apex Volt",
        accent = Color(0xFFFFE01B),
        accentArgb = 0xFFFFE01BL,
    ),
    KintexCyan(
        id = "kintexCyan",
        displayName = "Kintex Cyan",
        accent = Color(0xFF38BDF8),
        accentArgb = 0xFF38BDF8L,
    ),
    PodiumEmerald(
        id = "podiumEmerald",
        displayName = "Podium Emerald",
        accent = Color(0xFF34D399),
        accentArgb = 0xFF34D399L,
    ),
    NitroFlame(
        id = "nitroFlame",
        displayName = "Nitro Flame",
        accent = Color(0xFFFF6B2C),
        accentArgb = 0xFFFF6B2CL,
    );

    companion object {
        fun fromId(id: String?): HyroxProTheme =
            entries.firstOrNull { it.id == id } ?: ApexVolt
    }
}

object HyroxThemeStore {
    private const val PREFS_NAME = "hyrox_theme_prefs"
    private const val KEY_THEME_ID = "pro_theme_id"

    private val _theme = MutableStateFlow(HyroxProTheme.ApexVolt)
    val themeFlow: StateFlow<HyroxProTheme> = _theme.asStateFlow()

    val currentTheme: HyroxProTheme get() = _theme.value

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val saved = HyroxProTheme.fromId(prefs.getString(KEY_THEME_ID, null))
            _theme.value = saved
            HyroxColors.applyTheme(saved)
            initialized = true
        }
    }

    fun selectTheme(context: Context, theme: HyroxProTheme) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME_ID, theme.id).apply()
        _theme.value = theme
        HyroxColors.applyTheme(theme)
        initialized = true
    }
}
