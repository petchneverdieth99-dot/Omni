package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Tabs and tab groups.
 *
 * Tabs are stored as lightweight records (url + title), the WebViews are
 * rebuilt when a tab is shown. This keeps the persisted state small and lets
 * the app restore tabs after a restart, an update, or after Android killed the
 * process in the background.
 */
object TabsRepository {

    private const val FILE = "tabs.json"

    /** The window the app opens with. Its tabs stay in [FILE], as they always were. */
    const val MAIN_WINDOW = "main"

    /**
     * 35.0: the tabs, groups and active tab of one window. Every window keeps its own, so a window
     * made with "New window" starts empty and never copies the tabs of the window it came from.
     * Cookies, history, bookmarks and settings are still shared: they belong to the browser.
     */
    private class Window(val id: String, val file: String) {
        val groups = mutableListOf<TabGroup>()
        val tabs = mutableListOf<BrowserTab>()
        var activeGroupId: String = ""
        var activeTabId: String = ""
        val lastTabByGroup = LinkedHashMap<String, String>()
        var loaded = false
    }

    private val windows = HashMap<String, Window>()
    private var current: Window = Window(MAIN_WINDOW, FILE).also { windows[MAIN_WINDOW] = it }

    /** The window the functions below read and change. Set by [useWindow]. */
    val currentWindowId: String get() = current.id

    /** The groups of the current window. */
    val groups: MutableList<TabGroup> get() = current.groups

    /** The tabs of the current window. */
    val tabs: MutableList<BrowserTab> get() = current.tabs

    var activeGroupId: String
        get() = current.activeGroupId
        set(value) { current.activeGroupId = value }

    var activeTabId: String
        get() = current.activeTabId
        set(value) { current.activeTabId = value }

    /** Remembers the tab that was visible in every group ("" = ungrouped tabs). */
    val lastTabByGroup: LinkedHashMap<String, String> get() = current.lastTabByGroup

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    /** A new id for a new window. */
    fun newWindowId(): String = "w" + newId()

    /**
     * Makes [id] the window the functions here act on. The window left is saved first. A window
     * seen before keeps its tabs in memory; a new one loads its own file (which is empty for a
     * window that was never used, so it starts with no tabs).
     */
    fun useWindow(id: String) {
        if (id == current.id) return
        save()
        current = windows.getOrPut(id) { Window(id, fileFor(id)) }
        load()
    }

    /** Saves a window's tabs whether or not it is the current one. */
    fun saveWindow(id: String) {
        val w = windows[id] ?: return
        if (w.loaded) write(w)
    }

    /**
     * A window that is closed: its tabs are dropped from memory and its file is deleted. The main
     * window is never dropped, so the app always has its own tabs.
     */
    fun discardWindow(id: String) {
        if (id == MAIN_WINDOW) return
        val w = windows.remove(id) ?: return
        Store.delete(w.file)
        if (current === w) current = windows.getValue(MAIN_WINDOW)
    }

    /** The file a window keeps its tabs in. */
    private fun fileFor(id: String): String = if (id == MAIN_WINDOW) FILE else "tabs-$id.json"

    /** What the window list shows for one window: its active tab's title and its tab count. */
    data class WindowSummary(val title: String, val tabCount: Int)

    /**
     * 37.0: the summary of any window. A window that is not in memory is read from its file, so the
     * list can show every window without loading it.
     */
    fun windowSummary(id: String): WindowSummary {
        val w = windows[id]
        val tabs: List<BrowserTab>
        val activeId: String
        if (w != null && w.loaded) {
            tabs = w.tabs
            activeId = w.activeTabId
        } else {
            val o = try {
                JSONObject(Store.read(fileFor(id)))
            } catch (t: Throwable) {
                JSONObject()
            }
            val array = o.optJSONArray("tabs") ?: JSONArray()
            tabs = (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { BrowserTab.fromJson(it) } }
            activeId = o.optString("activeTabId")
        }
        val active = tabs.firstOrNull { it.id == activeId }
        return WindowSummary(active?.title?.takeIf { it.isNotBlank() } ?: "New tab", tabs.size)
    }

