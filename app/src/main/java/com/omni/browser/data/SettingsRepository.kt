package com.omni.browser.data

import org.json.JSONObject

/** App wide preferences. Kept in a single small JSON file. */
object SettingsRepository {

    private const val FILE = "settings.json"

    var searchEngineId: String = "duckduckgo"
    var homepage: String = ""
    var adBlockEnabled: Boolean = true
    var cosmeticFilterEnabled: Boolean = true
    var desktopMode: Boolean = false
    var autoBackup: Boolean = true
    var lastBackupAt: Long = 0L
    var javascriptEnabled: Boolean = true
    var thirdPartyCookies: Boolean = true

    private var loaded = false

    private val lock = Any()

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val o = JSONObject(raw)
            searchEngineId = o.optString("searchEngineId", searchEngineId)
            homepage = o.optString("homepage", homepage)
            adBlockEnabled = o.optBoolean("adBlockEnabled", adBlockEnabled)
            cosmeticFilterEnabled = o.optBoolean("cosmeticFilterEnabled", cosmeticFilterEnabled)
            desktopMode = o.optBoolean("desktopMode", desktopMode)
            autoBackup = o.optBoolean("autoBackup", autoBackup)
            lastBackupAt = o.optLong("lastBackupAt", lastBackupAt)
            javascriptEnabled = o.optBoolean("javascriptEnabled", javascriptEnabled)
            thirdPartyCookies = o.optBoolean("thirdPartyCookies", thirdPartyCookies)
        } catch (t: Throwable) {
            // Corrupt settings should never crash the browser.
        }
    }

    fun reload() {
        loaded = false
        load()
    }

    fun save() {
        synchronized(lock) {
            val o = JSONObject().apply {
                put("searchEngineId", searchEngineId)
                put("homepage", homepage)
                put("adBlockEnabled", adBlockEnabled)
                put("cosmeticFilterEnabled", cosmeticFilterEnabled)
                put("desktopMode", desktopMode)
                put("autoBackup", autoBackup)
                put("lastBackupAt", lastBackupAt)
                put("javascriptEnabled", javascriptEnabled)
                put("thirdPartyCookies", thirdPartyCookies)
            }
            Store.write(FILE, o.toString(2))
        }
    }

    fun searchEngine(): SearchEngine =
        SearchEngine.ALL.firstOrNull { it.id == searchEngineId } ?: SearchEngine.ALL[0]

    fun startUrl(): String {
        if (homepage.isNotBlank()) return homepage
        return SearchEngine.START_PAGE
    }
}

/** A search engine definition used by the address bar and the start page. */
data class SearchEngine(
    val id: String,
    val label: String,
    val searchBase: String,
    val queryParam: String,
    val suggestUrl: String = ""
) {
    fun searchUrl(query: String): String {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        return "$searchBase?$queryParam=$q"
    }

    companion object {
        const val START_PAGE = "omni://start"

        val ALL = listOf(
            SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/", "q"),
            SearchEngine("google", "Google", "https://www.google.com/search", "q"),
            SearchEngine("bing", "Bing", "https://www.bing.com/search", "q"),
            SearchEngine("brave", "Brave Search", "https://search.brave.com/search", "q"),
            SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search", "query"),
            SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search", "q")
        )
    }
}
