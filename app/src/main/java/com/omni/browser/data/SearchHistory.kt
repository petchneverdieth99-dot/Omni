package com.omni.browser.data

import com.omni.browser.browser.SearchSuggest
import org.json.JSONArray
import org.json.JSONObject

/**
 * 11.0: the words the reader searched for in the address bar, newest first. A search in an
 * incognito group is never kept (the caller checks that before recording).
 */
object SearchHistoryRepository {

    private const val FILE = "search_history.json"
    private const val MAX_ENTRIES = 200
    private const val MAX_LENGTH = 200

    private val entries = ArrayList<Entry>()
    private var loaded = false

    private class Entry(val query: String, val at: Long)

    private fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val query = item.optString("q").trim()
                if (query.isNotEmpty()) entries.add(Entry(query, item.optLong("at")))
            }
        } catch (t: Throwable) {
            entries.clear()
        }
    }

    private fun save() {
        val array = JSONArray()
        entries.take(MAX_ENTRIES).forEach { entry ->
            array.put(JSONObject().put("q", entry.query).put("at", entry.at))
        }
        Store.write(FILE, array.toString())
    }

    /** Remembers a search. A repeat moves to the top instead of being kept twice. */
    fun record(query: String) {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        if (clean.length < 2 || clean.length > MAX_LENGTH) return
        load()
        entries.removeAll { it.query.equals(clean, ignoreCase = true) }
        entries.add(0, Entry(clean, System.currentTimeMillis()))
        while (entries.size > MAX_ENTRIES) entries.removeAt(entries.size - 1)
        save()
    }

    /** The remembered searches that match [query] (the newest ones when it is blank). */
    fun matching(query: String, limit: Int): List<String> {
        load()
        return SearchSuggest.rank(query, entries.map { it.query }, limit)
    }

    fun delete(query: String) {
        load()
        entries.removeAll { it.query.equals(query, ignoreCase = true) }
        save()
    }

    fun clear(): Int {
        load()
        val count = entries.size
        entries.clear()
        save()
        return count
    }
}
