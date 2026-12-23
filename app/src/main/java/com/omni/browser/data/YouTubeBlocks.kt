package com.omni.browser.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * 7.4: one entry of the YouTube blocklist.
 *
 * The list is what the YTBlock extension keeps: a **permanent** record of a video,
 * a short, a channel or a playlist that must never appear again. [id] is the bare
 * YouTube id (never a query string), and [type] says what it is:
 *
 *  - [TYPE_VIDEO]    `v:VIDEOID`    a `/watch?v=` page and every card that links to it
 *  - [TYPE_SHORT]    `s:SHORTID`    a `/shorts/` page and every reel card
 *  - [TYPE_CHANNEL]  `c:HANDLE`     `@handle`, `/channel/UC…`, `/c/name`, `/user/name`
 *  - [TYPE_PLAYLIST] `p:LISTID`     a `/playlist?list=` page
 */
data class YouTubeBlock(
    var key: String = "",
    var type: String = TYPE_VIDEO,
    var id: String = "",
    var title: String = "",
    var channel: String = "",
    var thumb: String = "",
    var addedAt: Long = 0L
) {

    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("type", type)
        .put("id", id)
        .put("title", title)
        .put("channel", channel)
        .put("thumb", thumb)
        .put("addedAt", addedAt)

    companion object {
        const val TYPE_VIDEO = "video"
        const val TYPE_SHORT = "short"
        const val TYPE_CHANNEL = "channel"
        const val TYPE_PLAYLIST = "playlist"

        fun fromJson(json: JSONObject): YouTubeBlock = YouTubeBlock(
            key = json.optString("key"),
            type = json.optString("type", TYPE_VIDEO),
            id = json.optString("id"),
            title = json.optString("title"),
            channel = json.optString("channel"),
            thumb = json.optString("thumb"),
            addedAt = json.optLong("addedAt", 0L)
        )

        fun label(type: String): String = when (type) {
            TYPE_SHORT -> "Short"
            TYPE_CHANNEL -> "Channel"
            TYPE_PLAYLIST -> "Playlist"
            else -> "Video"
        }
    }
}

/**
 * The permanent YouTube blocklist, stored in `youtube_blocks.json`.
 *
 * Everything here is deliberately **local and permanent**: no sync, no expiry, and
 * a blocked item is never quietly removed. The page script
 * ([com.omni.browser.browser.YouTubeBlockScript]) is rebuilt from this list on every
 * YouTube page, so the list is the single source of truth for both the feed
 * scrubbing and the "this is blocked" page.
 */
object YouTubeBlocksRepository {

    private const val FILE = "youtube_blocks.json"
    private const val LEGACY_FILE = "youtube-blocklist.json"

