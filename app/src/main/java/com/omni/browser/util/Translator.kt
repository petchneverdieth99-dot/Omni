package com.omni.browser.util

/** Language names and codes for the translate button. */
object Translator {

    val LANGUAGES = listOf(
        "th" to "Thai",
        "en" to "English",
        "ja" to "Japanese",
        "zh-CN" to "Chinese (simplified)",
        "ko" to "Korean",
        "vi" to "Vietnamese",
        "id" to "Indonesian",
        "ms" to "Malay",
        "hi" to "Hindi",
        "es" to "Spanish",
        "fr" to "French",
        "de" to "German",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "ar" to "Arabic"
    )

    fun labelFor(code: String): String =
        LANGUAGES.firstOrNull { it.first == code }?.second ?: OfflineTranslation.nameOf(code)

    /**
     * 25.0: the code Google's endpoints take for one of the on-device codes (the Chinese variants
     * are written differently).
     */
    fun googleCode(code: String): String = when (code) {
        "zh-Hant", "zh-TW", "zh-HK" -> "zh-TW"
        "zh", "zh-Hans", "zh-CN" -> "zh-CN"
        "fil" -> "tl"
        else -> code
    }

    /** 25.0: the name shown for the source language: "Auto detect" when it is left to the page. */
    fun sourceLabel(code: String): String = if (code.isBlank()) "Auto detect" else labelFor(code)
}
