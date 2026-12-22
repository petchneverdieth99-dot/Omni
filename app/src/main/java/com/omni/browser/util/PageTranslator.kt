package com.omni.browser.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Translates the page that is already open, without opening a copy and without
 * sending the browser through translate.goog (a proxy page that some sites
 * answer with a reCAPTCHA / "unusual traffic" wall).
 *
 * How it works: the visible text nodes are read with a script, the text is sent
 * to Google's public translate endpoint in a few batches, and the translated
 * strings are written back into the same nodes. The original strings are kept in
 * the page so "Show original page" can put them back.
 */
object PageTranslator {

    private const val MAX_NODES = 240
    private const val MAX_BATCH_CHARS = 2600
    private val main = Handler(Looper.getMainLooper())

    private const val COLLECT_JS = """
(function () {
  try {
    if (!document.body) return '[]';
    if (window.__omni_tn_nodes) {
      for (var r = 0; r < window.__omni_tn_nodes.length; r++) {
        var rec = window.__omni_tn_nodes[r];
        try { if (rec && rec.orig != null && rec.node) rec.node.nodeValue = rec.orig; } catch (e) { }
      }
    }
    var skip = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, CODE: 1, PRE: 1, SVG: 1, CANVAS: 1, IFRAME: 1, HEAD: 1 };
    var out = [];
    var nodes = [];
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
    var node;
    while ((node = walker.nextNode()) && out.length < 240) {
      var parent = node.parentNode;
      if (!parent || skip[parent.nodeName]) continue;
      var raw = node.nodeValue;
      if (!raw) continue;
      var text = raw.trim();
      if (text.length < 2 || text.length > 600) continue;
      if (!/[A-Za-z\u00C0-\u024F\u0400-\u04FF\u0E00-\u0E7F]/.test(text)) continue;
      var style = null;
      try { style = window.getComputedStyle(parent); } catch (e) { }
      if (style && (style.visibility === 'hidden' || style.display === 'none')) continue;
      nodes.push({ node: node, orig: null });
      out.push({ i: out.length, t: text });
    }
    window.__omni_tn_nodes = nodes;
    return JSON.stringify(out);
  } catch (e) {
    return '[]';
  }
})()
"""

    /**
     * Translates [view] into [target] in place.
     * [onFinished] gets the number of text blocks that changed (0 = nothing found).
     */
    fun translate(context: Context, view: WebView, target: String, onFinished: (Int) -> Unit) {
        if (!runCatching { view.url != null }.getOrDefault(false)) {
            onFinished(0)
            return
        }
        try {
            view.evaluateJavascript(COLLECT_JS) { result ->
            val items = parseItems(result)
            if (items.isEmpty()) {
                onFinished(0)
                return@evaluateJavascript
            }
            val batches = buildBatches(items)
            Thread {
                val translated = LinkedHashMap<Int, String>()
                for (batch in batches) {
                    val joined = batch.joinToString("\n") { it.second }
                    val result = request(joined, target)
                    if (result.isNullOrBlank()) continue
                    val lines = result.split("\n")
                    if (lines.size == batch.size) {
                        batch.forEachIndexed { index, entry ->
                            val text = lines[index].trim()
                            if (text.isNotBlank() && text != entry.second) translated[entry.first] = text
                        }
                    } else if (batch.size == 1 && result.isNotBlank()) {
                        translated[batch[0].first] = result.trim()
                    }
                    Thread.sleep(120L)
                }
                main.post { apply(view, translated, onFinished) }
            }.start()
            }
        } catch (t: Throwable) {
            onFinished(0)
        }
    }

    /** Puts the original strings back into the page. */
    fun showOriginal(view: WebView) {
        try {
        view.evaluateJavascript(
            """
(function () {
  try {
    var nodes = window.__omni_tn_nodes || [];
    var restored = 0;
    for (var i = 0; i < nodes.length; i++) {
      var rec = nodes[i];
      if (rec && rec.orig != null && rec.node) {
        rec.node.nodeValue = rec.orig;
        restored++;
      }
    }
    window.__omni_tn_nodes = null;
    return restored;
  } catch (e) { return 0; }
})()
""",
            null
        )
        } catch (t: Throwable) {
            // the page is gone; there is nothing to restore
        }
    }

    private fun apply(view: WebView, translated: Map<Int, String>, onFinished: (Int) -> Unit) {
        if (translated.isEmpty()) {
            onFinished(0)
            return
        }
        val map = JSONObject()
        translated.forEach { (index, text) -> map.put(index.toString(), text) }
        val script = """
(function () {
  try {
    var map = $map;
    var nodes = window.__omni_tn_nodes || [];
    var changed = 0;
    for (var key in map) {
      if (!Object.prototype.hasOwnProperty.call(map, key)) continue;
      var rec = nodes[parseInt(key, 10)];
      if (!rec || !rec.node) continue;
      if (rec.orig == null) rec.orig = rec.node.nodeValue;
      rec.node.nodeValue = map[key];
      changed++;
    }
    return changed;
  } catch (e) { return 0; }
})()
"""
        view.evaluateJavascript(script) { result ->
            onFinished(result?.trim()?.toIntOrNull() ?: translated.size)
        }
    }

    private fun parseItems(result: String?): List<Pair<Int, String>> {
        if (result.isNullOrBlank() || result == "null") return emptyList()
        val decoded = try {
            val parsed = JSONTokener(result).nextValue()
            parsed as? String ?: ""
        } catch (t: Throwable) {
            ""
        }
        if (decoded.isBlank()) return emptyList()
        val items = ArrayList<Pair<Int, String>>()
        try {
            val array = JSONArray(decoded)
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val text = entry.optString("t")
                if (text.isNotBlank()) items.add(entry.optInt("i", i) to text)
            }
        } catch (t: Throwable) {
            return emptyList()
        }
        return items.take(MAX_NODES)
    }

    private fun buildBatches(items: List<Pair<Int, String>>): List<List<Pair<Int, String>>> {
        val batches = ArrayList<List<Pair<Int, String>>>()
        var current = ArrayList<Pair<Int, String>>()
        var size = 0
        for (item in items) {
            if (current.isNotEmpty() && size + item.second.length > MAX_BATCH_CHARS) {
                batches.add(current)
                current = ArrayList()
                size = 0
            }
            current.add(item)
            size += item.second.length + 1
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    private fun request(text: String, target: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = URL(
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto" +
                    "&tl=$target&dt=t&q=$encoded"
            )
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                requestMethod = "GET"
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
                )
            }
            val code = connection.responseCode
            if (code !in 200..299) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseTranslation(body)
        } catch (t: Throwable) {
            null
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    private fun parseTranslation(body: String): String? {
        return try {
            val root = JSONArray(body)
            val segments = root.optJSONArray(0) ?: return null
            val builder = StringBuilder()
            for (i in 0 until segments.length()) {
                val segment = segments.optJSONArray(i) ?: continue
                val piece = segment.optString(0)
                if (piece.isNotEmpty()) builder.append(piece)
            }
            builder.toString().ifBlank { null }
        } catch (t: Throwable) {
            null
        }
    }
}