    val items = mutableListOf<YouTubeBlock>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = if (Store.exists(FILE)) Store.read(FILE) else Store.read(LEGACY_FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val json = array.optJSONObject(i) ?: continue
                val item = YouTubeBlock.fromJson(json)
                if (item.id.isBlank()) continue
                if (item.key.isBlank()) item.key = keyOf(item.type, item.id)
                if (items.none { it.key == item.key }) items.add(item)
            }
        } catch (t: Throwable) {
            items.clear()
        }
        items.sortByDescending { it.addedAt }
    }

    fun reload() {
        items.clear()
        loaded = false
        load()
    }

    fun save() {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    fun all(): List<YouTubeBlock> {
        load()
        return items.sortedByDescending { it.addedAt }
    }

    fun count(): Int {
        load()
        return items.size
    }

    fun ofType(type: String): List<YouTubeBlock> = all().filter { it.type == type }

    /** `v:ID`, `s:ID`, `c:HANDLE`, `p:LIST`. */
    fun keyOf(type: String, id: String): String {
        val prefix = when (type) {
            YouTubeBlock.TYPE_SHORT -> "s"
            YouTubeBlock.TYPE_CHANNEL -> "c"
            YouTubeBlock.TYPE_PLAYLIST -> "p"
            else -> "v"
        }
        return prefix + ":" + id.lowercase()
    }

    fun find(key: String): YouTubeBlock? {
        load()
        return items.firstOrNull { it.key == key }
    }

    /** True when this exact id is already blocked (whatever its type is). */
    fun contains(type: String, id: String): Boolean = find(keyOf(type, id)) != null

    /**
     * Adds an entry. Returns the stored block, or null when the id is empty.
     *
     * Adding the same id twice updates the title instead of duplicating the row, so
     * the list can never grow a "blocked twice" shadow entry.
     */
    fun add(
        type: String,
        id: String,
        title: String,
        channel: String = "",
        thumb: String = ""
    ): YouTubeBlock? {
        load()
        val cleanId = cleanId(type, id)
        if (cleanId.isBlank()) return null
        val key = keyOf(type, cleanId)
        val existing = items.firstOrNull { it.key == key }
        if (existing != null) {
            if (title.isNotBlank()) existing.title = title
            if (channel.isNotBlank()) existing.channel = channel
            if (thumb.isNotBlank()) existing.thumb = thumb
            save()
            return existing
        }
        val block = YouTubeBlock(
            key = key,
            type = type,
            id = cleanId,
            title = title,
            channel = channel,
            thumb = thumb,
            addedAt = System.currentTimeMillis()
        )
        items.add(0, block)
        save()
        return block
    }

    /** Undo one entry. Returns true when something was actually removed. */
    fun remove(key: String): Boolean {
        load()
        val removed = items.removeAll { it.key == key }
        if (removed) save()
        return removed
    }

    /** Undo a whole selection at once. Returns how many were removed. */
    fun removeAll(keys: Collection<String>): Int {
        load()
        if (keys.isEmpty()) return 0
        val wanted = keys.toHashSet()
        val before = items.size
        items.removeAll { wanted.contains(it.key) }
        val removed = before - items.size
        if (removed > 0) save()
        return removed
    }

    /** Undo everything. Returns how many entries were restored. */
    fun clear(): Int {
        load()
        val removed = items.size
        items.clear()
        save()
        return removed
    }

    // ------------------------------------------------------------ url parsing

    /** True for the hosts the script runs on. */
    fun isYouTubeHost(host: String): Boolean {
        val h = host.lowercase().removePrefix("www.").removePrefix("m.")
        return h == "youtube.com" || h == "youtu.be" ||
            h == "music.youtube.com" || h == "youtube-nocookie.com"
    }

    fun isYouTubeUrl(url: String): Boolean {
        if (url.isBlank()) return false
        return try {
            isYouTubeHost(Uri.parse(url).host ?: "")
        } catch (t: Throwable) {
            false
        }
    }

    /** The 11 character id of a `/watch?v=…` or a `youtu.be/…` link. */
    fun videoIdOf(url: String): String {
        if (url.isBlank()) return ""
        val uri = try {
            Uri.parse(url)
        } catch (t: Throwable) {
            return ""
        }
        val host = (uri.host ?: "").lowercase()
        val v = uri.getQueryParameter("v")
        if (!v.isNullOrBlank()) return sanitize(v)
        if (host.endsWith("youtu.be")) {
            val path = uri.path ?: ""
            return sanitize(path.trim('/').substringBefore('/'))
        }
        val path = uri.path ?: ""
        if (path.startsWith("/shorts/")) return sanitize(path.removePrefix("/shorts/").trim('/').substringBefore('/'))
        if (path.startsWith("/embed/")) return sanitize(path.removePrefix("/embed/").trim('/').substringBefore('/'))
        if (path.startsWith("/live/")) return sanitize(path.removePrefix("/live/").trim('/').substringBefore('/'))
        return ""
    }

    fun shortIdOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val path = Uri.parse(url).path ?: ""
            if (path.startsWith("/shorts/")) {
                sanitize(path.removePrefix("/shorts/").trim('/').substringBefore('/'))
            } else {
                ""
            }
        } catch (t: Throwable) {
            ""
        }
    }

    /**
     * The channel key of a channel page: `@handle`, or `UC…` for `/channel/UC…`,
     * or the name for `/c/name` and `/user/name` — all lower-cased without a slash.
     */
    fun channelIdOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = Uri.parse(url)
            if (!isYouTubeHost(uri.host ?: "")) return ""
            val path = (uri.path ?: "").trim('/')
            if (path.isEmpty()) return ""
            val segments = path.split('/').filter { it.isNotEmpty() }
            if (segments.isEmpty()) return ""
            val head = segments[0].lowercase()
            // a video / short / playlist / search page is not a channel page
            if (head == "watch" || head == "shorts" || head == "playlist" ||
                head == "results" || head == "feed" || head == "hashtag" ||
                head == "embed" || head == "live"
            ) {
                return ""
            }
            return when {
                head.startsWith("@") -> sanitize(head.substring(1))
                (head == "channel" || head == "c" || head == "user") && segments.size > 1 ->
                    sanitize(segments[1])
                else -> ""
            }
        } catch (t: Throwable) {
            ""
        }
    }

    fun playlistIdOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val list = Uri.parse(url).getQueryParameter("list")
            if (list.isNullOrBlank()) "" else sanitize(list)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun sanitize(value: String): String =
        value.trim().substringBefore('&').substringBefore('?').substringBefore('#')
            .replace("%3D", "").replace("=", "")

    private fun cleanId(type: String, id: String): String {
        var clean = id.trim()
        if (type == YouTubeBlock.TYPE_CHANNEL) {
            clean = clean.trim('/').removePrefix("@").lowercase()
        } else {
            clean = sanitize(clean)
        }
        return clean.take(120)
    }

    /**
     * Blocks whatever [url] points at. Returns the stored entry (or null when the
     * URL is not something that can be blocked).
     */
    fun addFromUrl(
        url: String,
        title: String = "",
        channel: String = "",
        thumb: String = ""
    ): YouTubeBlock? {
        val short = shortIdOf(url)
        if (short.isNotBlank()) {
            return add(YouTubeBlock.TYPE_SHORT, short, title.ifBlank { "Short " + short },
                channel, thumb)
        }
        val video = videoIdOf(url)
        if (video.isNotBlank()) {
            return add(YouTubeBlock.TYPE_VIDEO, video, title.ifBlank { "Video " + video },
                channel, thumb)
        }
        val playlist = playlistIdOf(url)
        if (playlist.isNotBlank()) {
            return add(YouTubeBlock.TYPE_PLAYLIST, playlist,
                title.ifBlank { "Playlist " + playlist }, channel, thumb)
        }
        val channelId = channelIdOf(url)
        if (channelId.isNotBlank()) {
            return add(YouTubeBlock.TYPE_CHANNEL, channelId,
                title.ifBlank { "@" + channelId }, "", thumb)
        }
        return null
    }

    /** True when [url] is a page the blocklist covers completely. */
    fun isBlockedPage(url: String): Boolean {
        load()
        if (items.isEmpty()) return false
        val short = shortIdOf(url)
        if (short.isNotBlank()) return contains(YouTubeBlock.TYPE_SHORT, short)
        val video = videoIdOf(url)
        if (video.isNotBlank()) return contains(YouTubeBlock.TYPE_VIDEO, video)
        val playlist = playlistIdOf(url)
        if (playlist.isNotBlank() && contains(YouTubeBlock.TYPE_PLAYLIST, playlist)) return true
        val channelId = channelIdOf(url)
        if (channelId.isNotBlank()) return contains(YouTubeBlock.TYPE_CHANNEL, channelId)
        return false
    }

    /** The JSON the page script consumes: `[{"t":"video","i":"…","n":"title"}]`. */
    fun scriptPayload(): String {
        val array = JSONArray()
        all().forEach { block ->
            array.put(
                JSONObject()
                    .put("t", block.type)
                    .put("i", block.id)
                    .put("n", block.title)
            )
        }
        return array.toString()
    }

}
