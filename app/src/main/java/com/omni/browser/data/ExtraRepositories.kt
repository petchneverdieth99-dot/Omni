package com.omni.browser.data

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Browsing history. Incognito tabs are never recorded. */
object HistoryRepository {

    private const val FILE = "history.json"
    private const val MAX_ENTRIES = 3000

    val entries = mutableListOf<HistoryEntry>()
    private var loaded = false

    private fun newId() = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { entries.add(HistoryEntry.fromJson(it)) }
            }
        } catch (t: Throwable) {
            entries.clear()
        }
        entries.sortByDescending { it.visitedAt }
    }

    fun reload() {
        entries.clear()
        loaded = false
        load()
    }

    fun save() {
        val array = JSONArray()
        entries.take(MAX_ENTRIES).forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    /** True when the user has visited [host] before - used to allow real redirects. */
    fun knowsHost(host: String): Boolean {
        if (host.isBlank()) return false
        load()
        val needle = "//" + host.lowercase()
        var checked = 0
        for (entry in entries) {
            if (checked++ > 600) break
            if (entry.url.lowercase().contains(needle)) return true
        }
        return false
    }

    fun add(url: String, title: String) {
        if (!url.startsWith("http")) return
        load()
        val existing = entries.firstOrNull { it.url == url }
        if (existing != null && System.currentTimeMillis() - existing.visitedAt < 60_000L) {
            existing.visitedAt = System.currentTimeMillis()
            if (title.isNotBlank()) existing.title = title
            save()
            return
        }
        entries.removeAll { it.url == url }
        entries.add(0, HistoryEntry(newId(), url, title, System.currentTimeMillis()))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save()
    }

    fun search(query: String, limit: Int = 300): List<HistoryEntry> {
        load()
        if (query.isBlank()) return entries.take(limit)
        val q = query.lowercase()
        return entries.filter { it.url.lowercase().contains(q) || it.title.lowercase().contains(q) }
            .take(limit)
    }

    fun delete(id: String) {
        load()
        entries.removeAll { it.id == id }
        save()
    }

    fun deleteUrl(url: String) {
        load()
        entries.removeAll { it.url == url }
        save()
    }

    fun clear(): Int {
        load()
        val count = entries.size
        entries.clear()
        save()
        return count
    }

    fun suggestions(query: String, limit: Int = 6): List<String> {
        if (query.isBlank()) return emptyList()
        val q = query.lowercase()
        return search(q, 40).map { it.url }.distinct().take(limit)
    }
}

/** Recently closed tabs so they can be reopened from the history panel. */
object ClosedTabsRepository {

    private const val FILE = "closed_tabs.json"
    private const val MAX_ENTRIES = 60

    val entries = mutableListOf<ClosedTabEntry>()
    private var loaded = false

    private fun newId() = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { entries.add(ClosedTabEntry.fromJson(it)) }
            }
        } catch (t: Throwable) {
            entries.clear()
        }
    }

    fun save() {
        val array = JSONArray()
        entries.take(MAX_ENTRIES).forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    fun reload() {
        entries.clear()
        loaded = false
        load()
    }

    fun add(url: String, title: String, groupId: String) {
        if (!url.startsWith("http")) return
        load()
        entries.add(0, ClosedTabEntry(newId(), url, title, groupId, System.currentTimeMillis()))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save()
    }

    fun remove(id: String) {
        load()
        entries.removeAll { it.id == id }
        save()
    }

    fun clear() {
        load()
        entries.clear()
        save()
    }
}

/** Notes with an optional image and an optional link back to a page. */
object NotesRepository {

    private const val FILE = "notes.json"

    val notes = mutableListOf<NoteEntry>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { notes.add(NoteEntry.fromJson(it)) }
            }
        } catch (t: Throwable) {
            notes.clear()
        }
        notes.sortByDescending { it.updatedAt }
    }

    fun save() {
        val array = JSONArray()
        notes.forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    fun reload() {
        notes.clear()
        loaded = false
        load()
    }

    fun upsert(note: NoteEntry): NoteEntry {
        load()
        val now = System.currentTimeMillis()
        if (note.id.isEmpty()) {
            note.id = UUID.randomUUID().toString().replace("-", "").substring(0, 12)
            note.createdAt = now
        }
        note.updatedAt = now
        val index = notes.indexOfFirst { it.id == note.id }
        if (index >= 0) notes[index] = note else notes.add(0, note)
        notes.sortByDescending { it.updatedAt }
        save()
        return note
    }

    fun delete(id: String) {
        load()
        val note = notes.firstOrNull { it.id == id }
        notes.removeAll { it.id == id }
        if (note != null && note.imagePath.isNotBlank()) {
            try {
                java.io.File(note.imagePath).delete()
            } catch (t: Throwable) {
                // ignore
            }
        }
        save()
    }

    fun imagesDir(): java.io.File = Store.dir("notes")
}

/** Download records, enriched with live status from DownloadManager. */
object DownloadsRepository {

    private const val FILE = "downloads.json"
    private const val MAX_ENTRIES = 200

