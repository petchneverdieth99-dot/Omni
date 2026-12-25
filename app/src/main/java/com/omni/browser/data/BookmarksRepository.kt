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
        val cleanFolder = normalizePath(folder).ifBlank { FOLDER_SPEED_DIAL }
        ensureFolderPath(cleanFolder)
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
        ensureFolderPath(bookmark.folder)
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

    fun bookmarksIn(folder: String): List<Bookmark> = sortedIn(folder)

    /** Bookmarks of one folder, ordered by that folder's sort mode. */
    fun sortedIn(folder: String): List<Bookmark> {
        load()
        val clean = normalizePath(folder)
        val list = bookmarks.filter { it.folder.equals(clean, true) }
        return applySort(list, UiPrefs.sortMode(clean))
    }

    fun applySort(list: List<Bookmark>, mode: String): List<Bookmark> = when (mode) {
        UiPrefs.SORT_AZ -> list.sortedBy { it.title.ifBlank { it.url }.lowercase() }
        UiPrefs.SORT_ZA -> list.sortedByDescending { it.title.ifBlank { it.url }.lowercase() }
        UiPrefs.SORT_NEW -> list.sortedByDescending { it.createdAt }
        UiPrefs.SORT_OLD -> list.sortedBy { it.createdAt }
        else -> list.sortedWith(compareBy({ it.order }, { it.createdAt }))
    }

    /** Saves a manual order (drag and drop) and switches the folder to manual. */
    fun reorderFolder(folder: String, orderedIds: List<String>) {
        load()
        var next = 0L
        orderedIds.forEach { id ->
            val bookmark = bookmarks.firstOrNull { it.id == id }
            if (bookmark != null) bookmark.order = next++
        }
        UiPrefs.setSortMode(folder, UiPrefs.SORT_MANUAL)
        save()
    }

    /** Bookmarks of a folder and of every folder below it. */
    fun bookmarksUnder(folder: String): List<Bookmark> {
        load()
        val clean = normalizePath(folder)
        if (clean.isBlank()) return bookmarks.toList()
        val prefix = "$clean/"
        return bookmarks.filter { it.folder.equals(clean, true) || it.folder.startsWith(prefix, true) }
    }

    fun deleteMany(ids: Collection<String>): Int {
        load()
        if (ids.isEmpty()) return 0
        val before = bookmarks.size
        bookmarks.removeAll { ids.contains(it.id) }
        val removed = before - bookmarks.size
        if (removed > 0) save()
        return removed
    }

    fun moveMany(ids: Collection<String>, folder: String): Int {
        load()
        val clean = normalizePath(folder).ifBlank { FOLDER_SPEED_DIAL }
        ensureFolderPath(clean)
        var moved = 0
        ids.forEach { id ->
            val bookmark = bookmarks.firstOrNull { it.id == id }
            if (bookmark != null) {
                bookmark.folder = clean
                moved++
            }
        }
        if (moved > 0) save()
        return moved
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

    /** Folders that are shown as chips on the homepage (top level only). */
    fun topLevelFolders(): List<String> {
        load()
        return allFolders().filter { !it.contains('/') }
    }

    fun normalizePath(path: String): String =
        path.split('/').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("/")

    fun parentOf(path: String): String {
        val clean = normalizePath(path)
        if (!clean.contains('/')) return ""
        return clean.substringBeforeLast('/')
    }

    fun labelOf(path: String): String {
        val clean = normalizePath(path)
        if (!clean.contains('/')) return clean
        return clean.substringAfterLast('/')
    }

    fun folderExists(path: String): Boolean {
        load()
        val clean = normalizePath(path)
        return folders.any { it.equals(clean, true) }
    }

    /** Adds every missing level of a path, e.g. "Work/Design/Logos". */
    fun ensureFolderPath(path: String) {
        load()
        val clean = normalizePath(path)
        if (clean.isEmpty()) return
        var current = ""
        var changed = false
        clean.split('/').forEach { segment ->
            current = if (current.isEmpty()) segment else "$current/$segment"
            if (folders.none { it.equals(current, true) }) {
                folders.add(current)
                changed = true
            }
        }
        if (changed) save()
    }

    /** Folders directly inside [parent] ("" means the root). */
    fun childFolders(parent: String): List<String> {
        load()
        val base = normalizePath(parent)
        val result = ArrayList<String>()
        if (base.isEmpty()) {
            listOf(FOLDER_SPEED_DIAL, FOLDER_BAR).forEach { result.add(it) }
            folders.filter { !it.contains('/') && it != FOLDER_SPEED_DIAL && it != FOLDER_BAR }
                .sorted()
                .forEach { result.add(it) }
            return result
        }
        val prefix = "$base/"
        folders.filter { it.startsWith(prefix, true) }
            .map { prefix + it.substring(prefix.length).substringBefore('/') }
            .distinct()
            .sorted()
            .forEach { result.add(it) }
        return result
    }

    fun countIn(folder: String): Int {
        load()
        val clean = normalizePath(folder)
        return bookmarks.count { it.folder.equals(clean, true) }
    }

    fun addFolder(name: String): Boolean = createFolder("", name) != null

    /** Creates a folder inside [parent]; returns the new path or null. */
    fun createFolder(parent: String, name: String): String? {
        load()
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/')) return null
        val base = normalizePath(parent)
        val path = if (base.isEmpty()) clean else "$base/$clean"
        if (folders.any { it.equals(path, true) }) return null
        ensureFolderPath(path)
        return path
    }

    fun renameFolder(oldName: String, newName: String): Boolean = renameFolderPath(oldName, newName)

    fun renameFolderPath(path: String, newName: String): Boolean {
        load()
        val clean = normalizePath(path)
        if (clean.isEmpty() || clean == FOLDER_SPEED_DIAL || clean == FOLDER_BAR) return false
        val name = newName.trim()
        if (name.isEmpty() || name.contains('/')) return false
        val parent = parentOf(clean)
        val target = if (parent.isEmpty()) name else "$parent/$name"
        if (folders.any { it.equals(target, true) && !it.equals(clean, true) }) return false
        val oldPrefix = "$clean/"
        val newPrefix = "$target/"
        val descendants = folders.filter { it.startsWith(oldPrefix, true) }
        descendants.forEach { folder ->
            val moved = newPrefix + folder.substring(oldPrefix.length)
            if (folders.none { it.equals(moved, true) }) folders.add(moved)
        }
        descendants.forEach { folders.remove(it) }
        val index = folders.indexOfFirst { it.equals(clean, true) }
        if (index >= 0) folders[index] = target else folders.add(target)
        bookmarks.forEach { bookmark ->
            if (bookmark.folder.equals(clean, true)) {
                bookmark.folder = target
            } else if (bookmark.folder.startsWith(oldPrefix, true)) {
                bookmark.folder = newPrefix + bookmark.folder.substring(oldPrefix.length)
            }
        }
        save()
        return true
    }

    fun deleteFolder(name: String): Boolean = deleteFolderTree(name)

    /** Deletes a folder, everything inside it and its nested folders. */
    fun deleteFolderTree(path: String): Boolean {
        load()
        val clean = normalizePath(path)
        if (clean.isEmpty() || clean == FOLDER_SPEED_DIAL || clean == FOLDER_BAR) return false
        val prefix = "$clean/"
        if (folders.none { it.equals(clean, true) || it.startsWith(prefix, true) }) return false
        folders.removeAll { it.equals(clean, true) || it.startsWith(prefix, true) }
        bookmarks.forEach { bookmark ->
            if (bookmark.folder.equals(clean, true) || bookmark.folder.startsWith(prefix, true)) {
                bookmark.folder = FOLDER_SPEED_DIAL
            }
        }
        save()
        return true
    }

    /** Moves a folder (with everything inside it) under another folder. */
    fun moveFolder(path: String, newParent: String): Boolean =
        transferFolder(path, newParent, labelOf(path), copy = false)

    /** Whether [path] is one of the two folders the app creates itself. */
    fun isBuiltIn(path: String): Boolean {
        val clean = normalizePath(path)
        return clean == FOLDER_SPEED_DIAL || clean == FOLDER_BAR
    }

    private fun joinPath(parent: String, name: String): String {
        val base = normalizePath(parent)
        return if (base.isEmpty()) name.trim() else "$base/${name.trim()}"
    }

    /** Whether a folder called [name] already exists directly inside [parent]. */
    fun folderNameTaken(parent: String, name: String): Boolean {
        load()
        val target = joinPath(parent, name)
        return folders.any { it.equals(target, true) }
    }

    /** The first free name in [parent] for a folder called [name]: "Name (2)", "Name (3)"... */
    fun uniqueFolderName(parent: String, name: String): String {
        var index = 2
        var candidate = "$name ($index)"
        while (folderNameTaken(parent, candidate)) {
            index++
            candidate = "$name ($index)"
        }
        return candidate
    }

    /**
     * Copies or moves a folder, with everything inside it, to [newParent] under the name [name].
     *
     * A moved folder keeps its bookmarks' ids and dates; only their paths change. A copied
     * folder gets new bookmark ids, so the two trees never share an entry. Returns false when
     * the move would make no sense: a folder into itself or into its own subtree, the same
     * place, a name that is taken there, or a built-in folder being moved.
     */
    fun transferFolder(path: String, newParent: String, name: String, copy: Boolean): Boolean {
        load()
        val source = normalizePath(path)
        if (source.isEmpty() || (!copy && isBuiltIn(source))) return false
        val parent = normalizePath(newParent)
        val leaf = name.trim()
        if (leaf.isEmpty() || leaf.contains('/')) return false
        if (parent == source || parent.startsWith("$source/", true)) return false
        val target = joinPath(parent, leaf)
        if (target.equals(source, true)) return false
        if (folders.any { it.equals(target, true) }) return false
        ensureFolderPath(parent)
        val oldPrefix = "$source/"
        val newPrefix = "$target/"
        fun mapped(value: String): String =
            if (value.equals(source, true)) target else newPrefix + value.substring(oldPrefix.length)
        val subtree = folders.filter { it.equals(source, true) || it.startsWith(oldPrefix, true) }
        val subtreeSet = subtree.toHashSet()
        val inside = bookmarks.filter { it.folder.equals(source, true) || it.folder.startsWith(oldPrefix, true) }
        if (!copy) {
            folders.removeAll { subtreeSet.contains(it) }
        }
        subtree.forEach { folder ->
            val next = mapped(folder)
            if (folders.none { it.equals(next, true) }) folders.add(next)
        }
        if (copy) {
            val now = System.currentTimeMillis()
            inside.forEach { bookmark ->
                bookmarks.add(bookmark.copy(id = newId(), folder = mapped(bookmark.folder), createdAt = now))
            }
        } else {
            inside.forEach { bookmark -> bookmark.folder = mapped(bookmark.folder) }
        }
        save()
        return true
    }

    /**
     * Copies bookmarks into [folder] under new ids and returns how many were copied. A copy
     * placed in the folder it came from gets " (copy)" after its title.
     */
    fun copyMany(ids: Collection<String>, folder: String): Int {
        load()
        if (ids.isEmpty()) return 0
        val clean = normalizePath(folder).ifBlank { FOLDER_SPEED_DIAL }
        ensureFolderPath(clean)
        val now = System.currentTimeMillis()
        val sources = bookmarks.filter { ids.contains(it.id) }
        sources.forEachIndexed { index, source ->
            val sameFolder = source.folder.equals(clean, true)
            bookmarks.add(
                source.copy(
                    id = newId(),
                    title = if (sameFolder) "${source.title} (copy)" else source.title,
                    folder = clean,
                    createdAt = now + index
                )
            )
        }
        if (sources.isNotEmpty()) save()
        return sources.size
    }

    fun renameBookmark(id: String, title: String): Boolean {
        load()
        val clean = title.trim()
        if (clean.isEmpty()) return false
        val bookmark = bookmarks.firstOrNull { it.id == id } ?: return false
        bookmark.title = clean
        save()
        return true
    }

    fun moveToFolder(bookmarkId: String, folder: String): Boolean {
        load()
        val bookmark = bookmarks.firstOrNull { it.id == bookmarkId } ?: return false
        val clean = normalizePath(folder).ifBlank { FOLDER_SPEED_DIAL }
        ensureFolderPath(clean)
        bookmark.folder = clean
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
