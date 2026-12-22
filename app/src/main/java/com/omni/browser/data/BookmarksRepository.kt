package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Bookmarks with folders, descriptions and nicknames, plus saved tab groups. */
object BookmarksRepository {

    private const val FILE = "bookmarks.json"
    const val FOLDER_SPEED_DIAL = "Speed dial"
    const val FOLDER_BAR = "Bookmarks bar"

    val bookmarks = mutableListOf<Bookmark>()
    val snapshots = mutableListOf<GroupSnapshot>()
    val folders = mutableListOf<String>()

    private var loaded = false

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isNotBlank()) {
            try {
                val o = JSONObject(raw)
                val bm = o.optJSONArray("bookmarks") ?: JSONArray()
                for (i in 0 until bm.length()) {
                    bm.optJSONObject(i)?.let { bookmarks.add(Bookmark.fromJson(it)) }
                }
                val sn = o.optJSONArray("snapshots") ?: JSONArray()
                for (i in 0 until sn.length()) {
                    sn.optJSONObject(i)?.let { snapshots.add(GroupSnapshot.fromJson(it)) }
                }
                val fd = o.optJSONArray("folders") ?: JSONArray()
                for (i in 0 until fd.length()) {
                    val name = fd.optString(i)
                    if (name.isNotBlank()) folders.add(name)
                }
            } catch (t: Throwable) {
                bookmarks.clear()
                snapshots.clear()
                folders.clear()
            }
        }
        normalizeFolders()
    }

    fun reload() {
        bookmarks.clear()
        snapshots.clear()
        folders.clear()
        loaded = false
        load()
    }

    private fun normalizeFolders() {
        if (!folders.contains(FOLDER_SPEED_DIAL)) folders.add(0, FOLDER_SPEED_DIAL)
        if (!folders.contains(FOLDER_BAR)) folders.add(1, FOLDER_BAR)
        bookmarks.forEach { bookmark ->
            if (bookmark.folder.isBlank() || !folders.contains(bookmark.folder)) {
                bookmark.folder = FOLDER_SPEED_DIAL
            }
        }
    }

    fun save() {
        val o = JSONObject()
        val bm = JSONArray()
        bookmarks.forEach { bm.put(it.toJson()) }
        val sn = JSONArray()
        snapshots.forEach { sn.put(it.toJson()) }
        val fd = JSONArray()
        folders.forEach { fd.put(it) }
        o.put("bookmarks", bm)
        o.put("snapshots", sn)
        o.put("folders", fd)
        Store.write(FILE, o.toString(2))
    }

    // ------------------------------------------------------------- bookmarks

    fun add(
        url: String,
        title: String,
        description: String = "",
        nickname: String = "",
        folder: String = FOLDER_SPEED_DIAL
    ): Bookmark? {
        if (url.isBlank()) return null
        load()
        val cleanFolder = folder.ifBlank { FOLDER_SPEED_DIAL }
        if (!folders.contains(cleanFolder)) folders.add(cleanFolder)
        val existing = bookmarks.firstOrNull { it.url == url }
        if (existing != null) {
            existing.title = title.ifBlank { existing.title }
            if (description.isNotBlank()) existing.description = description
            if (nickname.isNotBlank()) existing.nickname = nickname
            existing.folder = cleanFolder
            save()
            return existing
        }
        val bookmark = Bookmark(
            id = newId(),
            url = url,
            title = title.ifBlank { url },
            description = description,
            nickname = nickname,
            folder = cleanFolder,
            createdAt = System.currentTimeMillis()
        )
        bookmarks.add(bookmark)
        save()
        return bookmark
    }

    fun update(bookmark: Bookmark) {
        load()
        if (!folders.contains(bookmark.folder)) folders.add(bookmark.folder)
        val index = bookmarks.indexOfFirst { it.id == bookmark.id }
        if (index >= 0) bookmarks[index] = bookmark else bookmarks.add(bookmark)
        save()
    }

    fun update(id: String, url: String, title: String) {
        load()
        val bookmark = bookmarks.firstOrNull { it.id == id } ?: return
        bookmark.url = url
        bookmark.title = title
        save()
    }

    fun delete(id: String): Boolean {
        load()
        val removed = bookmarks.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    fun deleteByUrl(url: String): Boolean {
        load()
        val removed = bookmarks.removeAll { it.url == url }
        if (removed) save()
        return removed
    }

    fun isBookmarked(url: String): Boolean {
        load()
        return bookmarks.any { it.url == url }
    }

    fun findByUrl(url: String): Bookmark? {
        load()
        return bookmarks.firstOrNull { it.url == url }
    }

    fun bookmarksIn(folder: String): List<Bookmark> {
        load()
        return bookmarks.filter { it.folder == folder }.sortedBy { it.createdAt }
    }

    fun search(query: String): List<Bookmark> {
        load()
        if (query.isBlank()) return bookmarks.toList()
        val q = query.lowercase()
        return bookmarks.filter { it.searchBlob().contains(q) }
    }

    // --------------------------------------------------------------- folders

    fun allFolders(): List<String> {
        load()
        normalizeFolders()
        val ordered = ArrayList<String>()
        if (folders.contains(FOLDER_SPEED_DIAL)) ordered.add(FOLDER_SPEED_DIAL)
        folders.filter { it != FOLDER_SPEED_DIAL }.sorted().forEach { ordered.add(it) }
        return ordered
    }

    fun addFolder(name: String): Boolean {
        load()
        val clean = name.trim()
        if (clean.isEmpty() || folders.any { it.equals(clean, true) }) return false
        folders.add(clean)
        save()
        return true
    }

    fun renameFolder(oldName: String, newName: String): Boolean {
        load()
        val clean = newName.trim()
        if (clean.isEmpty() || oldName == FOLDER_SPEED_DIAL) return false
        if (folders.any { it.equals(clean, true) && !it.equals(oldName, true) }) return false
        val index = folders.indexOfFirst { it.equals(oldName, true) }
        if (index < 0) return false
        folders[index] = clean
        bookmarks.filter { it.folder.equals(oldName, true) }.forEach { it.folder = clean }
        save()
        return true
    }

    fun deleteFolder(name: String): Boolean {
        load()
        if (name == FOLDER_SPEED_DIAL) return false
        folders.removeAll { it.equals(name, true) }
        bookmarks.filter { it.folder.equals(name, true) }.forEach { it.folder = FOLDER_SPEED_DIAL }
        save()
        return true
    }

    fun moveToFolder(bookmarkId: String, folder: String): Boolean {
        load()
        val bookmark = bookmarks.firstOrNull { it.id == bookmarkId } ?: return false
        if (!folders.contains(folder)) folders.add(folder)
        bookmark.folder = folder
        save()
        return true
    }

    // -------------------------------------------------------- saved groups

    fun bookmarkGroup(groupId: String, customName: String? = null): GroupSnapshot? {
        val snap = TabsRepository.snapshot(groupId) ?: return null
        if (snap.items.isEmpty()) return null
        snap.name = customName?.takeIf { it.isNotBlank() } ?: snap.name
        snapshots.add(snap)
        save()
        return snap
    }

    fun deleteSnapshot(id: String): Boolean {
        val removed = snapshots.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    fun restoreSnapshot(id: String): String? {
        val snap = snapshots.firstOrNull { it.id == id } ?: return "Saved group not found"
        val group = TabsRepository.createGroup(snap.name, snap.color)
        snap.items.forEach { item ->
            TabsRepository.addTab(group.id, item.url, item.title)
        }
        TabsRepository.selectGroup(group.id)
        return null
    }
}
