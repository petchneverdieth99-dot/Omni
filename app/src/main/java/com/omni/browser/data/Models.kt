package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject

/** A tab group. Locking is a convenience guard, it is *not* encryption. */
data class TabGroup(
    var id: String = "",
    var name: String = "",
    var color: Int = DEFAULT_COLOR,
    var locked: Boolean = false,
    var incognito: Boolean = false,
    var createdAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("color", color)
        put("locked", locked)
        put("incognito", incognito)
        put("createdAt", createdAt)
    }

    companion object {
        const val DEFAULT_COLOR = 0xFF3D5AFE.toInt()

        fun fromJson(o: JSONObject): TabGroup = TabGroup(
            id = o.optString("id"),
            name = o.optString("name", "Group"),
            color = o.optInt("color", DEFAULT_COLOR),
            locked = o.optBoolean("locked", false),
            incognito = o.optBoolean("incognito", false),
            createdAt = o.optLong("createdAt", 0L)
        )
    }
}

/** A single browser tab. The live WebView is recreated from this record. */
data class BrowserTab(
    var id: String = "",
    var groupId: String = "",
    var url: String = "",
    var title: String = "",
    var updatedAt: Long = 0L,
    /**
     * 7.0: a pinned tab is never slept, its page keeps running while another tab
     * is on screen, and it cannot be closed by "close all".
     */
    var pinned: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("groupId", groupId)
        put("url", url)
        put("title", title)
        put("updatedAt", updatedAt)
        put("pinned", pinned)
    }

    companion object {
        fun fromJson(o: JSONObject): BrowserTab = BrowserTab(
            id = o.optString("id"),
            groupId = o.optString("groupId"),
            url = o.optString("url"),
            title = o.optString("title"),
            updatedAt = o.optLong("updatedAt", 0L),
            pinned = o.optBoolean("pinned", false)
        )
    }
}

data class Bookmark(
    var id: String = "",
    var url: String = "",
    var title: String = "",
    var description: String = "",
    var nickname: String = "",
    var folder: String = "Speed dial",
    var createdAt: Long = 0L,
    var order: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("url", url)
        put("title", title)
        put("description", description)
        put("nickname", nickname)
        put("folder", folder)
        put("createdAt", createdAt)
        put("order", order)
    }

    /** Text used by bookmark search: title, url, nickname and notes. */
    fun searchBlob(): String =
        (title + " " + url + " " + nickname + " " + description).lowercase()

    companion object {
        fun fromJson(o: JSONObject): Bookmark = Bookmark(
            id = o.optString("id"),
            url = o.optString("url"),
            title = o.optString("title"),
            description = o.optString("description"),
            nickname = o.optString("nickname"),
            folder = o.optString("folder", "Speed dial").ifBlank { "Speed dial" },
            createdAt = o.optLong("createdAt", 0L),
            order = o.optLong("order", 0L)
        )
    }
}

/** A frozen copy of a tab group, used by "bookmark this group". */
data class GroupSnapshot(
    var id: String = "",
    var name: String = "",
    var color: Int = TabGroup.DEFAULT_COLOR,
    var createdAt: Long = 0L,
    var items: MutableList<SnapshotItem> = mutableListOf()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("color", color)
        put("createdAt", createdAt)
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        put("items", arr)
    }

    companion object {
        fun fromJson(o: JSONObject): GroupSnapshot {
            val snap = GroupSnapshot(
                id = o.optString("id"),
                name = o.optString("name", "Group"),
                color = o.optInt("color", TabGroup.DEFAULT_COLOR),
                createdAt = o.optLong("createdAt", 0L)
            )
            val arr = o.optJSONArray("items") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                snap.items.add(SnapshotItem.fromJson(item))
            }
            return snap
        }
    }
}

data class SnapshotItem(
    var url: String = "",
    var title: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("url", url)
        put("title", title)
    }

    companion object {
        fun fromJson(o: JSONObject) = SnapshotItem(
            url = o.optString("url"),
            title = o.optString("title")
        )
    }
}

/**
 * One per-site customization / blocking rule.
 *
 * [matchType] decides how the rule finds its elements:
 *  - [MATCH_CSS] plain CSS selector (works on most sites)
 *  - [MATCH_YOUTUBE_VIDEO] stable YouTube video id
 *  - [MATCH_DANBOORU_POST] stable Danbooru post id
 *  - [MATCH_REDDIT_POST] stable Reddit post id (t3_...)
 *  - [MATCH_WTRLAB_ITEM] WTR-Lab novel / chapter id
 */
