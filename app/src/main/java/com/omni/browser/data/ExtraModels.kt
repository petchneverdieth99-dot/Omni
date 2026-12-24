package com.omni.browser.data

import org.json.JSONObject

data class HistoryEntry(
    var id: String = "",
    var url: String = "",
    var title: String = "",
    var visitedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("title", title); put("visitedAt", visitedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = HistoryEntry(
            id = o.optString("id"),
            url = o.optString("url"),
            title = o.optString("title"),
            visitedAt = o.optLong("visitedAt")
        )
    }
}

data class ClosedTabEntry(
    var id: String = "",
    var url: String = "",
    var title: String = "",
    var groupId: String = "",
    var closedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("title", title)
        put("groupId", groupId); put("closedAt", closedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = ClosedTabEntry(
            id = o.optString("id"),
            url = o.optString("url"),
            title = o.optString("title"),
            groupId = o.optString("groupId"),
            closedAt = o.optLong("closedAt")
        )
    }
}

data class NoteEntry(
    var id: String = "",
    var title: String = "",
    var body: String = "",
    var imagePath: String = "",
    var linkUrl: String = "",
    var createdAt: Long = 0L,
    var updatedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("title", title); put("body", body)
        put("imagePath", imagePath); put("linkUrl", linkUrl)
        put("createdAt", createdAt); put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = NoteEntry(
            id = o.optString("id"),
            title = o.optString("title"),
            body = o.optString("body"),
            imagePath = o.optString("imagePath"),
            linkUrl = o.optString("linkUrl"),
            createdAt = o.optLong("createdAt"),
            updatedAt = o.optLong("updatedAt")
        )
    }
}

data class DownloadEntry(
    var id: String = "",
    var url: String = "",
    var fileName: String = "",
    var mimeType: String = "",
    var startedAt: Long = 0L,
    var downloadId: Long = -1L,
    var status: String = "pending",
    var sizeBytes: Long = 0L,
    /** 12.0: the MediaStore content link of a video saved by the video downloader (empty otherwise). */
    var contentUri: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("fileName", fileName)
        put("mimeType", mimeType); put("startedAt", startedAt)
        put("downloadId", downloadId); put("status", status); put("sizeBytes", sizeBytes)
        if (contentUri.isNotEmpty()) put("contentUri", contentUri)
    }

    companion object {
        fun fromJson(o: JSONObject) = DownloadEntry(
            id = o.optString("id"),
            url = o.optString("url"),
            fileName = o.optString("fileName"),
            mimeType = o.optString("mimeType"),
            startedAt = o.optLong("startedAt"),
            downloadId = o.optLong("downloadId", -1L),
            status = o.optString("status", "pending"),
            sizeBytes = o.optLong("sizeBytes"),
            contentUri = o.optString("contentUri")
        )
    }
}

/** A saved website shortcut ("install this site as an app"). */
data class SiteApp(
    var id: String = "",
    var url: String = "",
    var name: String = "",
    var createdAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("name", name); put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = SiteApp(
            id = o.optString("id"),
            url = o.optString("url"),
            name = o.optString("name"),
            createdAt = o.optLong("createdAt")
        )
    }
}
