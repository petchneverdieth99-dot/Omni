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

    /** 19.0: the longest text in one request; longer text is cut at sentence ends. */
    private const val MAX_CHUNK_CHARS = 3000
    /** 19.0: short blocks share one request, up to this many characters. */
    private const val MAX_BATCH_CHARS = 2800
    /** 21.0: the longest text sent in the address itself (the fallback when POST fails). */
    private const val MAX_GET_CHARS = 1200
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
    private val sentenceEnd = Regex("[.!?。！？]\\s+")
    /** 19.0: each translation run has a number; a newer run (or Show original) stops the older one. */
    @Volatile private var runCounter = 0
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
    for (var u = 0; u < units.length; u++) {
      var text = units[u].text;
      if (text.length < 2 || !letters.test(text)) continue;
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
        val run = ++runCounter
        try {
            view.evaluateJavascript(COLLECT_JS) { collected ->
                val items = parseItems(collected)
                if (items.isEmpty()) {
                    onFinished(0)
                    return@evaluateJavascript
                }
                val batches = buildBatches(items)
                Thread {
                    var total = 0
                    var failed = 0
                    for (batch in batches) {
                        // a newer run, a reload or Show original has taken over: this run stops
                        if (run != runCounter) return@Thread
                        val translated = translateBatch(batch, target)
                        if (translated == null) {
                            failed++
                            continue
                        }
                        if (translated.isEmpty()) continue
                        total += translated.size
                        // each batch shows on the page as soon as it is ready
                        main.post { if (run == runCounter) apply(view, translated) { _ -> } }
                    }
                    // nothing came back because the service failed: that is not "nothing to translate"
                    val outcome = if (total == 0 && failed > 0) -1 else total
                    main.post { if (run == runCounter) onFinished(outcome) }
                }.start()
            }
        } catch (t: Throwable) {
            onFinished(0)
        }
    }

    /** Translates one batch. Blocks that come back out of step are translated one by one. */
    /** Translates one batch. null when the service did not answer at all. */
    private fun translateBatch(batch: List<Pair<Int, String>>, target: String): Map<Int, String>? {
        val out = LinkedHashMap<Int, String>()
        if (batch.size == 1) {
            val (index, text) = batch[0]
            val one = translateText(text, target) ?: return null
            if (one != text) out[index] = one
            return out
        }
        val joined = batch.joinToString("\n") { it.second }
        var answer = request(joined, target)
        if (answer == null) {
            Thread.sleep(600L)
            answer = request(joined, target)
        }
        if (answer == null) return null
        val lines = answer.split("\n")
        if (lines.size == batch.size) {
            batch.forEachIndexed { i, entry ->
                val line = lines[i].trim()
                if (line.isNotBlank() && line != entry.second) out[entry.first] = line
            }
        } else {
            // the lines did not line up: each block goes alone, so each one keeps its own context
            var answered = 0
            for ((index, text) in batch) {
                val one = translateText(text, target) ?: continue
                answered++
                if (one != text) out[index] = one
            }
            if (answered == 0) return null
        }
        return out
    }

    /** One block of text. A block longer than one request is cut at sentence ends and joined again. */
    private fun translateText(text: String, target: String): String? {
        if (text.length <= MAX_CHUNK_CHARS) {
            val result = request(text, target)?.trim()
            return if (result.isNullOrBlank()) null else result
        }
        val pieces = ArrayList<String>()
        for (part in splitLong(text)) {
            val piece = request(part, target)?.trim()
            pieces.add(if (piece.isNullOrBlank()) part else piece)
        }
        return pieces.joinToString(" ")
    }

    private fun splitLong(text: String): List<String> {
        val parts = ArrayList<String>()
        var rest = text.trim()
        while (rest.length > MAX_CHUNK_CHARS) {
            val window = rest.substring(0, MAX_CHUNK_CHARS)
            val sentence = sentenceEnd.findAll(window).lastOrNull()
            val space = window.lastIndexOf(' ')
            val cut = when {
                sentence != null -> sentence.range.last + 1
                space > MAX_CHUNK_CHARS / 2 -> space
                else -> MAX_CHUNK_CHARS
            }
            parts.add(rest.substring(0, cut).trim())
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) parts.add(rest)
        return parts
    }

    /** Puts the original strings back into the page. */
    fun showOriginal(view: WebView) {
        runCounter++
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
        return items
    }

    private fun buildBatches(items: List<Pair<Int, String>>): List<List<Pair<Int, String>>> {
        val batches = ArrayList<List<Pair<Int, String>>>()
        var current = ArrayList<Pair<Int, String>>()
        var size = 0
        for (item in items) {
            val length = item.second.length
            if (length > MAX_CHUNK_CHARS) {
                if (current.isNotEmpty()) {
                    batches.add(current)
                    current = ArrayList()
                    size = 0
                }
                batches.add(listOf(item))
                continue
            }
            if (current.isNotEmpty() && size + length > MAX_BATCH_CHARS) {
                batches.add(current)
                current = ArrayList()
                size = 0
            }
            current.add(item)
            size += length + 1
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    /** One request to Google's public endpoint: POST first, then the address itself as a fallback. */
    private fun request(text: String, target: String): String? =
        fetch(text, target, post = true) ?: fetch(text, target, post = false)

    private fun fetch(text: String, target: String, post: Boolean): String? {
        if (!post && text.length > MAX_GET_CHARS) return null
        var connection: HttpURLConnection? = null
        return try {
            val base = "https://translate.googleapis.com/translate_a/single"
            val form = "client=gtx&sl=auto&tl=" + URLEncoder.encode(target, "UTF-8") +
                "&dt=t&q=" + URLEncoder.encode(text, "UTF-8")
            connection = (URL(if (post) base else "$base?$form").openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                requestMethod = if (post) "POST" else "GET"
                if (post) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                }
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (post) connection.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode !in 200..299) return null
            val raw = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseTranslation(raw)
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
