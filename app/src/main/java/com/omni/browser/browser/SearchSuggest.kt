package com.omni.browser.browser

import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 11.0: search suggestions for the address bar.
 *
 * Plain JVM code (no Android classes), so the unit tests can run it. The engine's own
 * suggestion service answers with `["typed words", ["suggestion", ...]]`. Engines without a
 * known service fall back to Google's, which answers in the same shape.
 */
object SearchSuggest {

    private const val TIMEOUT_MS = 2500
    private const val MAX_BYTES = 64 * 1024
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/125.0.0.0 Mobile Safari/537.36"

    /** The suggestion address for this engine and query. */
    fun endpointFor(engineId: String, query: String): String {
        val q = URLEncoder.encode(query, "UTF-8")
        return when (engineId) {
            "duckduckgo" -> "https://duckduckgo.com/ac/?q=$q&type=list"
            "bing" -> "https://www.bing.com/osjson.aspx?query=$q"
            else -> "https://suggestqueries.google.com/complete/search?client=firefox&q=$q"
        }
    }

    /** The suggestions in a response shaped like `["query", ["one", "two"]]`, without repeats. */
    fun parse(body: String): List<String> {
        return try {
            val list = JSONArray(body).optJSONArray(1) ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until list.length()) {
                val text = list.optString(i).trim()
                if (text.isNotEmpty() && out.none { it.equals(text, ignoreCase = true) }) out.add(text)
            }
            out
        } catch (t: Throwable) {
            emptyList()
        }
    }

    /**
     * Picks the candidates that match what was typed: the ones that START with it first, then
     * the ones that contain it, each group keeping its own order. Repeats (ignoring case) and
     * blank entries are dropped. A blank query keeps the candidates in their order.
     */
    fun rank(query: String, candidates: List<String>, limit: Int): List<String> {
        val q = query.trim().lowercase()
        val seen = HashSet<String>()
        val starts = ArrayList<String>()
        val contains = ArrayList<String>()
        for (candidate in candidates) {
            val text = candidate.trim()
            val key = text.lowercase()
            if (key.isEmpty() || !seen.add(key)) continue
            if (q.isEmpty() || key.startsWith(q)) {
                starts.add(text)
            } else if (key.contains(q)) {
                contains.add(text)
            }
        }
        return (starts + contains).take(limit.coerceAtLeast(0))
    }

    /**
     * Asks the engine for suggestions. Any failure (no network, a slow server, a bad answer)
     * gives an empty list: typing is never blocked by it. Call this on a background thread.
     */
    fun fetch(engineId: String, query: String): List<String> {
        if (query.isBlank()) return emptyList()
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(endpointFor(engineId, query)).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "application/json, text/javascript, */*;q=0.1")
            if (connection.responseCode !in 200..299) {
                emptyList()
            } else {
                val bytes = connection.inputStream.use { readLimited(it) }
                parse(String(bytes, Charsets.UTF_8))
            }
        } catch (t: Throwable) {
            emptyList()
        } finally {
            connection?.disconnect()
        }
    }

    private fun readLimited(stream: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (out.size() < MAX_BYTES) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
