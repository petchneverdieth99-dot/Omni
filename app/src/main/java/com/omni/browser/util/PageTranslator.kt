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
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * 22.0: translates the page that is open, in place, for any site.
 *
 * The page does the reading. A script in the page collects every visible piece of text, and also
 * the placeholder, title, alt and label texts. It goes into open shadow roots and same-origin
 * frames. Each piece keeps its original, so "Show original" puts everything back. The pieces are
 * handed out in rounds, translated in parallel by Google's public translate endpoint, and written
 * back into the same text nodes, so links, images and the layout stay where they are. A
 * MutationObserver watches for text the page adds later (infinite feeds, single-page apps).
 *
 * Only the text is ever sent out, and only to the translate endpoint. A page whose text cannot be
 * reached (a cross-site frame, for example) is left as it is.
 */
object PageTranslator {

    private const val MAX_CHUNK_CHARS = 3000
    private const val MAX_BATCH_CHARS = 2800
    private const val MAX_GET_CHARS = 1200
    private const val ROUND_SIZE = 200
    private const val PARALLEL_REQUESTS = 2
    /** 25.0: rounds of asking Google before the phone's own engine is tried, and the pause that grows between rounds. */
    private const val ONLINE_ROUNDS = 3
    private const val BACKOFF_MS = 700L
    /** 25.0: a piece that fails is asked again, up to this many times in all, and then given up. */
    private const val MAX_ATTEMPTS = 3
    /** 25.0: the two addresses of Google's translate endpoint; a round uses the other when one fails. */
    private val HOSTS = listOf(
        "https://translate.googleapis.com/translate_a/single",
        "https://translate.google.com/translate_a/single"
    )
    private const val FAST_POLL_MS = 400L
    private const val SLOW_POLL_MS = 2500L
    private const val DRAIN_POLLS = 3
    private const val FAST_POLLS = 12
    private const val LOAD_WAIT_POLLS = 25
    private const val MAX_SLOW_POLLS = 300
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    /** 25.0: Chinese and Japanese sentences end without a space, so the mark alone is a cut. */
    private val sentenceEnd = Regex("[。！？]|[.!?]\\s+")
    private val main = Handler(Looper.getMainLooper())

    /** 25.0: why the last request to Google failed, such as "HTTP 429"; shown when a page cannot be translated. */
    @Volatile var lastFailure: String = ""
        private set

    /** Each translation run has a number; a newer run, Show original or a reload ends the older one. */
    @Volatile
    private var runCounter = 0

    /** 23.0: how one page is translated: from [source] (null = unknown) into [target]. */
    /**
     * 23.0 / 25.0: how one page is translated. [source] is null when the language is unknown,
     * [target] is the on-device code and [targetTag] the tag Google's endpoint takes. [offlinePacks]
     * says both languages are on the phone; [online] says the network was up when the run started.
     */
    private class Route(
        val source: String?,
        val target: String,
        val targetTag: String,
        val sourceTag: String,
        val offlinePacks: Boolean,
        val online: Boolean
    )

    /** 25.0: what one round of translation produced: the changed pieces, and the ones to ask again. */
    private class Outcome {
        val done = LinkedHashMap<Int, String>()
        val failed = ArrayList<Pair<Int, String>>()
    }

    private class Run(
        val view: WebView,
        val id: Int,
        val target: String,
        val onFinished: (Int, Boolean) -> Unit,
        /** 25.0: the network was up when the run started; Google is asked first while it is. */
        val online: Boolean,
        /** 25.0: the page language the reader chose; blank = detect it. */
        val sourceTag: String
    ) {
        var sid = ""
        var total = 0
        var failed = 0
        var emptyPolls = 0
        var slowPolls = 0
        var reported = false
        /** the page's <html lang>, read once at the start */
        var lang = ""
        @Volatile var route: Route? = null
        @Volatile var sameLanguage = false
        @Volatile var usedOffline = false
        /** 25.0: pieces that failed and are asked again, and how many times each one has been asked. */
        val retry = ArrayList<Pair<Int, String>>()
        val attempts = HashMap<Int, Int>()

        fun drainRetry(): List<Pair<Int, String>> = synchronized(retry) {
            val copy = ArrayList(retry)
            retry.clear()
            copy
        }
    }

