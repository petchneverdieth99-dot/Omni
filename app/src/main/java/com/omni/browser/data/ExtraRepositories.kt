package com.omni.browser.data

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors

/** Browsing history. Incognito tabs are never recorded. */
object HistoryRepository {

    private const val FILE = "history.json"
    // 30.2: every visit is kept; the cap only protects the phone from an endless file
    private const val MAX_ENTRIES = 100_000

    val entries = mutableListOf<HistoryEntry>()
    private var loaded = false

    // 30.2: the file is written on one background thread, in the order it was asked for
    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "omni-history-writer").apply { isDaemon = true }
    }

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
        val text = array.toString()
        writer.execute { Store.write(FILE, text) }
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

    /**
     * 30.2: every page the reader lands on is a visit, including the hops a redirect passes through.
     * The same address requested again within 1.5 seconds is the same visit, not a second one.
     */
    fun add(url: String, title: String) {
        if (!url.startsWith("http")) return
        load()
        val now = System.currentTimeMillis()
        val latest = entries.firstOrNull()
        if (latest != null && latest.url == url && now - latest.visitedAt < 1_500L) {
            if (title.isNotBlank()) latest.title = title
            return
        }
        entries.add(0, HistoryEntry(newId(), url, title, now))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save()
    }

    /** Fills in the title of the newest visit to [url] once its page has finished loading. */
    fun setTitle(url: String, title: String) {
        if (!url.startsWith("http") || title.isBlank()) return
        load()
        val visit = entries.firstOrNull { it.url == url } ?: return
        if (visit.title == title) return
        visit.title = title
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
        // 38.0: a private (incognito) tab never reaches the recently-closed list, whoever closes it
        TabsRepository.load()
        if (TabsRepository.group(groupId)?.incognito == true) return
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

/**
 * Per-site zoom, 25 % – 500 %, in two modes that share one control:
 *  - whole page: the page is scaled the way Chrome scales it ([levels]);
 *  - text only: only the letters grow or shrink, images and buttons keep their size
 *    ([textLevels]).
 * Each site keeps its own level in both modes. The mode is one switch for the browser.
 */
object ZoomRepository {

    private const val FILE = "zoom.json"
    private const val TEXT_PREFIX = "text:"
    private const val MODE_KEY = "__mode"
    private const val MIN = 25
    private const val MAX = 500

    private val levels = HashMap<String, Int>()
    private val textLevels = HashMap<String, Int>()
    private var loaded = false

    private var textModeOn = false

    /** True when the zoom control works on the text only. */
    val textOnly: Boolean
        get() {
            load()
            return textModeOn
        }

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
                when {
                    key == MODE_KEY -> textModeOn = json.optString(key) == "text"
                    key.startsWith(TEXT_PREFIX) ->
                        textLevels[key.removePrefix(TEXT_PREFIX)] = json.optInt(key, 100)
                    else -> levels[key] = json.optInt(key, 100)
                }
            }
        } catch (t: Throwable) {
            levels.clear()
            textLevels.clear()
            textModeOn = false
        }
    }

    fun reload() {
        levels.clear()
        textLevels.clear()
        textModeOn = false
        loaded = false
        load()
    }

    fun save() {
        val json = JSONObject()
        levels.forEach { (host, level) -> json.put(host, level) }
        textLevels.forEach { (host, level) -> json.put(TEXT_PREFIX + host, level) }
        json.put(MODE_KEY, if (textModeOn) "text" else "page")
        Store.write(FILE, json.toString())
    }

    /** The whole-page level of [host] (100 when the site has none). */
    fun get(host: String): Int {
        load()
        return levels[host.lowercase()] ?: 100
    }

    /** The text-only level of [host] (100 when the site has none). */
    fun getText(host: String): Int {
        load()
        return textLevels[host.lowercase()] ?: 100
    }

    /** The level of the mode that is on: what the toolbar shows and applies. */
    fun active(host: String): Int = if (textOnly) getText(host) else get(host)

    fun set(host: String, percent: Int) {
        load()
        // 6.0: the floor drops to 25 % so a huge desktop page can be shrunk again
        put(levels, host, percent)
        save()
    }

    fun setText(host: String, percent: Int) {
        load()
        put(textLevels, host, percent)
        save()
    }

    /** Resets the level of the mode that is on. */
    fun setActive(host: String, percent: Int) {
        if (textOnly) setText(host, percent) else set(host, percent)
    }

    /** Stores both levels and the mode in one write. */
    fun store(host: String, page: Int, text: Int, textMode: Boolean) {
        load()
        put(levels, host, page)
        put(textLevels, host, text)
        textModeOn = textMode
        save()
    }

    private fun put(map: HashMap<String, Int>, host: String, percent: Int) {
        val key = host.lowercase()
        val clamped = percent.coerceIn(MIN, MAX)
        if (clamped == 100) map.remove(key) else map[key] = clamped
    }

    fun clear() {
        levels.clear()
        textLevels.clear()
        textModeOn = false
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
