package com.omni.browser.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Storage for the per-site element rules. Rules are plain JSON, scoped to a
 * host, easy to inspect and easy to delete.
 */
object RulesRepository {

    private const val FILE = "rules.json"

    val rules = mutableListOf<SiteRule>()

    private var loaded = false
    private val lock = Any()

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 12)

    fun load() {
        if (loaded) return
        loaded = true
        val raw = Store.read(FILE)
        if (raw.isBlank()) return
        try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("rules") ?: JSONArray()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { rules.add(SiteRule.fromJson(it)) }
            }
        } catch (t: Throwable) {
            rules.clear()
        }
    }

    /**
     * 7.0: neutralises the rules the deleted element editor left behind.
     *
     * 6.0/6.1 shipped an in-page editor that wrote "Edit <tag>" / "Remove <tag>"
     * rules with an accent-coloured outline. The editor is gone, but those rules
     * were still applied on every page load — which is what kept drawing a
     * coloured frame over a site's logo (nhentai was the one that got reported)
     * and, when the rule also moved or resized the element, could swallow the
     * page's scrolling.
     *
     * The rules are not deleted: they are disabled once, so the reader can still
     * see them in Element rules and turn one back on deliberately.
     *
     * @return how many rules were disabled.
     */
    fun retireEditorRules(): Int {
        load()
        var changed = 0
        rules.forEach { rule ->
            if (!rule.enabled) return@forEach
            val label = rule.label
            val fromEditor = label.startsWith("Edit <") || label.startsWith("Remove <")
            if (!fromEditor) return@forEach
            val looksLikeFrame = rule.cssText.isBlank() ||
                rule.cssText.contains("outline", true) ||
                rule.cssText.contains("border", true) ||
                rule.dx != 0 || rule.dy != 0 || rule.width > 0 || rule.height > 0
            if (!looksLikeFrame) return@forEach
            rule.enabled = false
            changed++
        }
        if (changed > 0) {
            save()
            ChangeBus.rulesChanged()
        }
        return changed
    }

    fun reload() {
        synchronized(lock) {
            rules.clear()
            loaded = false
        }
        load()
    }

    fun save() {
        synchronized(lock) {
            val arr = JSONArray()
            rules.forEach { arr.put(it.toJson()) }
            val o = JSONObject().put("rules", arr)
            Store.write(FILE, o.toString(2))
        }
    }

    fun find(id: String): SiteRule? = rules.firstOrNull { it.id == id }

    /**
     * Adds a rule, or merges into an existing rule that targets the exact same
     * element on the same site, so repeated "hide" taps do not pile up.
     */
    fun upsert(rule: SiteRule, mergeActions: Boolean = true): SiteRule {
        load()
        if (!mergeActions) {
            rule.id = rule.id.ifEmpty { newId() }
            if (rule.createdAt == 0L) rule.createdAt = System.currentTimeMillis()
            rules.add(rule)
            save()
            return rule
        }
        val existing = rules.firstOrNull {
            it.site.equals(rule.site, ignoreCase = true) &&
                it.matchType == rule.matchType &&
                it.targetId == rule.targetId &&
                it.selector == rule.selector
        }
        if (existing == null) {
            rule.id = rule.id.ifEmpty { newId() }
            if (rule.createdAt == 0L) rule.createdAt = System.currentTimeMillis()
            rules.add(rule)
            save()
            return rule
        }
        existing.label = rule.label.ifBlank { existing.label }
        existing.hide = existing.hide || rule.hide
        existing.remove = existing.remove || rule.remove
        if (rule.text.isNotEmpty()) existing.text = rule.text
        if (rule.cssText.isNotEmpty()) existing.cssText = rule.cssText
        if (rule.dx != 0) existing.dx = rule.dx
        if (rule.dy != 0) existing.dy = rule.dy
        if (rule.width > 0) existing.width = rule.width
        if (rule.height > 0) existing.height = rule.height
        if (rule.sourceUrl.isNotEmpty()) existing.sourceUrl = rule.sourceUrl
        existing.enabled = true
        save()
        return existing
    }

    fun update(rule: SiteRule) {
        val index = rules.indexOfFirst { it.id == rule.id }
        if (index >= 0) rules[index] = rule else rules.add(rule)
        save()
    }

    fun delete(id: String): Boolean {
        val removed = rules.removeAll { it.id == id }
        if (removed) save()
        return removed
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val rule = find(id) ?: return
        rule.enabled = enabled
        save()
    }

    fun clearSite(site: String): Int {
        val before = rules.size
        rules.removeAll { it.site.equals(site, ignoreCase = true) }
        val removed = before - rules.size
        if (removed > 0) save()
        return removed
    }

    fun clearAll(): Int {
        val count = rules.size
        rules.clear()
        save()
        return count
    }

    fun enabledRulesFor(url: String): List<SiteRule> {
        load()
        val host = try {
            android.net.Uri.parse(url).host ?: ""
        } catch (t: Throwable) {
            ""
        }
        if (host.isBlank()) return emptyList()
        return rules.filter { it.enabled && siteMatches(it.site, host) }
    }

    /** Groups rules by site for the rules screen. */
    fun grouped(): LinkedHashMap<String, MutableList<SiteRule>> {
        load()
        val map = LinkedHashMap<String, MutableList<SiteRule>>()
        rules.sortedBy { it.site.lowercase() }.forEach { rule ->
            map.getOrPut(rule.site.ifBlank { "(unknown site)" }) { mutableListOf() }.add(rule)
        }
        return map
    }

    /**
     * A rule saved for "youtube.com" also applies to "m.youtube.com" and
     * "www.youtube.com"; a rule saved for "www.youtube.com" applies to that
     * exact host.
     */
    fun siteMatches(ruleSite: String, host: String): Boolean {
        val a = ruleSite.lowercase().removePrefix("www.")
        val b = host.lowercase().removePrefix("www.")
        if (a.isEmpty() || b.isEmpty()) return false
        return b == a || b.endsWith(".$a")
    }
}