    /**
     * Installs the page script (once per page) and starts translating. [onFinished] gets the number
     * of text pieces that were changed when the first pass is done (0 = nothing found, -1 = the
     * translation service did not answer). The page keeps being watched afterwards, so text that
     * appears later is translated too.
     */
    fun translate(
        context: Context,
        view: WebView,
        target: String,
        /** 25.0: the language the page is in, as the reader chose it; blank = detect it. */
        source: String = "",
        onFinished: (Int, Boolean) -> Unit
    ) {
        if (!runCatching { view.url?.startsWith("http") == true }.getOrDefault(false)) {
            onFinished(0, false)
            return
        }
        lastFailure = ""
        val run = Run(view, ++runCounter, target, onFinished, Connectivity.online(context), source.trim())
        try {
            // a fresh start: any earlier translation of this page goes back to its original first,
            // so a new language (or a second press) translates everything again
            view.evaluateJavascript(RESTORE_JS, null)
            view.evaluateJavascript(INSTALL_JS) { raw ->
                if (run.id != runCounter) return@evaluateJavascript
                val sid = decodeString(raw)
                if (sid.isEmpty()) {
                    run.reported = true
                    onFinished(0, false)
                    return@evaluateJavascript
                }
                run.sid = sid
                readLang(run)
            }
        } catch (t: Throwable) {
            onFinished(0, false)
        }
    }

    /** 26.0: the result of one selection: [text] is null when it failed; [reason] says why. */
    class Snippet(val text: String?, val fromCode: String?, val reason: String)

    /**
     * 26.0: one selection (a word or a paragraph) translated on the spot, on the same route as the
     * page: Google when online, the phone's language packs otherwise. Blocking: call it on a
     * background thread.
     */
    fun translateSnippet(context: Context, text: String, sourceTag: String, targetTag: String): Snippet {
        lastFailure = ""
        val online = Connectivity.online(context)
        val route = chooseRoute("", text, targetTag, sourceTag.trim(), online)
        val from = route.source
        if (from != null && from == route.target) return Snippet(text, from, "")
        if (!route.online && !route.offlinePacks) {
            return Snippet(
                null,
                from,
                "This phone is offline and the language packs are not here. Download them in Settings to translate without internet."
            )
        }
        val translated = translateText(text, route, route.online)
        if (translated.isNullOrBlank()) {
            val why = if (route.online) {
                "The translation service did not answer" + (if (lastFailure.isNotBlank()) " ($lastFailure)" else "") + ". Try again in a moment."
            } else {
                "This phone could not translate the text. Try again, or download the languages again in Settings."
            }
            return Snippet(null, from, why)
        }
        return Snippet(translated, from, "")
    }

    /** Puts the original text back into the page and stops the translation. */
    fun showOriginal(view: WebView) {
        runCounter++
        try {
            view.evaluateJavascript(RESTORE_JS, null)
        } catch (t: Throwable) {
            // the page is gone; there is nothing to restore
        }
    }

    // ------------------------------------------------------------------ the driver

    /** Reads the page's declared language, then starts the rounds. */
    private fun readLang(run: Run) {
        try {
            run.view.evaluateJavascript(LANG_JS) { raw ->
                if (run.id != runCounter) return@evaluateJavascript
                run.lang = decodeString(raw)
                poll(run)
            }
        } catch (t: Throwable) {
            finish(run)
        }
    }

    private fun poll(run: Run) {
        if (run.id != runCounter) return
        try {
            run.view.evaluateJavascript(takeJs(run.sid)) { raw ->
                if (run.id != runCounter) return@evaluateJavascript
                if (raw == null || raw.trim() == "null") {
                    // the page changed or went away: this run is over
                    finish(run)
                    return@evaluateJavascript
                }
                // 25.0: pieces that failed earlier are asked again before the page's new pieces
                val items = run.drainRetry() + parseItems(decodeString(raw))
                if (items.isEmpty()) {
                    idle(run)
                } else {
                    run.emptyPolls = 0
                    run.slowPolls = 0
                    Thread { translateRound(run, items) }.start()
                }
            }
        } catch (t: Throwable) {
            finish(run)
        }
    }

