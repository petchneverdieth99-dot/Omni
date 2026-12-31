package com.omni.browser.data

import android.webkit.CookieManager
import com.omni.browser.browser.SiteIdentity
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * 30.6: the sites the reader stays signed in to, kept in the app's own store.
 *
 * A site is recorded when a normal tab finishes a page that carries a session-like cookie.
 * The record keeps the site's cookies itself, so they can be put back after the browser's
 * cookies are cleared (Settings > Clear cookies and cache). Clearing history never touches
 * them. Forgetting a site removes its record and its cookies.
 *
 * The file is app-private and is not part of a backup.
 */
object SignInRepository {

    private const val FILE = "sign-ins.json"
    private const val MAX_SITES = 300
    private const val REFRESH_MS = 60L * 60 * 1000
    private val sessionName =
        Regex("(?i)(sess|sid|auth|login|token|remember|uid|account|signin|logged|jwt|passport|member)")

    /** [host] is the host the cookies were read from; [cookies] maps cookie name to value. */
    class SignIn(val site: String, var host: String, var lastSeenAt: Long, val cookies: LinkedHashMap<String, String>)

    private val lock = Any()
    private val sites = LinkedHashMap<String, SignIn>()
    private var loaded = false

    private fun load() {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val raw = Store.read(FILE)
            if (raw.isBlank()) return
            try {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    val site = o.optString("site")
                    if (site.isBlank()) continue
                    val cookies = LinkedHashMap<String, String>()
                    o.optJSONObject("cookies")?.let { c ->
                        c.keys().forEach { key -> cookies[key] = c.optString(key) }
                    }
                    sites[site] = SignIn(site, o.optString("host", site), o.optLong("lastSeenAt"), cookies)
                }
            } catch (t: Throwable) {
                sites.clear()
            }
        }
    }

    private fun save() {
        val array = JSONArray()
        sites.values.forEach { s ->
            val cookies = JSONObject()
            s.cookies.forEach { (name, value) -> cookies.put(name, value) }
            array.put(
                JSONObject()
                    .put("site", s.site)
                    .put("host", s.host)
                    .put("lastSeenAt", s.lastSeenAt)
                    .put("cookies", cookies)
            )
        }
        Store.write(FILE, array.toString())
    }

    /** The signed-in sites, most recently used first. */
    fun all(): List<SignIn> {
        load()
        synchronized(lock) { return sites.values.sortedByDescending { it.lastSeenAt } }
    }

    fun sites(): List<String> {
        load()
        synchronized(lock) { return sites.keys.toList() }
    }

    fun count(): Int = sites().size

    private fun parse(cookieHeader: String?): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        cookieHeader?.split(';')?.forEach { pair ->
            val name = pair.substringBefore('=').trim()
            if (name.isNotEmpty() && pair.contains('=')) out[name] = pair.substringAfter('=').trim()
        }
        return out
    }

    /** Called when a normal tab finishes a page: a page with a session cookie is kept as a sign-in. */
    fun noteFrom(url: String) {
        val host = try {
            URI(url).host.orEmpty()
        } catch (t: Throwable) {
            ""
        }
        if (host.isBlank()) return
        val cookies = parse(CookieManager.getInstance().getCookie(url))
        if (cookies.isEmpty() || cookies.keys.none { sessionName.containsMatchIn(it) }) return
        val site = SiteIdentity.siteOf(host)
        load()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val known = sites[site]
            val changed = known == null || known.cookies != cookies || known.host != host
            if (!changed && now - known!!.lastSeenAt < REFRESH_MS) return
            val entry = known ?: SignIn(site, host, now, LinkedHashMap())
            entry.host = host
            entry.lastSeenAt = now
            entry.cookies.clear()
            entry.cookies.putAll(cookies)
            sites[site] = entry
            while (sites.size > MAX_SITES) sites.remove(sites.keys.first())
            save()
        }
    }

    /** Reads the live cookies of every saved site into the store, so the latest values are kept. */
    fun snapshot() {
        load()
        synchronized(lock) {
            var changed = false
            sites.values.forEach { s ->
                val live = parse(CookieManager.getInstance().getCookie("https://${s.host}"))
                if (live.isNotEmpty() && live.keys.any { sessionName.containsMatchIn(it) } && live != s.cookies) {
                    s.cookies.clear()
                    s.cookies.putAll(live)
                    changed = true
                }
            }
            if (changed) save()
        }
    }

    /**
     * Puts the saved cookies back where the browser does not have them: after a clear, or when
     * the app starts. A cookie the browser already holds is left as it is.
     */
    fun restoreMissing() {
        load()
        val manager = CookieManager.getInstance()
        val copies = synchronized(lock) { sites.values.map { Pair(it.host, it.cookies.toMap()) } }
        copies.forEach { (host, cookies) ->
            val url = "https://$host"
            val present = parse(manager.getCookie(url)).keys
            cookies.forEach { (name, value) ->
                if (name !in present) {
                    manager.setCookie(url, "$name=$value; Path=/; Secure; SameSite=None")
                }
            }
        }
        manager.flush()
    }

    /** Forgets a signed-in site: its record goes and its cookies are removed. */
    fun forget(site: String) {
        load()
        val host = synchronized(lock) {
            val h = sites[site]?.host
            sites.remove(site)
            save()
            h
        }
        expireCookies(site)
        if (host != null && host != site) expireHost(host)
    }

    /** Removes the cookies the browser holds for [site]: its host, its domain and its www. host. */
    fun expireCookies(site: String) {
        expireHost(site)
        expireHost("www.$site")
    }

    private fun expireHost(host: String) {
        try {
            val manager = CookieManager.getInstance()
            val expired = "Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
            val names = parse(manager.getCookie("https://$host")).keys
            for (name in names) {
                for (scheme in listOf("https://", "http://")) {
                    val url = scheme + host
                    manager.setCookie(url, "$name=; $expired")
                    manager.setCookie(url, "$name=; Domain=.$host; $expired")
                }
            }
            manager.flush()
        } catch (t: Throwable) {
            // a cookie that cannot be removed stays; nothing else is affected
        }
    }
}
