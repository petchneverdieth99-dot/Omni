package com.omni.browser.browser

import java.net.URI

/**
 * 9.0: addresses as the reader needs them. Plain JVM code (no Android classes), so the
 * unit tests can run it.
 */
object SiteIdentity {

    /** The longest address line the long-press header shows. */
    const val HEADER_MAX = 90

    /**
     * The address of an element as the reader sees it: host and path, plus the query,
     * without the scheme and without "www.". `https://www.youtube.com/watch?v=abc` becomes
     * `youtube.com/watch?v=abc`. Anything that is not a web address is shown as it is.
     */
    fun headerUrl(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val uri = URI(url)
            val host = uri.host?.removePrefix("www.") ?: return url.take(HEADER_MAX)
            val path = uri.rawPath.orEmpty()
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            val text = host + path + query
            if (text.length > HEADER_MAX) text.take(HEADER_MAX - 1) + "…" else text
        } catch (t: Throwable) {
            url.take(HEADER_MAX)
        }
    }

    /**
     * True when two addresses belong to the same site: the same host, or two hosts under
     * the same registrable name (`a.wtr-lab.com` and `wtr-lab.com`; `x.bbc.co.uk` and
     * `bbc.co.uk`). Addresses without a host are never the same site.
     */
    fun sameSite(a: String, b: String): Boolean {
        val first = hostOf(a) ?: return false
        val second = hostOf(b) ?: return false
        return siteOf(first) == siteOf(second)
    }

    private fun hostOf(url: String): String? = try {
        URI(url).host?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
    } catch (t: Throwable) {
        null
    }

    /** The registrable part of a host: the last two labels, or three for `co.uk` style names. */
    fun siteOf(host: String): String {
        if (host.contains(':') || host.all { it.isDigit() || it == '.' }) return host
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return parts.joinToString(".")
        val second = parts[parts.size - 2]
        val last = parts.last()
        return if (second.length <= 3 && last.length == 2) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }
}
