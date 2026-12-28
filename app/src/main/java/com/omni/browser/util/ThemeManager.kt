package com.omni.browser.util

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import androidx.appcompat.app.AppCompatDelegate
import com.omni.browser.R
import com.omni.browser.data.SettingsRepository

/**
 * Theme + accent handling, styled after Cyberpunk 2077: a black city, neon
 * yellow, cyan and magenta, monospaced labels and thin glowing borders.
 *
 * Every screen extends [com.omni.browser.BaseActivity] so the accent is applied
 * before the layout is built, and the colour helpers below are the single place
 * where the palette lives. When the cyberpunk theme is on the app is always dark,
 * whatever the system is doing.
 */
object ThemeManager {

    // ------------------------------------------------------------ the palette
    // 25.0: a deeper night city: the black is blacker, so the neon reads harder
    const val INK = 0xFF040409.toInt()
    const val CHROME = 0xFF08080E.toInt()
    const val PANEL = 0xFF0F0F17.toInt()
    const val ELEVATED = 0xFF16161F.toInt()
    const val OUTLINE = 0xFF2C2C3A.toInt()
    const val TEXT = 0xFFF3F3F8.toInt()
    const val MUTED = 0xFF9AA0B4.toInt()

    const val YELLOW = 0xFFFCEE0A.toInt()
    const val CYAN = 0xFF00F0FF.toInt()
    const val MAGENTA = 0xFFFF2A6D.toInt()
    const val PURPLE = 0xFFB14CFF.toInt()
    const val LIME = 0xFFB6FF3C.toInt()

    data class Accent(val id: String, val label: String, val color: Int, val styleRes: Int)

    val ACCENTS = listOf(
        Accent("cyberyellow", "Neon yellow", YELLOW, R.style.Theme_Omni_CyberYellow),
        Accent("cybercyan", "Neon cyan", CYAN, R.style.Theme_Omni_CyberCyan),
        Accent("cybermagenta", "Neon magenta", MAGENTA, R.style.Theme_Omni_CyberMagenta),
        Accent("cyberpurple", "Neon purple", PURPLE, R.style.Theme_Omni_CyberPurple),
        Accent("cyberlime", "Neon lime", LIME, R.style.Theme_Omni_CyberLime)
    )

    /** Settings saved by 3.0 and earlier keep working, mapped to neon. */
    private val LEGACY = mapOf(
        "indigo" to "cybercyan",
        "teal" to "cyberlime",
        "purple" to "cyberpurple",
        "orange" to "cyberyellow"
    )

    val HOMEPAGE_GRADIENTS = listOf(
        "nightcity" to "Night City",
        "arasaka" to "Arasaka",
        "netrunner" to "Netrunner",
        "toxic" to "Toxic",
        "aurora" to "Aurora",
        "midnight" to "Midnight"
    )

    fun cyberpunk(): Boolean = SettingsRepository.cyberpunkTheme

    fun accent(): Accent {
        val stored = SettingsRepository.accentId
        val resolved = LEGACY[stored] ?: stored
        return ACCENTS.firstOrNull { it.id == resolved } ?: ACCENTS[0]
    }

    fun accentColor(): Int = accent().color

    /** The second neon colour, used for gradients and highlights. */
    fun accentAlt(): Int = when (accent().id) {
        "cybercyan" -> MAGENTA
        "cybermagenta" -> CYAN
        "cyberpurple" -> CYAN
        "cyberlime" -> YELLOW
        else -> CYAN
    }

    fun applyNightMode() {
        if (cyberpunk()) {
            if (AppCompatDelegate.getDefaultNightMode() != AppCompatDelegate.MODE_NIGHT_YES) {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
            return
        }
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

    /**
     * True when dark surfaces should be used. The cyberpunk theme is always dark,
     * so every screen that asks for `isNight()` turns neon-on-black at once.
     */
    fun isNight(): Boolean {
        if (cyberpunk()) return true
        val mode = SettingsRepository.themeMode
        if (mode == 1) return false
        if (mode == 2) return true
        return activityNightFallback()
    }

    private fun activityNightFallback(): Boolean {
        val uiMode = android.content.res.Resources.getSystem().configuration.uiMode
        return (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    // --------------------------------------------------------- surface colours
    fun background(): Int = if (isNight()) INK else 0xFFF5F6FA.toInt()
    fun chrome(): Int = if (isNight()) CHROME else 0xFFF1F3F7.toInt()
    fun panel(): Int = if (isNight()) PANEL else 0xFFFFFFFF.toInt()
    fun elevated(): Int = if (isNight()) ELEVATED else 0xFFF7F8FB.toInt()
    fun outline(): Int = if (isNight()) OUTLINE else 0xFFE2E4EC.toInt()
    fun text(): Int = if (isNight()) TEXT else 0xFF16181D.toInt()
    fun muted(): Int = if (isNight()) MUTED else 0xFF6B7280.toInt()

    /** A translucent version of a colour, for glows and fills. */
    fun alpha(color: Int, percent: Int): Int {
        val value = (percent.coerceIn(0, 100) * 255 / 100)
        return android.graphics.Color.argb(
            value,
            android.graphics.Color.red(color),
            android.graphics.Color.green(color),
            android.graphics.Color.blue(color)
        )
    }

    /** Shape with the neon hairline border used by cards, chips and panels. */
    fun neonCard(
        fill: Int = panel(),
        border: Int = accentColor(),
        borderPercent: Int = 35,
        radius: Float = 14f
    ): GradientDrawable = Ui.newShape(radius).apply {
        setColor(fill)
        setStroke(2, alpha(border, borderPercent))
    }

    /** Shape with no border - for quiet surfaces. */
    fun softCard(fill: Int = panel(), radius: Float = 14f): GradientDrawable =
        Ui.newShape(radius).apply {
            setColor(fill)
        }

    fun headingTypeface(): Typeface = Typeface.MONOSPACE

    /**
     * Applies the monospaced, wide-tracked headline look to a text view. In the cyberpunk theme the
     * headline also gets a neon glow in the accent colour (25.0).
     */
    fun brand(view: android.widget.TextView, letterSpacing: Float = 0.08f) {
        view.typeface = Typeface.MONOSPACE
        try {
            view.letterSpacing = letterSpacing
        } catch (t: Throwable) {
            // letter spacing is cosmetic on old platforms
        }
        view.setTextColor(accentColor())
        if (cyberpunk()) {
            view.setShadowLayer(12f, 0f, 0f, alpha(accentColor(), 70))
        }
    }

    /** Gradient stop colours for the homepage backgrounds. */
    fun gradientFor(key: String): Pair<Int, Int> = when (key) {
        "arasaka" -> 0xFF12060A.toInt() to 0xFF3A0A18.toInt()
        "netrunner" -> 0xFF050A14.toInt() to 0xFF062B3C.toInt()
        "toxic" -> 0xFF0A1204.toInt() to 0xFF1F3A05.toInt()
        "aurora" -> 0xFF0A0F1E.toInt() to 0xFF10303A.toInt()
        "midnight" -> 0xFF07070B.toInt() to 0xFF14142A.toInt()
        else -> 0xFF07070B.toInt() to 0xFF1A1A0A.toInt()
    }
}