    private fun idle(run: Run) {
        run.emptyPolls++
        // a page that is still loading may show its text a moment later, so the first answer waits for it
        val loaded = runCatching { run.view.progress >= 100 }.getOrDefault(true)
        if (!run.reported && run.emptyPolls >= DRAIN_POLLS && (loaded || run.emptyPolls >= LOAD_WAIT_POLLS)) {
            finish(run)
        }
        if (run.emptyPolls < FAST_POLLS) {
            main.postDelayed({ poll(run) }, FAST_POLL_MS)
        } else {
            run.slowPolls++
            if (run.slowPolls <= MAX_SLOW_POLLS) main.postDelayed({ poll(run) }, SLOW_POLL_MS)
        }
    }

    private fun finish(run: Run) {
        if (run.reported) return
        run.reported = true
        val count = when {
            run.sameLanguage -> -2
            run.total == 0 && run.failed > 0 -> -1
            else -> run.total
        }
        run.onFinished(count, run.usedOffline)
    }

    /**
     * 23.0: picks the route for this page. The language is what the text says, with the page's
     * declared language as the fallback. The phone translates by itself only when both languages
     * are downloaded; otherwise the online service is used, as before.
     */
    private fun chooseRoute(
        lang: String,
        sample: String,
        targetTag: String,
        sourceTag: String,
        online: Boolean
    ): Route {
        val target = OfflineTranslation.codeFor(targetTag) ?: targetTag
        // 25.0: a language the reader chose is used as it is; otherwise the page's text says what it is
        val chosen = if (sourceTag.isNotBlank()) (OfflineTranslation.codeFor(sourceTag) ?: sourceTag) else null
        val source = chosen ?: OfflineTranslation.identify(sample) ?: OfflineTranslation.codeFor(lang)
        if (source == null) return Route(null, target, targetTag, sourceTag, false, online)
        if (source == target) return Route(source, target, targetTag, sourceTag, false, online)
        val have = OfflineTranslation.downloaded()
        return Route(source, target, targetTag, sourceTag, have.contains(source) && have.contains(target), online)
    }

    /** Runs on a background thread: translates one round, then applies it on the main thread. */
    private fun translateRound(run: Run, items: List<Pair<Int, String>>) {
        val route = run.route ?: chooseRoute(
            run.lang,
            // the longest pieces say the most about the language (menus are short and often English)
            items.sortedByDescending { it.second.length }.take(8).joinToString(" ") { it.second }.take(1200),
            run.target,
            run.sourceTag,
            run.online
        ).also { run.route = it }
        if (route.source != null && route.source == route.target) {
            // the page is already in the language the reader wants
            main.post {
                if (run.id != runCounter) return@post
                run.sameLanguage = true
                finish(run)
            }
            return
        }
        // 25.0: the phone's own engine is the first choice only when there is no network and the packs are here
        run.usedOffline = !route.online && route.offlinePacks
        val batches = buildBatches(items)
        val pool = Executors.newFixedThreadPool(PARALLEL_REQUESTS)
        val done = LinkedHashMap<Int, String>()
        val failedItems = ArrayList<Pair<Int, String>>()
        try {
            val futures = batches.map { batch ->
                pool.submit(
                    Callable<Outcome?> {
                        if (run.id == runCounter) translateBatch(batch, route) else null
                    }
                )
            }
            for (i in batches.indices) {
                val outcome = try {
                    futures[i].get()
                } catch (t: Throwable) {
                    null
                }
                if (outcome == null) {
                    failedItems.addAll(batches[i])
                } else {
                    done.putAll(outcome.done)
                    failedItems.addAll(outcome.failed)
                }
            }
        } finally {
            pool.shutdownNow()
        }
        val lost = ArrayList(failedItems)
        main.post {
            if (run.id != runCounter) return@post
            // 25.0: a piece that failed is asked again in a later round, up to MAX_ATTEMPTS times in all
            val again = ArrayList<Pair<Int, String>>()
            for (item in lost) {
                val asked = (run.attempts[item.first] ?: 0) + 1
                run.attempts[item.first] = asked
                if (asked < MAX_ATTEMPTS) again.add(item) else run.failed++
            }
            synchronized(run.retry) { run.retry.addAll(again) }
            if (done.isEmpty()) {
                main.postDelayed({ poll(run) }, FAST_POLL_MS)
            } else {
                applyRound(run, done)
            }
        }
    }

