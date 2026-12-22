package com.omni.browser.util

import java.net.URLEncoder

/** Small helper that builds the translation URLs the UI opens. */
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
        LANGUAGES.firstOrNull { it.first == code }?.second ?: code

    fun pageUrl(url: String, target: String): String {
        if (url.isBlank() || !url.startsWith("http")) return url
        if (url.contains("translate.goog")) return url
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "https://translate.google.com/translate?sl=auto&tl=$target&u=$encoded"
    }

    fun textUrl(text: String, target: String): String {
        val encoded = URLEncoder.encode(text, "UTF-8")
        return "https://translate.google.com/?sl=auto&tl=$target&text=$encoded&op=translate"
    }

    /** Lens reads the text inside an image; the result opens in the browser. */
    fun imageUrl(imageUrl: String): String {
        val encoded = URLEncoder.encode(imageUrl, "UTF-8")
        return "https://lens.google.com/uploadbyurl?url=$encoded"
    }

    fun dictionaryUrl(word: String, target: String): String {
        val encoded = URLEncoder.encode(word, "UTF-8")
        return "https://www.google.com/search?q=define+$encoded&hl=$target"
    }
}
