package com.omni.browser.data

import android.webkit.CookieManager
import com.omni.browser.browser.SiteIdentity
import org.json.JSONArray
import org.json.JSONObject

/**
 * 30.6: the sites the reader stays signed in to.
 *
 * Clearing history never removes sign-in cookies. A site is recorded when a normal tab finishes
 * a page that carries a session-like cookie. Each site can be forgotten from Settings, which
 * removes its cookies. Closing a private group removes only the cookies of sites visited in
 * private that are not signed-in sites and have no open normal tab.
 */
object SignInRepository {

    private const val FILE = "sign-ins.json"
    private const val MAX_SITES = 300
    private const val REFRESH_MS = 60L * 60 * 1000
    private val sessionName = Regex("(?i)(sess|sid|auth|login|token|remember|uid|account|signin|logged|jwt|passport|member)")

    data class SignIn(val site: String, val lastSeenAt: Long)

    private val lock = Any()
    private val sites = LinkedHashMap<String, SignIn>()
    private var loaded = false

    fun load() {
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
                    if (site.isNotBlank()) sites[site] = SignIn(site, o.optLong("lastSeenAt"))
                }
            } catch (t: Throwable) {
                sites.clear()
            }
        }
    }

    private fun save() {
        val array = JSONArray()
        sites.values.forEach { array.put(JSONObject().put("site", it.site).put("lastSeenAt", it.lastSeenAt)) }
        Store.write(FILE, array.toString())
    }

    /** The signed-in sites, most recently used first. */
    fun all(): List<SignIn> {
        load()
        synchronized(lock) {
            return sites.values.sortedByDescending { it.lastSeenAt }
        }
    }

    fun sites(): List<String> {
        load()
        synchronized(lock) {
            return sites.keys.toList()
        }
    }

    fun count(): Int = sites().size

    /** Called after a page of a normal tab finished loading, with the cookies the browser holds now. */
    fun noteFrom(url: String, cookies: String?) {
        if (cookies.isNullOrBlank()) return
        val signedIn = cookies.split(';').any { sessionName.containsMatchIn(it.substringBefore('=').trim()) }
        if (!signedIn) return
        val host = try {
            java.net.URI(url).host.orEmpty()
        } catch (t: Throwable) {
            ""
        }
        if (host.isBlank()) return
        val site = SiteIdentity.siteOf(host)
        load()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val known = sites[site]
            if (known != null && now - known.lastSeenAt < REFRESH_MS) return
            sites[site] = SignIn(site, now)
            while (sites.size > MAX_SITES) sites.remove(sites.keys.first())
            save()
        }
    }

    /** Forgets a signed-in site: it is removed from the list and its cookies are removed. */
    fun forget(site: String) {
        load()
        synchronized(lock) {
            sites.remove(site)
            save()
        }
        expireCookies(site)
    }

    /** Removes the cookies the browser holds for [site]: host-only, its domain, and its www. host. */
    fun expireCookies(site: String) {
        try {
            val manager = CookieManager.getInstance()
            val expired = "Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
            for (host in listOf(site, "www.$site")) {
                val names = manager.getCookie("https://$host")
                    ?.split(';')
                    ?.map { it.substringBefore('=').trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty()
                for (name in names) {
                    for (scheme in listOf("https://", "http://")) {
                        val url = scheme + host
                        manager.setCookie(url, "$name=; $expired")
                        manager.setCookie(url, "$name=; Domain=.$host; $expired")
                    }
                }
            }
            manager.flush()
        } catch (t: Throwable) {
            // a cookie that cannot be removed stays; nothing else is affected
        }
    }
}
