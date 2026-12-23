package com.omni.browser.data

import org.json.JSONArray

/**
 * Per-site "Request desktop site".
 *
 * Chrome remembers the choice per host; 5.0 does the same. A host in this list
 * always gets the desktop user agent, every other host keeps the mobile one, and
 * the global switch in settings is still available as "desktop for everything".
 */
object DesktopSitesRepository {

    private const val FILE = "desktop_sites.json"

    private val hosts = LinkedHashSet<String>()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val host = array.optString(i, "").trim().lowercase()
                if (host.isNotEmpty()) hosts.add(host)
            }
        } catch (t: Throwable) {
            hosts.clear()
        }
    }

    fun reload() {
        hosts.clear()
        loaded = false
        load()
    }

    fun save() {
        Store.write(FILE, JSONArray(hosts.toList()).toString(2))
    }

    fun isDesktop(host: String): Boolean {
        if (host.isBlank()) return false
        load()
        return hosts.contains(host.lowercase())
    }

    fun set(host: String, desktop: Boolean) {
        if (host.isBlank()) return
        load()
        val key = host.lowercase()
        if (desktop) hosts.add(key) else hosts.remove(key)
        save()
    }

    /** Returns the new state for [host]. */
    fun toggle(host: String): Boolean {
        if (host.isBlank()) return false
        load()
        val next = !hosts.contains(host.lowercase())
        set(host, next)
        return next
    }

    fun clear() {
        load()
        hosts.clear()
        save()
    }

    fun count(): Int {
        load()
        return hosts.size
    }

    fun all(): List<String> {
        load()
        return hosts.toList()
    }
}