    private fun applyRound(run: Run, done: Map<Int, String>) {
        val list = JSONArray()
        for ((id, text) in done) {
            list.put(JSONObject().put("id", id).put("text", text))
        }
        try {
            run.view.evaluateJavascript(applyJs(run.sid, list.toString())) { raw ->
                if (run.id != runCounter) return@evaluateJavascript
                val count = raw?.trim()?.toIntOrNull() ?: 0
                if (count < 0) {
                    // the page changed under the round
                    finish(run)
                    return@evaluateJavascript
                }
                run.total += count
                main.postDelayed({ poll(run) }, FAST_POLL_MS)
            }
        } catch (t: Throwable) {
            finish(run)
        }
    }

    private fun takeJs(sid: String): String =
        "(function(){var T=window.__omniT;if(!T||T.sid!=='$sid')return null;return T.take($ROUND_SIZE);})()"

    private fun applyJs(sid: String, json: String): String =
        "(function(){var T=window.__omniT;if(!T||T.sid!=='$sid')return -1;return T.apply($json);})()"

    /** The value of a JavaScript string result, as a plain string ("" for null or anything else). */
    private fun decodeString(raw: String?): String {
        if (raw.isNullOrBlank() || raw.trim() == "null") return ""
        return try {
            JSONTokener(raw).nextValue() as? String ?: ""
        } catch (t: Throwable) {
            ""
        }
    }

    private fun parseItems(json: String): List<Pair<Int, String>> {
        if (json.isBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            val items = ArrayList<Pair<Int, String>>()
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val id = entry.optInt("id", -1)
                val text = entry.optString("text")
                if (id >= 0 && text.isNotBlank()) items.add(id to text)
            }
            items
        } catch (t: Throwable) {
            emptyList()
        }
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

    /**
     * Translates one batch. Online, the pieces are sent together as lines; if Google does not
     * answer, or the lines do not line up, each piece goes alone.
     */
    private fun translateBatch(batch: List<Pair<Int, String>>, route: Route): Outcome {
        if (batch.size == 1 || !route.online) return translateEach(batch, route, route.online, Outcome())
        val joined = batch.joinToString("\n") { it.second }
        val answer = fetchOnline(joined, route.targetTag, route.sourceTag)
        if (answer == null) {
            // Google did not answer for the batch: each piece is tried alone, and the phone is tried
            // for it only when the packs are here
            val out = Outcome()
            return if (route.offlinePacks) translateEach(batch, route, false, out) else out.apply { failed.addAll(batch) }
        }
        val lines = answer.split("\n")
        if (lines.size != batch.size) return translateEach(batch, route, true, Outcome())
        val out = Outcome()
        batch.forEachIndexed { i, entry ->
            val line = lines[i].trim()
            if (line.isNotBlank() && line != entry.second) out.done[entry.first] = line
        }
        return out
    }

    /** Each piece alone: the engine translates one sentence at a time best. */
    private fun translateEach(batch: List<Pair<Int, String>>, route: Route, online: Boolean, out: Outcome): Outcome {
        for ((index, text) in batch) {
            val one = translateText(text, route, online)
            if (one == null) out.failed.add(index to text) else if (one != text) out.done[index] = one
        }
        return out
    }

