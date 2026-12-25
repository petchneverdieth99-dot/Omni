package com.omni.browser.data

import org.json.JSONObject

/** Small UI preferences that are not worth a full repository: per-folder sorts. */
object UiPrefs {

    private const val FILE = "uiprefs.json"

    const val SORT_MANUAL = "manual"
    const val SORT_AZ = "az"
    const val SORT_ZA = "za"
    const val SORT_NEW = "new"
    const val SORT_OLD = "old"

    val SORT_LABELS: List<Pair<String, String>> = listOf(
        SORT_AZ to "A → Z",
        SORT_ZA to "Z → A",
        SORT_NEW to "Newest first",
        SORT_OLD to "Oldest first",
        SORT_MANUAL to "Manual (drag to arrange)"
    )

    private val sortModes = HashMap<String, String>()
    private var gridOn = false
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val root = JSONObject(raw)
            gridOn = root.optBoolean("grid", false)
            val sorts = root.optJSONObject("sort") ?: JSONObject()
            val keys = sorts.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = sorts.optString(key, SORT_MANUAL)
                if (value.isNotBlank()) sortModes[key] = value
            }
        } catch (t: Throwable) {
            sortModes.clear()
        }
    }

    fun reload() {
        sortModes.clear()
        gridOn = false
        loaded = false
        load()
    }

    /** The bookmark manager shows a grid (true) or a list (false). */
    var gridView: Boolean
        get() {
            load()
            return gridOn
        }
        set(value) {
            load()
            gridOn = value
            save()
        }

    fun save() {
        val root = JSONObject()
        val sorts = JSONObject()
        sortModes.forEach { (key, value) -> sorts.put(key, value) }
        root.put("sort", sorts)
        root.put("grid", gridOn)
        Store.write(FILE, root.toString(2))
    }

    fun sortMode(folder: String): String {
        load()
        return sortModes[folder] ?: SORT_MANUAL
    }

    fun setSortMode(folder: String, mode: String) {
        load()
        sortModes[folder] = mode
        save()
    }

    fun labelFor(mode: String): String =
        SORT_LABELS.firstOrNull { it.first == mode }?.second ?: mode
}
