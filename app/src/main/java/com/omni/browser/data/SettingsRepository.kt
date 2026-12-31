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
    var screenLockFocus: Boolean = true     // 30.6: the page does not move on its own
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
    var feedPagingSites: MutableSet<String> = mutableSetOf()  // 21.0: sites whose infinite feeds open 20 at a time
    var dnsProvider: String = "system"     // 21.0: DNS choice: system, cloudflare, opendns or google
    var autoTranslatePages: Boolean = false
    var translateTarget: String = "th"
    var translateSource: String = ""      // 25.0: the page language; blank = detect it
    /** 30.3: the ad-blocking level of each site the reader changed (site -> level). Others are Light. */
    private val siteBlockLevelMap = java.util.concurrent.ConcurrentHashMap<String, BlockLevel>()

    var secureSites: String = ""          // 25.0: sites opened over secure DNS, comma separated
    var selectionTranslate: Boolean = true // 26.0: select text on a page to see its translation in a card
    var bookmarkBarVisible: Boolean = false

    // 5.0
    var backupFolderUri: String = ""       // SAF tree the user picked for backups
    var backupFolderLabel: String = ""

    // 4.0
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
            screenLockFocus = o.optBoolean("screenLockFocus", screenLockFocus)
            desktopMode = o.optBoolean("desktopMode", desktopMode)
            capitalizeWords = o.optBoolean("capitalizeWords", capitalizeWords)
            o.optJSONArray("feedPagingSites")?.let { list ->
                val sites = LinkedHashSet<String>()
                for (i in 0 until list.length()) {
                    val key = siteKey(list.optString(i))
                    if (key.isNotEmpty()) sites.add(key)
                }
                feedPagingSites = sites
            }
            dnsProvider = o.optString("dnsProvider", dnsProvider)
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
            translateSource = o.optString("translateSource", translateSource)
            secureSites = o.optString("secureSites", secureSites)
            siteBlockLevelMap.clear()
            o.optJSONObject("siteBlockLevels")?.let { levels ->
                val keys = levels.keys()
                while (keys.hasNext()) {
                    val site = keys.next()
                    siteBlockLevelMap[site] = BlockLevel.parse(levels.optString(site))
                }
            }
            selectionTranslate = o.optBoolean("selectionTranslate", selectionTranslate)
            bookmarkBarVisible = o.optBoolean("bookmarkBarVisible", bookmarkBarVisible)
            backupFolderUri = o.optString("backupFolderUri", backupFolderUri)
            backupFolderLabel = o.optString("backupFolderLabel", backupFolderLabel)
            blockHijackRedirects = o.optBoolean("blockHijackRedirects", blockHijackRedirects)
            blockPopups = o.optBoolean("blockPopups", blockPopups)
        } catch (t: Throwable) {
            // A corrupt settings file must never crash the browser.
        }
    }

    /** 21.0: the key a site's settings are kept under; "www." is ignored. */
    fun siteKey(host: String): String = host.trim().lowercase().removePrefix("www.")

    fun feedPagingFor(host: String): Boolean {
        val key = siteKey(host)
        return key.isNotEmpty() && feedPagingSites.contains(key)
    }

    fun setFeedPagingFor(host: String, on: Boolean) {
        val key = siteKey(host)
        if (key.isEmpty()) return
        if (on) feedPagingSites.add(key) else feedPagingSites.remove(key)
    }

    fun reload() {
        loaded = false
        load()
    }

    /** 30.3: the level for [site]; a site that was never changed is Light. */
    fun blockLevelFor(site: String): BlockLevel =
        if (site.isBlank()) BlockLevel.DEFAULT else siteBlockLevelMap[site] ?: BlockLevel.DEFAULT

    /** 30.3: sets the level for one site. Light is the default, so it is simply not stored. */
    fun setBlockLevel(site: String, level: BlockLevel) {
        if (site.isBlank()) return
        if (level == BlockLevel.DEFAULT) siteBlockLevelMap.remove(site) else siteBlockLevelMap[site] = level
        save()
    }

    fun save() {
        synchronized(lock) {
            val levelsJson = JSONObject()
            for ((site, level) in siteBlockLevelMap) levelsJson.put(site, level.name)
            val o = JSONObject().apply {
                put("siteBlockLevels", levelsJson)
                put("searchEngineId", searchEngineId)
                put("homepage", homepage)
                put("adBlockEnabled", adBlockEnabled)
                put("cosmeticFilterEnabled", cosmeticFilterEnabled)
                put("screenLockFocus", screenLockFocus)
                put("desktopMode", desktopMode)
                put("capitalizeWords", capitalizeWords)
                put("feedPagingSites", org.json.JSONArray(feedPagingSites.toList()))
                put("dnsProvider", dnsProvider)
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
                put("translateSource", translateSource)
                put("secureSites", secureSites)
                put("selectionTranslate", selectionTranslate)
                put("bookmarkBarVisible", bookmarkBarVisible)
                put("backupFolderUri", backupFolderUri)
                put("backupFolderLabel", backupFolderLabel)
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
