package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Web panels: mobile-sized websites pinned next to the main tab, so a chat app,
 * a notes app or a social feed stays one tap away while browsing.
 *
 * They share the same cookie jar as the tabs, so a site you signed in to in a tab
 * is already signed in inside its panel.
 */
object WebPanelsRepository {

    private const val FILE = "web_panels.json"

    data class Panel(
        var id: String = "",
        var title: String = "",
        var url: String = ""
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("url", url)
        }

        companion object {
            fun fromJson(o: JSONObject) = Panel(
                id = o.optString("id"),
                title = o.optString("title"),
                url = o.optString("url")
            )
        }
    }

    val panels = mutableListOf<Panel>()
    private var loaded = false

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isNotBlank()) {
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { panels.add(Panel.fromJson(it)) }
                }
            } catch (t: Throwable) {
                panels.clear()
            }
        }
        if (panels.isEmpty()) {
            panels.add(Panel(newId(), "ChatGPT", "https://chatgpt.com/"))
            panels.add(Panel(newId(), "WhatsApp", "https://web.whatsapp.com/"))
            panels.add(Panel(newId(), "X", "https://x.com/"))
            panels.add(Panel(newId(), "Keep", "https://keep.google.com/"))
            save()
        }
    }

    fun reload() {
        panels.clear()
        loaded = false
        load()
    }

    fun save() {
        val array = JSONArray()
        panels.forEach { array.put(it.toJson()) }
        Store.write(FILE, array.toString(2))
    }

    fun add(url: String, title: String): Panel? {
        if (!url.startsWith("http")) return null
        load()
        panels.firstOrNull { it.url == url }?.let { return it }
        val panel = Panel(newId(), title.ifBlank { AvatarsHost.of(url) }, url)
        panels.add(panel)
        save()
        return panel
    }

    fun remove(id: String): Boolean {
        load()
        val removed = panels.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    fun rename(id: String, title: String) {
        load()
        val panel = panels.firstOrNull { it.id == id } ?: return
        if (title.isNotBlank()) panel.title = title.trim()
        save()
    }

    /** Tiny helper so this data class stays free of Android imports. */
    private object AvatarsHost {
        fun of(url: String): String {
            val host = try {
                java.net.URI(url).host ?: url
            } catch (t: Throwable) {
                url
            }
            return host.removePrefix("www.")
        }
    }
}