    /** One piece of text. A piece longer than one request is cut at sentence ends and joined again. */
    private fun translateText(text: String, route: Route, online: Boolean): String? {
        if (text.length <= MAX_CHUNK_CHARS) {
            val result = request(text, route, online)?.trim()
            return if (result.isNullOrBlank()) null else result
        }
        val pieces = ArrayList<String>()
        for (part in splitLong(text)) {
            val piece = request(part, route, online)?.trim()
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

    /**
     * 25.0: one text. Google's translate endpoint is the first choice while the phone is online; the
     * phone's own engine answers when Google does not, or alone when there is no network.
     */
    private fun request(text: String, route: Route, online: Boolean): String? {
        if (online) {
            fetchOnline(text, route.targetTag, route.sourceTag)?.let { return it }
        }
        val source = route.source
        if (route.offlinePacks && source != null) {
            // the phone's engine is asked again once, since a cold model can fail the first time
            OfflineTranslation.translate(source, route.target, text)?.let { return it }
            OfflineTranslation.translate(source, route.target, text)?.let { return it }
        }
        return null
    }

    /**
     * 25.0: Google's translate endpoint. A round that gets no answer waits a little longer, then
     * tries again; the second address is used in the next round.
     */
    private fun fetchOnline(text: String, targetTag: String, sourceTag: String): String? {
        for (round in 0 until ONLINE_ROUNDS) {
            val base = HOSTS[round % HOSTS.size]
            fetch(base, text, targetTag, sourceTag, post = true)?.let { return it }
            if (text.length <= MAX_GET_CHARS) {
                fetch(base, text, targetTag, sourceTag, post = false)?.let { return it }
            }
            if (round < ONLINE_ROUNDS - 1) Thread.sleep(BACKOFF_MS * (round + 1))
        }
        return null
    }

    private fun fetch(base: String, text: String, targetTag: String, sourceTag: String, post: Boolean): String? {
        var connection: HttpURLConnection? = null
        try {
            val sl = if (sourceTag.isBlank()) "auto" else Translator.googleCode(sourceTag)
            val tl = Translator.googleCode(targetTag)
            val form = "client=gtx&sl=" + URLEncoder.encode(sl, "UTF-8") +
                "&tl=" + URLEncoder.encode(tl, "UTF-8") +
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
            val code = connection.responseCode
            if (code !in 200..299) {
                lastFailure = "HTTP $code"
                return null
            }
            val raw = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseTranslation(raw) ?: run {
                lastFailure = "an empty answer"
                null
            }
        } catch (t: Throwable) {
            lastFailure = t.javaClass.simpleName
            return null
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

    // ------------------------------------------------------------------ the page script

    /** The page's declared language (<html lang>), '' when it has none. */
    private const val LANG_JS =
        "(function(){try{return document.documentElement.lang||'';}catch(e){return '';}})()"

    private val RESTORE_JS = """
(function () {
  try {
    var T = window.__omniT;
    window.__omniT = null;
    return T ? T.restore() : 0;
  } catch (e) { return 0; }
})()
"""

    /**
     * Installs (or restarts) the page side. Returns the session id, or '' when the page has no
     * document yet. Everything lives in window.__omniT, so a new page starts with a clean slate.
     */
    private val INSTALL_JS = """
(function () {
  try {
    var prev = window.__omniT;
    if (prev) { return prev.start(); }
    if (!document.documentElement) { return ''; }

    var sid = Math.random().toString(36).slice(2) + Date.now().toString(36);
    var seen = new WeakSet();
    var seenAttr = new WeakMap();
    var units = {};
    var pending = [];
    var queued = [];
    var nextId = 1;
    var observer = null;
    var timer = 0;
    var on = false;
    var skip = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, INPUT: 1, SELECT: 1, OPTION: 1, CODE: 1,
      PRE: 1, KBD: 1, SAMP: 1, SVG: 1, MATH: 1, CANVAS: 1, IFRAME: 1, OBJECT: 1, EMBED: 1, TEMPLATE: 1,
      HEAD: 1, TITLE: 1, VIDEO: 1, AUDIO: 1 };
    var inline = { A: 1, SPAN: 1, B: 1, I: 1, EM: 1, STRONG: 1, SMALL: 1, U: 1, MARK: 1, SUB: 1, SUP: 1,
      ABBR: 1, TIME: 1, Q: 1, CITE: 1, FONT: 1, S: 1, DEL: 1, INS: 1, BDI: 1, BDO: 1, LABEL: 1 };
    var letters = /[A-Za-z\u00C0-\u024F\u0370-\u03FF\u0400-\u04FF\u0E00-\u0E7F\u3040-\u30FF\u3400-\u9FFF\uAC00-\uD7AF]/;
    var ATTRS = ['placeholder', 'title', 'alt', 'aria-label'];

    function tagOf(el) { return (el.nodeName || '').toUpperCase(); }

    function skipEl(el) {
      if (skip[tagOf(el)]) { return true; }
      if (el.isContentEditable) { return true; }
      try { return !!(el.closest && el.closest('[translate="no"],.notranslate')); } catch (e) { return false; }
    }

    function hiddenEl(el) {
      try {
        var st = window.getComputedStyle(el);
        return st.display === 'none' || st.visibility === 'hidden';
      } catch (e) { return false; }
    }

    function addAttrs(batch, el) {
      var names = ATTRS.slice();
      var tag = tagOf(el);
      if (tag === 'INPUT' && /^(button|submit|reset)$/i.test(el.getAttribute('type') || '')) {
        names.push('value');
      }
      for (var i = 0; i < names.length; i++) {
        var name = names[i];
        var value = el.getAttribute(name);
        if (!value || !letters.test(value)) { continue; }
        var flags = seenAttr.get(el);
        if (!flags) { flags = {}; seenAttr.set(el, flags); }
        if (flags[name]) { continue; }
        flags[name] = true;
        batch.attrs.push({ el: el, name: name, text: value.replace(/\s+/g, ' ').trim() });
      }
    }

    function addText(batch, node) {
      if (seen.has(node)) { return; }
      var parent = node.parentNode;
      if (!parent || parent.nodeType !== 1 || skipEl(parent)) { return; }
      var raw = node.nodeValue;
      if (!raw || !raw.trim()) { return; }
      var text = raw.replace(/\s+/g, ' ').trim();
      if (text.length < 2 || !letters.test(text) || hiddenEl(parent)) { return; }
      var block = parent;
      while (block && block.nodeType === 1 && inline[tagOf(block)]) {
        block = block.parentNode;
      }
      if (!block || block.nodeType !== 1) { block = parent; }
      var group = batch.last;
      if (!group || group.block !== block) {
        group = { block: block, items: [] };
        batch.groups.push(group);
        batch.last = group;
      }
      group.items.push({ node: node, text: text });
      seen.add(node);
    }

    function walk(batch, root) {
      var stack = [root];
      while (stack.length) {
        var node = stack.pop();
        if (node.nodeType === 3) { addText(batch, node); continue; }
        if (node.nodeType === 1) {
          addAttrs(batch, node);
          if (skipEl(node)) { continue; }
          if (node.shadowRoot) { stack.push(node.shadowRoot); }
        } else if (node.nodeType !== 9 && node.nodeType !== 11) {
          continue;
        }
        var kids = node.childNodes;
        for (var i = kids.length - 1; i >= 0; i--) { stack.push(kids[i]); }
      }
    }

    function unit(nodes, attr, text, lens) {
      var id = nextId++;
      var orig = attr ? attr.el.getAttribute(attr.name) : nodes.map(function (n) { return n.nodeValue; });
      units[id] = { nodes: nodes, attr: attr, orig: orig, lens: lens || [], shown: false };
      pending.push({ id: id, text: text });
    }

    function makeUnits(batch) {
      for (var g = 0; g < batch.groups.length; g++) {
        var group = batch.groups[g];
        var nodes = [];
        var parts = [];
        var lens = [];
        for (var m = 0; m < group.items.length; m++) {
          nodes.push(group.items[m].node);
          parts.push(group.items[m].text);
          lens.push(group.items[m].text.length);
        }
        unit(nodes, null, parts.join(' '), lens);
      }
      for (var a = 0; a < batch.attrs.length; a++) {
        unit([], batch.attrs[a], batch.attrs[a].text, null);
      }
    }

    function scan(root, depth) {
      if (!root) { return; }
      var batch = { groups: [], last: null, attrs: [] };
      walk(batch, root);
      makeUnits(batch);
      if (depth < 2 && root.querySelectorAll) {
        var frames = [];
        try { frames = root.querySelectorAll('iframe'); } catch (e) { frames = []; }
        for (var f = 0; f < frames.length; f++) {
          try {
            var doc = frames[f].contentDocument;
            if (doc && doc.documentElement) { scan(doc.documentElement, depth + 1); }
          } catch (e) { /* a frame from another site cannot be read */ }
        }
      }
    }

    function flush() {
      timer = 0;
      var roots = queued;
      queued = [];
      for (var i = 0; i < roots.length; i++) {
        if (roots[i].isConnected) { scan(roots[i], 0); }
      }
    }

    function onMutations(records) {
      for (var r = 0; r < records.length; r++) {
        var added = records[r].addedNodes;
        for (var i = 0; i < added.length; i++) { queued.push(added[i]); }
      }
      if (queued.length > 300) { queued = [document.documentElement]; }
      if (queued.length && !timer) { timer = setTimeout(flush, 350); }
    }

    function start() {
      on = true;
      if (!observer && document.body) {
        observer = new MutationObserver(onMutations);
        observer.observe(document.documentElement, { childList: true, subtree: true });
      }
      scan(document.documentElement, 0);
      return sid;
    }

    function take(max) {
      if (!on) { return '[]'; }
      return JSON.stringify(pending.splice(0, max));
    }

    /**
     * Cuts the translated sentence into as many parts as the original text had nodes, in the same
     * proportion, at word boundaries. Inline bold words and links keep their place in the sentence.
     */
    function splitAcross(text, lens) {
      var n = lens.length;
      if (n <= 1) { return [text.trim()]; }
      var total = 0;
      for (var i = 0; i < n; i++) { total += lens[i]; }
      var out = [];
      var start = 0;
      var cum = 0;
      for (var k = 0; k < n; k++) {
        cum += lens[k];
        var end = k === n - 1 ? text.length : Math.round(text.length * cum / total);
        if (k < n - 1 && end < text.length) {
          var near = text.lastIndexOf(' ', end);
          var fwd = text.indexOf(' ', end);
          if (near > start && (fwd < 0 || end - near <= fwd - end)) { end = near; }
          else if (fwd >= 0) { end = fwd; }
        }
        if (end < start) { end = start; }
        out.push(text.slice(start, end).trim());
        start = end;
      }
      return out;
    }

    function apply(list) {
      if (!on || !list) { return 0; }
      var n = 0;
      for (var i = 0; i < list.length; i++) {
        var item = list[i];
        var u = units[item.id];
        if (!u || u.shown || typeof item.text !== 'string') { continue; }
        u.shown = true;
        if (u.attr) {
          try { u.attr.el.setAttribute(u.attr.name, item.text); } catch (e) { }
        } else {
          var pieces = splitAcross(item.text, u.lens);
          for (var j = 0; j < u.nodes.length; j++) {
            try {
              var before = u.orig[j].match(/^\s*/)[0] ? ' ' : '';
              var after = u.orig[j].match(/\s*$/)[0] ? ' ' : '';
              var piece = pieces[j];
              u.nodes[j].nodeValue = piece ? before + piece + after : (before || after ? ' ' : '');
            } catch (e) { }
          }
        }
        n++;
      }
      return n;
    }

    function restore() {
      on = false;
      if (observer) { observer.disconnect(); observer = null; }
      if (timer) { clearTimeout(timer); timer = 0; }
      var n = 0;
      for (var key in units) {
        if (!Object.prototype.hasOwnProperty.call(units, key)) { continue; }
        var u = units[key];
        if (!u.shown) { continue; }
        try {
          if (u.attr) {
            u.attr.el.setAttribute(u.attr.name, u.orig);
          } else {
            for (var j = 0; j < u.nodes.length; j++) { u.nodes[j].nodeValue = u.orig[j]; }
          }
          n++;
        } catch (e) { }
      }
      units = {};
      pending = [];
      queued = [];
      seen = new WeakSet();
      seenAttr = new WeakMap();
      return n;
    }

    window.__omniT = { sid: sid, start: start, take: take, apply: apply, restore: restore };
    return start();
  } catch (e) {
    return '';
  }
})()
"""
}
