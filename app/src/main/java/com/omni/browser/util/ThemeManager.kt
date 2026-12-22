package com.omni.browser.util

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import com.omni.browser.R
import com.omni.browser.data.SettingsRepository

/**
 * Theme + accent handling. Every screen extends [com.omni.browser.BaseActivity]
 * so the chosen accent (and the light/dark mode) is applied consistently.
 */
object ThemeManager {

    data class Accent(val id: String, val label: String, val color: Int, val styleRes: Int)

    val ACCENTS = listOf(
        Accent("indigo", "Indigo", 0xFF3D5AFE.toInt(), R.style.Theme_Omni_Indigo),
        Accent("teal", "Teal", 0xFF00BFA5.toInt(), R.style.Theme_Omni_Teal),
        Accent("purple", "Violet", 0xFF8E24AA.toInt(), R.style.Theme_Omni_Purple),
        Accent("orange", "Sunset", 0xFFF57C00.toInt(), R.style.Theme_Omni_Orange)
    )

    val HOMEPAGE_GRADIENTS = listOf(
        "aurora" to "Aurora",
        "ocean" to "Ocean",
        "sunset" to "Sunset",
        "midnight" to "Midnight",
        "mint" to "Mint",
        "graphite" to "Graphite"
    )

    fun accent(): Accent = ACCENTS.firstOrNull { it.id == SettingsRepository.accentId } ?: ACCENTS[0]

    fun accentColor(): Int = accent().color

    fun applyNightMode() {
        val mode = when (SettingsRepository.themeMode) {
            1 -> AppCompatDelegate.MODE_NIGHT_NO
            2 -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    fun applyTheme(activity: Activity) {
        activity.setTheme(accent().styleRes)
    }

    fun isNight(): Boolean {
        val mode = SettingsRepository.themeMode
        if (mode == 1) return false
        if (mode == 2) return true
        return (activityNightFallback())
    }

    private fun activityNightFallback(): Boolean {
        val uiMode = android.content.res.Resources.getSystem().configuration.uiMode
        return (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    /** Gradient stop colours for the homepage backgrounds. */
    fun gradientFor(key: String): Pair<Int, Int> = when (key) {
        "ocean" -> 0xFF0B1E3A.toInt() to 0xFF0F6E8C.toInt()
        "sunset" -> 0xFF3B1053.toInt() to 0xFFE05A3A.toInt()
        "midnight" -> 0xFF07090F.toInt() to 0xFF1B2440.toInt()
        "mint" -> 0xFF06251F.toInt() to 0xFF1E7F63.toInt()
        "graphite" -> 0xFF15171C.toInt() to 0xFF3A3F4B.toInt()
        else -> 0xFF121A33.toInt() to 0xFF0C3B36.toInt()
    }
}
