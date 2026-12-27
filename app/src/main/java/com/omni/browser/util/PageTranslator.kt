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

    private const val MAX_NODES = 400
    private const val MAX_SINGLE_RETRIES = 40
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
    var skip = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, CODE: 1, PRE: 1, SVG: 1, CANVAS: 1, IFRAME: 1, HEAD: 1, INPUT: 1, SELECT: 1, OPTION: 1 };
    // inline elements sit inside a sentence: the sentence belongs to the block around them
    var inline = { A: 1, SPAN: 1, B: 1, I: 1, EM: 1, STRONG: 1, SMALL: 1, U: 1, MARK: 1, SUB: 1, SUP: 1, ABBR: 1, TIME: 1, Q: 1, CITE: 1, FONT: 1, S: 1, DEL: 1, INS: 1, BDI: 1, BDO: 1 };
    var letters = /[A-Za-z\u00C0-\u024F\u0370-\u03FF\u0400-\u04FF\u0E00-\u0E7F\u3040-\u30FF\u3400-\u9FFF\uAC00-\uD7AF]/;
    var nodes = [];
    var groups = [];
    var group = null;
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
    var node;
    while ((node = walker.nextNode())) {
      var parent = node.parentNode;
      if (!parent || skip[parent.nodeName]) continue;
      var raw = node.nodeValue;
      if (!raw || !raw.trim()) continue;
      var style = null;
      try { style = window.getComputedStyle(parent); } catch (e) { }
      if (style && (style.visibility === 'hidden' || style.display === 'none')) continue;
      var block = parent;
      var linked = false;
      while (block && block !== document.body && inline[block.nodeName]) {
        if (block.nodeName === 'A') linked = true;
        block = block.parentNode;
      }
      if (!block) block = document.body;
      if (!group || group.block !== block) {
        group = { block: block, linked: false, items: [] };
        groups.push(group);
      }
      if (linked) group.linked = true;
      nodes.push({ node: node, orig: null });
      group.items.push({ index: nodes.length - 1, text: raw.replace(/\s+/g, ' ').trim() });
    }
    // a block of text is one unit, so its sentence is translated whole; a block with links keeps
    // each piece on its own, so no link loses its words
    var units = [];
    for (var g = 0; g < groups.length; g++) {
      var items = groups[g].items;
      if (!groups[g].linked) {
        var joined = items.map(function (p) { return p.text; }).join(' ').trim();
        if (joined) units.push({ idx: items.map(function (p) { return p.index; }), text: joined });
      } else {
        for (var k = 0; k < items.length; k++) {
          units.push({ idx: [items[k].index], text: items[k].text });
        }
      }
    }
    window.__omni_tn_nodes = nodes;
    window.__omni_units = [];
    var out = [];
    for (var u = 0; u < units.length && out.length < 400; u++) {
      var text = units[u].text;
      if (text.length < 2 || text.length > 1500 || !letters.test(text)) continue;
      window.__omni_units.push(units[u].idx);
      out.push({ i: window.__omni_units.length - 1, t: text });
    }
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
            view.evaluateJavascript(COLLECT_JS) { collected ->
                val items = parseItems(collected)
                if (items.isEmpty()) {
                    onFinished(0)
                    return@evaluateJavascript
                }
                val batches = buildBatches(items)
                Thread {
                    val translated = LinkedHashMap<Int, String>()
                    for (batch in batches) {
                        val joined = batch.joinToString("\n") { it.second }
                        val answer = request(joined, target)
                        val lines = answer?.split("\n")
                        if (answer == null) {
                            // the network gave no answer for this batch: it stays as it is
                        } else if (batch.size == 1) {
                            val one = answer.trim()
                            if (one.isNotBlank() && one != batch[0].second) translated[batch[0].first] = one
                        } else if (lines != null && lines.size == batch.size) {
                            batch.forEachIndexed { index, entry ->
                                val line = lines[index].trim()
                                if (line.isNotBlank() && line != entry.second) translated[entry.first] = line
                            }
                        } else {
                            // the lines did not line up: each block goes alone, so each sentence
                            // keeps its own context and reads naturally
                            for (entry in batch.take(MAX_SINGLE_RETRIES)) {
                                val one = request(entry.second, target)?.trim()
                                if (!one.isNullOrBlank() && one != entry.second) translated[entry.first] = one
                                Thread.sleep(80L)
                            }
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
    var units = window.__omni_units || [];
    var changed = 0;
    for (var key in map) {
      if (!Object.prototype.hasOwnProperty.call(map, key)) continue;
      var idx = units[parseInt(key, 10)];
      if (!idx || !idx.length) continue;
      for (var k = 0; k < idx.length; k++) {
        var rec = nodes[idx[k]];
        if (rec && rec.node && rec.orig == null) rec.orig = rec.node.nodeValue;
      }
      var first = nodes[idx[0]];
      if (!first || !first.node) continue;
      first.node.nodeValue = map[key];
      for (var j = 1; j < idx.length; j++) {
        var other = nodes[idx[j]];
        if (other && other.node) other.node.nodeValue = '';
      }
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