    val entries = mutableListOf<DownloadEntry>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { entries.add(DownloadEntry.fromJson(it)) }
            }
        } catch (t: Throwable) {
            entries.clear()
        }
    }

    fun save() {
        val array = JSONArray()
        entries.take(MAX_ENTRIES).forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    fun reload() {
        entries.clear()
        loaded = false
        load()
    }

    fun add(url: String, fileName: String, mimeType: String, downloadId: Long): DownloadEntry {
        load()
        val entry = DownloadEntry(
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 12),
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            startedAt = System.currentTimeMillis(),
            downloadId = downloadId,
            status = "running"
        )
        entries.add(0, entry)
        save()
        return entry
    }

    /** 12.0: records a video the video downloader saved (no DownloadManager id; the content link opens it). */
    fun addSaved(url: String, fileName: String, contentUri: String, sizeBytes: Long): DownloadEntry {
        load()
        val entry = DownloadEntry(
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 12),
            url = url,
            fileName = fileName,
            mimeType = "video/mp4",
            startedAt = System.currentTimeMillis(),
            downloadId = -1L,
            status = "done",
            sizeBytes = sizeBytes,
            contentUri = contentUri
        )
        entries.add(0, entry)
        save()
        return entry
    }

    fun remove(id: String) {
        load()
        entries.removeAll { it.id == id }
        save()
    }

    fun clear() {
        load()
        entries.clear()
        save()
    }

    /** Reads the current state of every tracked download from DownloadManager. */
    fun refresh(context: Context) {
        load()
        if (entries.isEmpty()) return
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return
        val ids = entries.map { it.downloadId }.filter { it > 0 }
        if (ids.isEmpty()) return
        val query = DownloadManager.Query().setFilterById(*ids.toLongArray())
        try {
            manager.query(query)?.use { cursor -> applyCursor(cursor) }
        } catch (t: Throwable) {
            // ignore query problems
        }
        save()
    }

    private fun applyCursor(cursor: Cursor) {
        val idIndex = cursor.getColumnIndex(DownloadManager.COLUMN_ID)
        val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val bytesIndex = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        val totalIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        while (cursor.moveToNext()) {
            val id = if (idIndex >= 0) cursor.getLong(idIndex) else -1L
            val entry = entries.firstOrNull { it.downloadId == id } ?: continue
            if (statusIndex >= 0) {
                entry.status = when (cursor.getInt(statusIndex)) {
                    DownloadManager.STATUS_SUCCESSFUL -> "done"
                    DownloadManager.STATUS_FAILED -> "failed"
                    DownloadManager.STATUS_PAUSED -> "paused"
                    DownloadManager.STATUS_PENDING -> "pending"
                    else -> "running"
                }
            }
            if (bytesIndex >= 0) entry.sizeBytes = cursor.getLong(bytesIndex)
            if (totalIndex >= 0) {
                val total = cursor.getLong(totalIndex)
                if (total > 0) entry.sizeBytes = total
            }
        }
    }

    fun contentUri(context: Context, entry: DownloadEntry): android.net.Uri? {
        if (entry.contentUri.isNotEmpty()) {
            return try {
                android.net.Uri.parse(entry.contentUri)
            } catch (t: Throwable) {
                null
            }
        }
        if (entry.downloadId <= 0) return null
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
        return try {
            manager.getUriForDownloadedFile(entry.downloadId)
        } catch (t: Throwable) {
            null
        }
    }
}

/** Per-site zoom levels (50% - 500%). */
object ZoomRepository {

    private const val FILE = "zoom.json"
    private val levels = HashMap<String, Int>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                levels[key] = json.optInt(key, 100)
            }
        } catch (t: Throwable) {
            levels.clear()
        }
    }

    fun reload() {
        levels.clear()
        loaded = false
        load()
    }

    fun save() {
        val json = JSONObject()
        levels.forEach { (host, level) -> json.put(host, level) }
        Store.write(FILE, json.toString())
    }

    fun get(host: String): Int {
        load()
        return levels[host.lowercase()] ?: 100
    }

    fun set(host: String, percent: Int) {
        load()
        // 6.0: the floor drops to 25 % so a huge desktop page can be shrunk again
        val clamped = percent.coerceIn(25, 500)
        if (clamped == 100) levels.remove(host.lowercase()) else levels[host.lowercase()] = clamped
        save()
    }

    fun clear() {
        levels.clear()
        save()
    }
}

/** Websites the user pinned as an app shortcut. */
object SiteAppsRepository {

    private const val FILE = "site_apps.json"
    val apps = mutableListOf<SiteApp>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { apps.add(SiteApp.fromJson(it)) }
            }
        } catch (t: Throwable) {
            apps.clear()
        }
    }

    fun save() {
        val array = JSONArray()
        apps.forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString())
    }

    fun reload() {
        apps.clear()
        loaded = false
        load()
    }

    fun add(url: String, name: String): SiteApp {
        load()
        val app = SiteApp(
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 12),
            url = url,
            name = name,
            createdAt = System.currentTimeMillis()
        )
        apps.add(0, app)
        save()
        return app
    }

    fun remove(id: String) {
        load()
        apps.removeAll { it.id == id }
        save()
    }
}
