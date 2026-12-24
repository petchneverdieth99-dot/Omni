package com.omni.browser.browser

/**
 * 12.0: remembers the video files a page asks for while it loads, from the network requests
 * themselves. The page scan only sees what is in the page when the panel opens; the sniffer
 * also sees a stream that started and was loaded before that, and the video a player fetched
 * without ever putting its address in the page.
 *
 * It keeps one list per tab for the page it is showing. A new page starts an empty list.
 * It is called from the network thread, so every call is synchronised.
 */
object MediaSniffer {

    data class Found(
        val url: String,
        /** mp4, webm, mkv, mov, flv, hls, dash or video (a video MIME type without a known name). */
        val kind: String,
        val pageUrl: String
    )

    private const val MAX_PER_PAGE = 60
    private val lock = Any()
    private val pages = HashMap<String, Page>()

    private class Page(var address: String) {
        val found = LinkedHashMap<String, Found>()
    }

    /** The kind of media a request asks for, or null when it is not a video. */
    fun kindOf(url: String, accept: String?): String? {
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") -> "hls"
            path.endsWith(".mpd") -> "dash"
            path.endsWith(".mp4") || path.endsWith(".m4v") -> "mp4"
            path.endsWith(".webm") -> "webm"
            path.endsWith(".mkv") -> "mkv"
            path.endsWith(".mov") -> "mov"
            path.endsWith(".flv") -> "flv"
            // MPEG-TS pieces and fMP4 fragments are parts of a stream, not files of their own
            path.endsWith(".ts") || path.endsWith(".m4s") || path.endsWith(".m4a") ||
                path.endsWith(".mp3") || path.endsWith(".aac") || path.endsWith(".ogg") -> null
            accept != null && accept.lowercase().contains("video/") -> "video"
            else -> null
        }
    }

    /** A new page of [tabId] starts: its list is emptied. */
    fun pageStarted(tabId: String, address: String) {
        synchronized(lock) {
            pages[tabId] = Page(address)
        }
    }

    /** A request was made by [tabId]; it is kept when it is a video. */
    fun record(tabId: String, url: String, accept: String?) {
        if (!(url.startsWith("http://") || url.startsWith("https://"))) return
        val kind = kindOf(url, accept) ?: return
        synchronized(lock) {
            val page = pages[tabId] ?: return
            if (page.found.containsKey(url)) return
            if (page.found.size >= MAX_PER_PAGE) return
            page.found[url] = Found(url, kind, page.address)
        }
    }

    /** The videos of the page of [tabId], the first one asked for first. */
    fun listFor(tabId: String): List<Found> = synchronized(lock) {
        pages[tabId]?.found?.values?.toList() ?: emptyList()
    }

    fun forget(tabId: String) {
        synchronized(lock) {
            pages.remove(tabId)
        }
    }
}
