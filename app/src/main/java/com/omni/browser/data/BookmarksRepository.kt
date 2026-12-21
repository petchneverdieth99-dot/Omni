package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Bookmarks plus saved ("bookmarked") tab groups. */
object BookmarksRepository {

    private const val FILE = "bookmarks.json"

    val bookmarks = mutableListOf<Bookmark>()
    val snapshots = mutableListOf<GroupSnapshot>()

    private var loaded = false

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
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
        } catch (t: Throwable) {
            bookmarks.clear()
            snapshots.clear()
        }
    }

    fun reload() {
        bookmarks.clear()
        snapshots.clear()
        loaded = false
        load()
    }

    fun save() {
        val o = JSONObject()
        val bm = JSONArray()
        bookmarks.forEach { bm.put(it.toJson()) }
        val sn = JSONArray()
        snapshots.forEach { sn.put(it.toJson()) }
        o.put("bookmarks", bm)
        o.put("snapshots", sn)
        Store.write(FILE, o.toString(2))
    }

    fun add(url: String, title: String): Bookmark? {
        if (url.isBlank()) return null
        val existing = bookmarks.firstOrNull { it.url == url }
        if (existing != null) {
            existing.title = title.ifBlank { existing.title }
            save()
            return existing
        }
        val bookmark = Bookmark(
            id = newId(),
            url = url,
            title = title.ifBlank { url },
            createdAt = System.currentTimeMillis()
        )
        bookmarks.add(bookmark)
        save()
        return bookmark
    }

    fun update(id: String, url: String, title: String) {
        val bookmark = bookmarks.firstOrNull { it.id == id } ?: return
        bookmark.url = url
        bookmark.title = title
        save()
    }

    fun delete(id: String): Boolean {
        val removed = bookmarks.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    fun isBookmarked(url: String): Boolean = bookmarks.any { it.url == url }

    fun deleteByUrl(url: String): Boolean {
        val removed = bookmarks.removeAll { it.url == url }
        if (removed) save()
        return removed
    }

    /** Freeze a live tab group into a restorable snapshot. */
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

    /** Recreates the saved group (and its tabs) as a fresh live group. */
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
