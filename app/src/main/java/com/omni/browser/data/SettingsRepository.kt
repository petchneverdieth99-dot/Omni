package com.omni.browser.data

import org.json.JSONObject

/** App wide preferences. Kept in a single small JSON file. */
object SettingsRepository {

    private const val FILE = "settings.json"

    // Search & browsing
    var searchEngineId: String = "duckduckgo"
    var homepage: String = ""
    var adBlockEnabled: Boolean = true
    var cosmeticFilterEnabled: Boolean = true
    var desktopMode: Boolean = false
    var capitalizeWords: Boolean = false   // 9.0: capitalise the first letter of every word
    var javascriptEnabled: Boolean = true
    var thirdPartyCookies: Boolean = true
    var autoBackup: Boolean = true
    var lastBackupAt: Long = 0L

    // Appearance
    var themeMode: Int = 2                 // 0 = follow system, 1 = light, 2 = dark
    var accentId: String = "cyberyellow"   // neon yellow / cyan / magenta / purple / lime
    var cyberpunkTheme: Boolean = true     // Cyberpunk 2077 look: black city + neon
    var homeBackgroundType: String = "gradient"  // gradient, color, image
    var homeBackgroundValue: String = "nightcity"
    var homeBackgroundImage: String = ""
    var homeBackgroundDim: Int = 25
    var homeShowSearch: Boolean = true

    // Tools
    var remoteSuggestions: Boolean = false  // typed text goes to the search engine only when switched on
    var feedPaging: Boolean = false        // 11.0: infinite feeds shown 20 at a time, when switched on
    var autoTranslatePages: Boolean = false
    var translateTarget: String = "th"
    var bookmarkBarVisible: Boolean = false

    // 5.0
    var backupFolderUri: String = ""       // SAF tree the user picked for backups
    var backupFolderLabel: String = ""

    // 4.0
    var sleepBackgroundTabs: Boolean = true
    var blockHijackRedirects: Boolean = true
    var blockPopups: Boolean = true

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
            capitalizeWords = o.optBoolean("capitalizeWords", capitalizeWords)
            feedPaging = o.optBoolean("feedPaging", feedPaging)
            javascriptEnabled = o.optBoolean("javascriptEnabled", javascriptEnabled)
            thirdPartyCookies = o.optBoolean("thirdPartyCookies", thirdPartyCookies)
            autoBackup = o.optBoolean("autoBackup", autoBackup)
            lastBackupAt = o.optLong("lastBackupAt", lastBackupAt)
            themeMode = o.optInt("themeMode", themeMode)
            accentId = o.optString("accentId", accentId)
            cyberpunkTheme = o.optBoolean("cyberpunkTheme", cyberpunkTheme)
            homeBackgroundType = o.optString("homeBackgroundType", homeBackgroundType)
            homeBackgroundValue = o.optString("homeBackgroundValue", homeBackgroundValue)
            homeBackgroundImage = o.optString("homeBackgroundImage", homeBackgroundImage)
            homeBackgroundDim = o.optInt("homeBackgroundDim", homeBackgroundDim)
            homeShowSearch = o.optBoolean("homeShowSearch", homeShowSearch)
            remoteSuggestions = o.optBoolean("remoteSuggestions", remoteSuggestions)
            autoTranslatePages = o.optBoolean("autoTranslatePages", autoTranslatePages)
            translateTarget = o.optString("translateTarget", translateTarget)
            bookmarkBarVisible = o.optBoolean("bookmarkBarVisible", bookmarkBarVisible)
            backupFolderUri = o.optString("backupFolderUri", backupFolderUri)
            backupFolderLabel = o.optString("backupFolderLabel", backupFolderLabel)
            sleepBackgroundTabs = o.optBoolean("sleepBackgroundTabs", sleepBackgroundTabs)
            blockHijackRedirects = o.optBoolean("blockHijackRedirects", blockHijackRedirects)
            blockPopups = o.optBoolean("blockPopups", blockPopups)
        } catch (t: Throwable) {
            // A corrupt settings file must never crash the browser.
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
                put("capitalizeWords", capitalizeWords)
                put("feedPaging", feedPaging)
                put("javascriptEnabled", javascriptEnabled)
                put("thirdPartyCookies", thirdPartyCookies)
                put("autoBackup", autoBackup)
                put("lastBackupAt", lastBackupAt)
                put("themeMode", themeMode)
                put("accentId", accentId)
                put("cyberpunkTheme", cyberpunkTheme)
                put("homeBackgroundType", homeBackgroundType)
                put("homeBackgroundValue", homeBackgroundValue)
                put("homeBackgroundImage", homeBackgroundImage)
                put("homeBackgroundDim", homeBackgroundDim)
                put("homeShowSearch", homeShowSearch)
                put("remoteSuggestions", remoteSuggestions)
                put("autoTranslatePages", autoTranslatePages)
                put("translateTarget", translateTarget)
                put("bookmarkBarVisible", bookmarkBarVisible)
                put("backupFolderUri", backupFolderUri)
                put("backupFolderLabel", backupFolderLabel)
                put("sleepBackgroundTabs", sleepBackgroundTabs)
                put("blockHijackRedirects", blockHijackRedirects)
                put("blockPopups", blockPopups)
            }
            Store.write(FILE, o.toString(2))
        }
    }

    fun searchEngine(): SearchEngine =
        SearchEngine.ALL.firstOrNull { it.id == searchEngineId } ?: SearchEngine.ALL[0]

    fun startUrl(): String = SearchEngine.START_PAGE

    fun themeModeForUi(): Int = themeMode
}

/** A search engine definition used by the address bar and the homepage. */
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
        /** The internal homepage. Kept as a constant so tabs persist across restarts. */
        const val START_PAGE = "omni://home"
        const val LEGACY_START_PAGE = "omni://start"

        fun isHomeUrl(url: String): Boolean =
            url.isBlank() || url == START_PAGE || url == LEGACY_START_PAGE ||
                url == "about:blank" || url.startsWith("data:text/html")

        /**
         * 6.2: only the start page itself draws the speed dial.
         *
         * [isHomeUrl] also answers true for `about:blank`, which is what a popup or
         * a `target=_blank` tab starts as — and the start page was being painted on
         * top of such a tab, so the speed dial appeared over YouTube videos.
         */
        fun isStartPage(url: String): Boolean =
            url.isBlank() || url == START_PAGE || url == LEGACY_START_PAGE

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
