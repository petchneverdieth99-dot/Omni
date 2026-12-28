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
        LANGUAGES.firstOrNull { it.first == code }?.second ?: OfflineTranslation.nameOf(code)

    /**
     * Page translation that actually works inside a WebView.
     *
     * `translate.google.com/translate?u=...` is the old redirector: it needs a
     * desktop cookie jar and now answers with the "unusual traffic" captcha.
     * The proxy host Google itself uses for translated pages
     * (`example-com.translate.goog/path`) serves the already translated HTML,
     * so it renders normally here.
     */
    fun pageUrl(url: String, target: String): String {
        if (url.isBlank() || !url.startsWith("http")) return url
        if (url.contains("translate.goog")) return url
        return try {
            val uri = java.net.URI(url)
            val host = uri.host
            if (host.isNullOrBlank()) return legacyPageUrl(url, target)
            val proxyHost = host.replace("-", "--").replace(".", "-") + ".translate.goog"
            val path = uri.rawPath?.takeIf { it.isNotBlank() } ?: "/"
            val query = uri.rawQuery
            val builder = StringBuilder("https://").append(proxyHost).append(path)
            if (!query.isNullOrBlank()) {
                builder.append('?').append(query).append('&')
            } else {
                builder.append('?')
            }
            builder.append("_x_tr_sl=auto&_x_tr_tl=").append(target)
            builder.append("&_x_tr_hl=").append(target)
            builder.toString()
        } catch (t: Throwable) {
            legacyPageUrl(url, target)
        }
    }

    /** Kept for pages whose host cannot be parsed into a proxy domain. */
    fun legacyPageUrl(url: String, target: String): String {
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "https://translate.google.com/translate?sl=auto&tl=$target&u=$encoded"
    }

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

    fun textUrl(text: String, target: String, source: String = ""): String {
        val encoded = URLEncoder.encode(text, "UTF-8")
        val from = if (source.isBlank()) "auto" else googleCode(source)
        return "https://translate.google.com/?sl=$from&tl=${googleCode(target)}&text=$encoded&op=translate"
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
