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

    val groups = mutableListOf<TabGroup>()
    val tabs = mutableListOf<BrowserTab>()

    var activeGroupId: String = ""
    var activeTabId: String = ""

    /** Remembers the tab that was visible in every group ("" = ungrouped tabs). */
    val lastTabByGroup = LinkedHashMap<String, String>()

    private var loaded = false

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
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
        loaded = false
        load()
    }

    fun save() {
        val o = JSONObject()
        val groupArray = JSONArray()
        groups.forEach { groupArray.put(it.toJson()) }
        val tabArray = JSONArray()
        tabs.forEach { tabArray.put(it.toJson()) }
        o.put("groups", groupArray)
        o.put("tabs", tabArray)
        o.put("activeGroupId", activeGroupId)
        o.put("activeTabId", activeTabId)
        val last = JSONObject()
        lastTabByGroup.forEach { (groupId, tabId) -> last.put(groupId, tabId) }
        o.put("lastTabs", last)
        Store.write(FILE, o.toString(2))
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