    /**
     * 37.0: removes the saved tabs of windows that have no live task any more (closed from Recents,
     * or left behind by a killed process). [liveIds] must list every live window, the current one
     * included; the caller only passes a list it could read completely.
     */
    fun pruneClosedWindows(liveIds: Set<String>) {
        val files = Store.root().listFiles() ?: return
        for (f in files) {
            val name = f.name
            if (!name.startsWith("tabs-") || !name.endsWith(".json")) continue
            val id = name.removePrefix("tabs-").removeSuffix(".json")
            if (id == current.id || id in liveIds) continue
            windows.remove(id)
            Store.delete(name)
        }
    }

    fun load() {
        if (current.loaded) return
        current.loaded = true
        val raw = Store.read(current.file)
        if (raw.isBlank()) return
        try {
            val o = JSONObject(raw)
            val groupArray = o.optJSONArray("groups") ?: JSONArray()
            for (i in 0 until groupArray.length()) {
                val g = groupArray.optJSONObject(i) ?: continue
                groups.add(TabGroup.fromJson(g))
            }
            val tabArray = o.optJSONArray("tabs") ?: JSONArray()
            for (i in 0 until tabArray.length()) {
                val t = tabArray.optJSONObject(i) ?: continue
                val tab = BrowserTab.fromJson(t)
                if (groups.any { it.id == tab.groupId }) tabs.add(tab)
            }
            activeGroupId = o.optString("activeGroupId")
            activeTabId = o.optString("activeTabId")
            val last = o.optJSONObject("lastTabs")
            if (last != null) {
                val keys = last.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    lastTabByGroup[key] = last.optString(key)
                }
            }
        } catch (t: Throwable) {
            groups.clear()
            tabs.clear()
        }
        if (groups.none { it.id == activeGroupId }) {
            activeGroupId = groups.firstOrNull()?.id ?: ""
        }
        if (tabs.none { it.id == activeTabId }) {
            activeTabId = tabs.firstOrNull()?.id ?: ""
        }
    }

    fun reload() {
        groups.clear()
        tabs.clear()
        lastTabByGroup.clear()
        activeGroupId = ""
        activeTabId = ""
        current.loaded = false
        load()
    }

    /** Saves the current window. */
    fun save() = write(current)

    private fun write(w: Window) {
        val o = JSONObject()
        val groupArray = JSONArray()
        w.groups.forEach { groupArray.put(it.toJson()) }
        val tabArray = JSONArray()
        w.tabs.forEach { tabArray.put(it.toJson()) }
        o.put("groups", groupArray)
        o.put("tabs", tabArray)
        o.put("activeGroupId", w.activeGroupId)
        o.put("activeTabId", w.activeTabId)
        val last = JSONObject()
        w.lastTabByGroup.forEach { (groupId, tabId) -> last.put(groupId, tabId) }
        o.put("lastTabs", last)
        Store.write(w.file, o.toString(2))
    }

    // ---------------------------------------------------------------- lookup

    fun group(id: String): TabGroup? = groups.firstOrNull { it.id == id }

    fun tab(id: String): BrowserTab? = tabs.firstOrNull { it.id == id }

    fun activeTab(): BrowserTab? = tab(activeTabId)

    fun activeGroup(): TabGroup? = group(activeGroupId)

    fun tabsIn(groupId: String): List<BrowserTab> = tabs.filter { it.groupId == groupId }

    /** The name a group shows: its own name, or its tab count when it has no name. */
    fun labelOf(group: TabGroup): String =
        group.name.ifBlank { tabsIn(group.id).size.toString() }

    fun tabCount(): Int = tabs.size

    // ---------------------------------------------------------------- groups

    fun ensureDefaultGroup(): TabGroup {
        load()
        groups.firstOrNull()?.let { existing ->
            if (activeGroupId.isEmpty()) activeGroupId = existing.id
            return existing
        }
        val group = TabGroup(
            id = newId(),
            name = "Home",
            color = TabGroup.DEFAULT_COLOR,
            createdAt = System.currentTimeMillis()
        )
        groups.add(group)
        activeGroupId = group.id
        save()
        return group
    }

    /**
     * 14.0: a blank name is kept blank; the group then shows its tab count (see [labelOf]).
     */
    fun createGroup(name: String, color: Int, incognito: Boolean = false): TabGroup {
        val group = TabGroup(
            id = newId(),
            name = name.trim(),
            color = color,
            incognito = incognito,
            createdAt = System.currentTimeMillis()
        )
        groups.add(group)
        save()
        return group
    }

    fun renameGroup(id: String, name: String): String? {
        val group = group(id) ?: return "Group not found"
        if (group.locked) return "Group is locked — unlock it before renaming"
        if (name.isBlank()) return "Name cannot be empty"
        group.name = name.trim()
        save()
        return null
    }

    fun setGroupColor(id: String, color: Int): String? {
        val group = group(id) ?: return "Group not found"
        if (group.locked) return "Group is locked — unlock it before changing the colour"
        group.color = color
        save()
        return null
    }

    fun setGroupLocked(id: String, locked: Boolean): String? {
        val group = group(id) ?: return "Group not found"
        group.locked = locked
        save()
        return null
    }

    fun deleteGroup(id: String): String? {
        val group = group(id) ?: return "Group not found"
        if (group.locked) return "Group is locked — unlock it before deleting"
        tabs.removeAll { it.groupId == id }
        groups.remove(group)
        if (activeGroupId == id) {
            activeGroupId = groups.firstOrNull()?.id ?: ""
            activeTabId = tabs.firstOrNull { it.groupId == activeGroupId }?.id ?: ""
        }
        save()
        return null
    }

    // ------------------------------------------------------------------ tabs

    fun addTab(groupId: String, url: String, title: String = ""): BrowserTab {
        val group = group(groupId) ?: ensureDefaultGroup()
        val tab = BrowserTab(
            id = newId(),
            groupId = group.id,
            url = url,
            title = title,
            updatedAt = System.currentTimeMillis()
        )
        tabs.add(tab)
        save()
        return tab
    }

    /** Adds a tab right after [afterTabId], so it opens next to the current tab. */
    fun insertTab(groupId: String, afterTabId: String, url: String, title: String = ""): BrowserTab {
        load()
        val group = group(groupId) ?: ensureDefaultGroup()
        val tab = BrowserTab(
            id = newId(),
            groupId = group.id,
            url = url,
            title = title,
            updatedAt = System.currentTimeMillis()
        )
        val index = tabs.indexOfFirst { it.id == afterTabId }
        if (index >= 0) tabs.add(index + 1, tab) else tabs.add(tab)
        save()
        return tab
    }

    fun updateTab(id: String, url: String? = null, title: String? = null, touch: Boolean = true) {
        val tab = tab(id) ?: return
        if (url != null) tab.url = url
        if (title != null) tab.title = title
        if (touch) tab.updatedAt = System.currentTimeMillis()
        save()
    }

    /**
     * 7.0: pinning. A pinned tab stays first in its group, is never closed by
     * "close all", is never slept for memory and keeps its page alive in the
     * background (see MainActivity's keep-alive injection).
     */
    fun setPinned(id: String, pinned: Boolean): Boolean {
        val tab = tab(id) ?: return false
        tab.pinned = pinned
        if (pinned) {
            // Chrome puts pinned tabs at the front of the strip.
            tabs.remove(tab)
            val firstIndex = tabs.indexOfFirst { it.groupId == tab.groupId }
            if (firstIndex < 0) tabs.add(tab) else tabs.add(firstIndex, tab)
        }
        save()
        return true
    }

    fun pinnedTabs(): List<BrowserTab> = tabs.filter { it.pinned }

    fun closeTab(id: String): String? {
        val tab = tab(id) ?: return "Tab not found"
        val group = group(tab.groupId)
        if (group != null && group.locked) return "Group “${group.name}” is locked — unlock it to close tabs"
        val siblings = tabsIn(tab.groupId)
        val index = siblings.indexOfFirst { it.id == id }.coerceAtLeast(0)
        val nextInGroup = siblings.getOrNull(index + 1) ?: siblings.getOrNull(index - 1)
        tabs.remove(tab)
        if (activeTabId == id) {
            activeTabId = nextInGroup?.id
                ?: tabs.firstOrNull()?.id
                ?: ""
        }
        val active = tab(activeTabId)
        if (active != null) activeGroupId = active.groupId else if (groups.isNotEmpty()) activeGroupId = groups.first().id
        save()
        return null
    }

    fun closeAllInGroup(groupId: String): String? {
        val group = group(groupId) ?: return "Group not found"
        if (group.locked) return "Group is locked — unlock it first"
        // 7.0: pinned tabs survive "close all", like Chrome's pinned tabs.
        tabs.removeAll { it.groupId == groupId && !it.pinned }
        if (activeGroupId == groupId) {
            activeTabId = tabs.firstOrNull()?.id ?: ""
            activeGroupId = tab(activeTabId)?.groupId ?: groups.firstOrNull()?.id ?: ""
        }
        save()
        return null
    }

    fun moveTab(tabId: String, targetGroupId: String): String? {
        val tab = tab(tabId) ?: return "Tab not found"
        if (tab.groupId == targetGroupId) return "Tab is already in that group"
        val source = group(tab.groupId)
        val target = group(targetGroupId) ?: return "Target group not found"
        if (source?.locked == true) return "Source group “${labelOf(source)}” is locked"
        if (target.locked) return "Target group “${labelOf(target)}” is locked"
        tab.groupId = targetGroupId
        tab.updatedAt = System.currentTimeMillis()
        if (activeTabId == tabId) activeGroupId = targetGroupId
        save()
        return null
    }

    /**
     * 16.0: takes a tab out of its folder and leaves it open in the background: nothing is
     * selected, the page on screen does not change.
     */
    fun moveTabOutOfGroup(tabId: String): String? {
        val tab = tab(tabId) ?: return "Tab not found"
        if (tab.groupId.isEmpty()) return "Tab is not in a group"
        val source = group(tab.groupId)
        if (source?.locked == true) return "Source group “${labelOf(source)}” is locked"
        tab.groupId = ""
        tab.updatedAt = System.currentTimeMillis()
        if (activeTabId == tabId) activeGroupId = ""
        save()
        return null
    }

    /** Moves a tab to another position inside its own group (tab strip drag). */
    fun moveTabInGroup(tabId: String, targetIndex: Int): Boolean {
        load()
        val tab = tabs.firstOrNull { it.id == tabId } ?: return false
        val siblings = tabs.filter { it.groupId == tab.groupId }
        if (siblings.isEmpty()) return false
        val from = siblings.indexOfFirst { it.id == tabId }
        if (from < 0) return false
        val to = targetIndex.coerceIn(0, siblings.size - 1)
        if (to == from) return false
        val reordered = siblings.toMutableList()
        reordered.add(to, reordered.removeAt(from))
        var cursor = 0
        for (index in tabs.indices) {
            if (tabs[index].groupId == tab.groupId) {
                tabs[index] = reordered[cursor]
                cursor++
            }
        }
        save()
        return true
    }

    /**
     * 7.2: sets the order of one group in one go.
     *
     * The tab switcher drags a card and, on drop, hands the whole new order here —
     * one write, no chance of a half-applied move. Ids that are not in the group
     * are ignored, tabs missing from [orderedIds] keep their relative place at the
     * end, and nothing outside the group is touched.
     */
    fun reorderGroup(groupId: String, orderedIds: List<String>): Boolean {
        load()
        val siblings = tabs.filter { it.groupId == groupId }
        if (siblings.size < 2) return false
        val byId = siblings.associateBy { it.id }
        val reordered = ArrayList<BrowserTab>(siblings.size)
        orderedIds.forEach { id -> byId[id]?.let { tab -> if (!reordered.contains(tab)) reordered.add(tab) } }
        siblings.forEach { tab -> if (!reordered.contains(tab)) reordered.add(tab) }
        if (reordered.map { it.id } == siblings.map { it.id }) return false
        var cursor = 0
        for (index in tabs.indices) {
            if (tabs[index].groupId == groupId) {
                tabs[index] = reordered[cursor]
                cursor++
            }
        }
        save()
        return true
    }

    /** 7.2: the same one-write reorder for the tabs that live outside every group. */
    fun reorderLooseTabs(orderedIds: List<String>): Boolean = reorderGroup("", orderedIds)

    /** Moves a tab next to another tab, switching groups when needed. */
    fun moveTabNextTo(tabId: String, targetId: String): String? {
        load()
        val tab = tabs.firstOrNull { it.id == tabId } ?: return "Tab not found"
        val target = tabs.firstOrNull { it.id == targetId } ?: return "Tab not found"
        if (tab.id == target.id) return "Same tab"
        val source = group(tab.groupId)
        val destination = group(target.groupId) ?: return "Target group not found"
        if (source?.locked == true) return "Source group “${source.name}” is locked"
        if (destination.locked) return "Target group “${destination.name}” is locked"
        tab.groupId = target.groupId
        tab.updatedAt = System.currentTimeMillis()
        tabs.remove(tab)
        val index = tabs.indexOfFirst { it.id == target.id }
        if (index >= 0) tabs.add(index + 1, tab) else tabs.add(tab)
        if (activeTabId == tab.id) activeGroupId = tab.groupId
        save()
        return null
    }

    /** Merges every tab of [sourceId] into [targetId] and drops the empty group. */
    fun mergeGroups(sourceId: String, targetId: String): String? {
        load()
        if (sourceId == targetId) return "Same group"
        val source = group(sourceId) ?: return "Group not found"
        val target = group(targetId) ?: return "Group not found"
        if (source.locked || target.locked) return "A locked group cannot be merged"
        tabs.filter { it.groupId == sourceId }.forEach { it.groupId = targetId }
        groups.remove(source)
        if (activeGroupId == sourceId) activeGroupId = targetId
        save()
        return null
    }

    /** Recreates a tab that was just closed (undo). */
    fun restoreTab(groupId: String, url: String, title: String): BrowserTab {
        load()
        val group = if (groupId.isEmpty()) null else (group(groupId) ?: ensureDefaultGroup())
        val tab = BrowserTab(
            id = newId(),
            groupId = group?.id ?: "",
            url = url,
            title = title,
            updatedAt = System.currentTimeMillis()
        )
        tabs.add(tab)
        save()
        return tab
    }

    /**
     * 38.0: brings a closed tab back to where it was. [groupId] is "" for a loose tab, which stays loose.
     * A folder that no longer exists takes it into the default folder. It goes right after [afterTabId]
     * (the tab it followed), or to the end when that tab is gone. The pin is kept.
     */
    fun putBack(groupId: String, afterTabId: String, url: String, title: String, pinned: Boolean): BrowserTab {
        load()
        val folder = if (groupId.isEmpty() || group(groupId) != null) groupId else ensureDefaultGroup().id
        val tab = BrowserTab(
            id = newId(),
            groupId = folder,
            url = url,
            title = title,
            updatedAt = System.currentTimeMillis(),
            pinned = pinned
        )
        val index = tabs.indexOfFirst { it.id == afterTabId }
        if (index >= 0) tabs.add(index + 1, tab) else tabs.add(tab)
        save()
        return tab
    }

    fun selectTab(tabId: String): Boolean {
        val tab = tab(tabId) ?: return false
        activeTabId = tab.id
        activeGroupId = tab.groupId
        lastTabByGroup[tab.groupId] = tab.id
        save()
        return true
    }

    /** The tab that was last visible in [groupId], if it still exists. */
    fun lastTabIn(groupId: String): BrowserTab? {
        load()
        val id = lastTabByGroup[groupId] ?: return null
        val remembered = tabs.firstOrNull { it.id == id && it.groupId == groupId }
        return remembered
    }

    /** Tabs that are not inside any group. */
    fun ungroupedTabs(): List<BrowserTab> = tabs.filter { it.groupId.isEmpty() }

    fun addUngroupedTab(url: String, title: String = "New tab"): BrowserTab {
        load()
        val tab = BrowserTab(
            id = newId(),
            groupId = "",
            url = url,
            title = title,
            updatedAt = System.currentTimeMillis()
        )
        tabs.add(tab)
        save()
        return tab
    }

    /** Reorders tab groups (drag in the first row of the tab strip). */
    fun moveGroup(groupId: String, targetIndex: Int): Boolean {
        load()
        val from = groups.indexOfFirst { it.id == groupId }
        if (from < 0) return false
        val to = targetIndex.coerceIn(0, groups.size - 1)
        if (to == from) return false
        val group = groups.removeAt(from)
        groups.add(to, group)
        save()
        return true
    }

    fun selectGroup(groupId: String): Boolean {
        if (groupId.isNotEmpty() && group(groupId) == null) return false
        activeGroupId = groupId
        val remembered = lastTabIn(groupId)
        val target = remembered ?: tabsIn(groupId).firstOrNull()
        if (target != null) {
            activeTabId = target.id
            lastTabByGroup[groupId] = target.id
        }
        save()
        return true
    }

    /** Builds a frozen copy of a live group so it can be restored later. */
    fun snapshot(groupId: String): GroupSnapshot? {
        val group = group(groupId) ?: return null
        val snap = GroupSnapshot(
            id = newId(),
            name = group.name,
            color = group.color,
            createdAt = System.currentTimeMillis()
        )
        tabsIn(groupId).forEach { tab ->
            snap.items.add(SnapshotItem(tab.url, tab.title))
        }
        return snap
    }
}