data class SiteRule(
    var id: String = "",
    var site: String = "",
    var label: String = "",
    var matchType: String = MATCH_CSS,
    var targetId: String = "",
    var selector: String = "",
    var sourceUrl: String = "",
    var enabled: Boolean = true,
    var hide: Boolean = false,
    var remove: Boolean = false,
    var text: String = "",
    var cssText: String = "",
    var dx: Int = 0,
    var dy: Int = 0,
    var width: Int = 0,
    var height: Int = 0,
    var createdAt: Long = 0L
) {
    fun hasAppearance(): Boolean =
        text.isNotEmpty() || cssText.isNotEmpty() || dx != 0 || dy != 0 || width > 0 || height > 0

    fun actionSummary(): String {
        val parts = ArrayList<String>()
        if (hide) parts.add("hide")
        if (remove) parts.add("remove")
        if (text.isNotEmpty()) parts.add("edit text")
        if (cssText.isNotEmpty()) parts.add("restyle")
        if (dx != 0 || dy != 0) parts.add("move")
        if (width > 0 || height > 0) parts.add("resize")
        return if (parts.isEmpty()) "no action" else parts.joinToString(", ")
    }

    fun matchSummary(): String = when (matchType) {
        MATCH_YOUTUBE_VIDEO -> "YouTube video $targetId"
        MATCH_DANBOORU_POST -> "Danbooru post $targetId"
        MATCH_REDDIT_POST -> "Reddit post $targetId"
        MATCH_WTRLAB_ITEM -> "WTR-Lab item $targetId"
        else -> selector.ifEmpty { "(no selector)" }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("site", site)
        put("label", label)
        put("matchType", matchType)
        put("targetId", targetId)
        put("selector", selector)
        put("sourceUrl", sourceUrl)
        put("enabled", enabled)
        put("hide", hide)
        put("remove", remove)
        put("text", text)
        put("cssText", cssText)
        put("dx", dx)
        put("dy", dy)
        put("width", width)
        put("height", height)
        put("createdAt", createdAt)
    }

    fun copyRule(): SiteRule = SiteRule(
        id = id,
        site = site,
        label = label,
        matchType = matchType,
        targetId = targetId,
        selector = selector,
        sourceUrl = sourceUrl,
        enabled = enabled,
        hide = hide,
        remove = remove,
        text = text,
        cssText = cssText,
        dx = dx,
        dy = dy,
        width = width,
        height = height,
        createdAt = createdAt
    )

    companion object {
        const val MATCH_CSS = "css"
        const val MATCH_YOUTUBE_VIDEO = "youtubeVideo"
        const val MATCH_DANBOORU_POST = "danbooruPost"
        const val MATCH_REDDIT_POST = "redditPost"
        const val MATCH_WTRLAB_ITEM = "wtrlabItem"

        val MATCH_TYPES = listOf(
            MATCH_CSS,
            MATCH_YOUTUBE_VIDEO,
            MATCH_DANBOORU_POST,
            MATCH_REDDIT_POST,
            MATCH_WTRLAB_ITEM
        )

        fun matchTypeLabel(type: String): String = when (type) {
            MATCH_YOUTUBE_VIDEO -> "YouTube video (by video id)"
            MATCH_DANBOORU_POST -> "Danbooru post (by post id)"
            MATCH_REDDIT_POST -> "Reddit post (by post id)"
            MATCH_WTRLAB_ITEM -> "WTR-Lab novel/page (by id)"
            else -> "CSS selector"
        }

        fun fromJson(o: JSONObject): SiteRule = SiteRule(
            id = o.optString("id"),
            site = o.optString("site"),
            label = o.optString("label"),
            matchType = o.optString("matchType", MATCH_CSS),
            targetId = o.optString("targetId"),
            selector = o.optString("selector"),
            sourceUrl = o.optString("sourceUrl"),
            enabled = o.optBoolean("enabled", true),
            hide = o.optBoolean("hide", false),
            remove = o.optBoolean("remove", false),
            text = o.optString("text"),
            cssText = o.optString("cssText"),
            dx = o.optInt("dx", 0),
            dy = o.optInt("dy", 0),
            width = o.optInt("width", 0),
            height = o.optInt("height", 0),
            createdAt = o.optLong("createdAt", 0L)
        )
    }
}
