package com.omni.browser.browser

import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.Store
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.text.NumberFormat
import java.util.Locale

/**
 * 31.0: the Omni search page, built from SearXNG.
 *
 * SearXNG is a metasearch engine: one query goes to many search services at once and their
 * results are merged, so the answer is wider than any single engine. The browser does not keep
 * the searches. The page is made here from SearXNG's JSON answer and shown on the address
 * [BASE]; that address never reaches the network, because the WebView asks [render] for it.
 *
 * The page has the categories (All, Images, Videos, Shopping, News, Map, Music, IT, Science,
 * Files, Social), an answer card when there is one, the results (a grid for images), and a pager
 * that never ends: Next always goes on, and a page number can be typed to jump.
 *
 * SearXNG public servers differ in what they allow. [SERVERS] are tried in order; a server that
 * does not answer JSON is skipped. A server that is down or blocked is skipped the same way.
 */
object SearchPage {

    const val HOST = "omni-search.local"
    const val BASE = "https://omni-search.local/"

    /** 31.2: the live list of public SearXNG servers (searx.space), kept for a few hours on the phone. */
    private const val LIST_URL = "https://searx.space/data/instances.json"
    private const val LIST_FILE = "searx-servers.json"
    private const val LIST_MAX_AGE_MS = 6L * 60 * 60 * 1000
    private const val LIST_MAX_CHARS = 8 * 1024 * 1024
    private const val LIVE_SERVERS = 12
    private const val PARALLEL = 8
    private const val ASKED = 8
    private const val GATHER_MS = 9000L
    private const val AFTER_FIRST_MS = 3000L

    /** Public SearXNG servers, the fallback when the live list cannot be read. */
    val SERVERS: List<String> = listOf(
        "https://searx.be",
        "https://search.inetol.net",
        "https://priv.au",
        "https://searx.tiekoetter.com",
        "https://baresearch.org"
    )

    /** SearXNG category and the label shown for it. The first is the default. */
    val CATEGORIES: List<Pair<String, String>> = listOf(
        "general" to "All",
        "images" to "Images",
        "videos" to "Videos",
        "shopping" to "Shopping",
        "news" to "News",
        "map" to "Map",
        "music" to "Music",
        "it" to "IT",
        "science" to "Science",
        "files" to "Files",
        "social media" to "Social"
    )

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/125.0.0.0 Mobile Safari/537.36"
    private const val MAX_CHARS = 2 * 1024 * 1024

    /** The HTML of the search address for this request. Blocking: call it off the UI thread. */
    fun render(requestUrl: String): String {
        val params = parseQuery(requestUrl)
        val query = params["q"].orEmpty().trim().take(300)
        val category = CATEGORIES.map { it.first }.firstOrNull { it == params["c"] } ?: "general"
        val page = (params["p"]?.toIntOrNull() ?: 1).coerceIn(1, 500)
        if (query.isEmpty()) {
            return document("Omni Search", searchBox("", category), home())
        }
        val header = searchBox(query, category) + categoryBar(query, category)
        val title = query + " · Omni Search"
        val answer = fetchAll(query, category, page)
            ?: return fallbackToGoogle(query, category, page)
        return document(title, header, results(query, category, page, answer.first, answer.second))
    }

    // ------------------------------------------------------------------ the network

    /**
     * 31.3: the SearXNG address the reader typed in Settings, checked. It must be https:// with no
     * spaces. "" when nothing (or something unusable) was typed.
     */
    fun cleanServer(raw: String): String {
        val text = raw.trim().trimEnd('/')
        if (text.isEmpty() || text.length > 200 || text.contains(' ')) return ""
        return try {
            val uri = URI(text)
            if (uri.scheme != "https" || uri.host.isNullOrBlank()) "" else text
        } catch (t: Throwable) {
            ""
        }
    }

    /**
     * 32.0: every server in the list is asked at the same time, in the background, and the answers
     * are merged into one list. The search waits up to GATHER_MS. Once one server has answered, it
     * waits at most AFTER_FIRST_MS more for the rest.
     */
    private fun fetchAll(query: String, category: String, page: Int): Pair<String, JSONObject>? {
        val own = cleanServer(SettingsRepository.searxngServer)
        val chosen = (listOfNotNull(own.takeIf { it.isNotEmpty() }) + liveServers() + SERVERS)
            .distinct()
            .take(ASKED)
        if (chosen.isEmpty()) return null
        val hits = ArrayList<Pair<String, JSONObject>>()
        val pool = Executors.newFixedThreadPool(minOf(PARALLEL, chosen.size))
        try {
            val done = ExecutorCompletionService<Pair<String, JSONObject>?>(pool)
            chosen.forEach { server ->
                done.submit(Callable<Pair<String, JSONObject>?> {
                    fetch(server, query, category, page)?.let { server to it }
                })
            }
            var deadline = System.currentTimeMillis() + GATHER_MS
            var waiting = chosen.size
            while (waiting > 0) {
                val wait = deadline - System.currentTimeMillis()
                if (wait <= 0L) break
                val future = done.poll(wait, TimeUnit.MILLISECONDS) ?: break
                waiting--
                val hit = try {
                    future.get()
                } catch (t: Throwable) {
                    null
                }
                if (hit != null) {
                    hits.add(hit)
                    deadline = minOf(deadline, System.currentTimeMillis() + AFTER_FIRST_MS)
                }
            }
        } finally {
            pool.shutdownNow()
        }
        if (hits.isEmpty()) return null
        return mergeResults(hits, chosen.size)
    }

    /**
     * 32.0: the answers of several servers become one list. A result that several servers or engines
     * found is shown once, with every engine that found it. The best score comes first.
     */
    internal fun mergeResults(hits: List<Pair<String, JSONObject>>, asked: Int): Pair<String, JSONObject> {
        val items = LinkedHashMap<String, JSONObject>()
        val scores = HashMap<String, Double>()
        val engines = HashMap<String, LinkedHashSet<String>>()
        for ((_, json) in hits) {
            val list = json.optJSONArray("results") ?: continue
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val url = item.optString("url")
                if (!url.startsWith("http")) continue
                val key = dedupeKey(url)
                val names = engines.getOrPut(key) { LinkedHashSet() }
                val many = item.optJSONArray("engines")
                if (many != null) {
                    for (j in 0 until many.length()) names.add(many.optString(j))
                } else {
                    val one = item.optString("engine")
                    if (one.isNotBlank()) names.add(one)
                }
                val score = item.optDouble("score", 0.0)
                if (!items.containsKey(key) || score > (scores[key] ?: 0.0)) {
                    items[key] = item
                    scores[key] = score
                }
            }
        }
        val results = JSONArray()
        items.entries
            .sortedByDescending { scores[it.key] ?: 0.0 }
            .forEach { entry ->
                entry.value.put("engines", JSONArray(engines[entry.key]?.toList().orEmpty()))
                results.put(entry.value)
            }
        val out = JSONObject()
        out.put("results", results)
        out.put("number_of_results", hits.maxOf { it.second.optLong("number_of_results", 0L) })
        for ((_, json) in hits) {
            val boxes = json.optJSONArray("infoboxes")
            if (boxes != null && boxes.length() > 0) {
                out.put("infoboxes", boxes)
                break
            }
        }
        val suggestions = LinkedHashSet<String>()
        for ((_, json) in hits) {
            val list = json.optJSONArray("suggestions") ?: continue
            for (i in 0 until list.length()) {
                val s = list.optString(i)
                if (s.isNotBlank()) suggestions.add(s)
            }
        }
        out.put("suggestions", JSONArray(suggestions.take(8)))
        return "from ${hits.size} of $asked SearXNG servers" to out
    }

    /** The address a result is matched by: host without www, path without the last slash, and the query. */
    private fun dedupeKey(url: String): String = try {
        val uri = URI(url)
        val host = uri.host.orEmpty().lowercase().removePrefix("www.")
        val path = uri.path.orEmpty().trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        host + path + query
    } catch (t: Throwable) {
        url
    }

    /**
     * The live list, from the cache only: the search never waits for the download. A missing or old
     * list is refreshed in the background, and the next search uses it.
     */
    private fun liveServers(): List<String> {
        val cached = readCache()
        val fresh = cached != null && cached.second.isNotEmpty() &&
            System.currentTimeMillis() - cached.first < LIST_MAX_AGE_MS
        if (!fresh) refreshInBackground()
        return cached?.second.orEmpty()
    }

    private val refreshing = AtomicBoolean(false)

    private fun refreshInBackground() {
        if (!refreshing.compareAndSet(false, true)) return
        Thread {
            try {
                val list = downloadList()
                if (list.isNotEmpty()) writeCache(list)
            } finally {
                refreshing.set(false)
            }
        }.apply {
            isDaemon = true
            name = "searx-list"
        }.start()
    }

    /**
     * Keeps the instances that answer over HTTPS with status 200, run on the normal network, find
     * results in at least half of their searches and run at least two engines. The instances with
     * the most working engines come first, then the fastest.
     */
    private fun downloadList(): List<String> = try {
        val text = readText(LIST_URL, 8000, 20000)
        val instances = JSONObject(text).optJSONObject("instances")
        if (instances == null) {
            emptyList()
        } else {
            val ranked = ArrayList<Triple<String, Int, Double>>()
            val keys = instances.keys()
            while (keys.hasNext()) {
                val url = keys.next()
                val entry = instances.optJSONObject(url) ?: continue
                val status = entry.optJSONObject("http")?.optInt("status_code", 0) ?: 0
                val search = entry.optJSONObject("timing")?.optJSONObject("search")
                val success = search?.optDouble("success_percentage", 0.0) ?: 0.0
                val median = search?.optJSONObject("all")?.optDouble("median", Double.NaN) ?: Double.NaN
                val working = search?.optInt("working_engines", 0) ?: 0
                if (status == 200 && entry.optString("network_type") == "normal" &&
                    url.startsWith("https://") && success >= 50.0 && !median.isNaN() && working >= 2
                ) {
                    ranked.add(Triple(url.trimEnd('/'), working, median))
                }
            }
            ranked.sortedWith(compareByDescending<Triple<String, Int, Double>> { it.second }.thenBy { it.third })
                .take(LIVE_SERVERS)
                .map { it.first }
        }
    } catch (t: Throwable) {
        emptyList()
    }

    private fun readCache(): Pair<Long, List<String>>? = try {
        val json = JSONObject(Store.read(LIST_FILE))
        val array = json.optJSONArray("servers") ?: JSONArray()
        val list = (0 until array.length()).map { array.optString(it) }.filter { it.startsWith("https://") }
        json.optLong("at", 0L) to list
    } catch (t: Throwable) {
        null
    }

    private fun writeCache(list: List<String>) {
        try {
            val json = JSONObject().put("at", System.currentTimeMillis()).put("servers", JSONArray(list))
            Store.write(LIST_FILE, json.toString())
        } catch (t: Throwable) {
            // the list is fetched again next time
        }
    }

    private fun readText(address: String, connectMs: Int, readMs: Int): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = connectMs
            connection.readTimeout = readMs
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (connection.responseCode != 200) return ""
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192)
                val out = StringBuilder()
                while (out.length < LIST_MAX_CHARS) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    out.append(buffer, 0, n)
                }
                out.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    /** One server's JSON answer, or null when it does not answer with results. */
    private fun fetch(server: String, query: String, category: String, page: Int): JSONObject? {
        val url = server + "/search?q=" + enc(query) + "&format=json&categories=" + enc(category) +
            "&pageno=" + page + "&language=auto&safesearch=0"
        return try {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 4000
                connection.readTimeout = 7000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (connection.responseCode != 200) {
                    null
                } else {
                    val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        val buffer = CharArray(8192)
                        val out = StringBuilder()
                        while (out.length < MAX_CHARS) {
                            val n = reader.read(buffer)
                            if (n < 0) break
                            out.append(buffer, 0, n)
                        }
                        out.toString()
                    }
                    val json = JSONObject(text)
                    if (json.has("results")) json else null
                }
            } finally {
                connection.disconnect()
            }
        } catch (t: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ the page

    private fun results(query: String, category: String, page: Int, server: String, json: JSONObject): String {
        val out = StringBuilder()
        val items = json.optJSONArray("results") ?: JSONArray()
        val count = json.optLong("number_of_results", 0L)
        out.append("<p class=\"meta\">")
        if (count > 0) {
            out.append("About ").append(NumberFormat.getIntegerInstance(Locale.US).format(count)).append(" results")
        } else {
            out.append("Results")
        }
        out.append(" · page ").append(page).append(" · ").append(esc(server))
        out.append("</p>")

        json.optJSONArray("infoboxes")?.optJSONObject(0)?.let { out.append(infobox(it)) }

        val suggestions = json.optJSONArray("suggestions")
        if (suggestions != null && suggestions.length() > 0 && page == 1) {
            out.append("<div class=\"chips\">")
            for (i in 0 until minOf(suggestions.length(), 8)) {
                val s = suggestions.optString(i)
                if (s.isNotBlank()) out.append("<a class=\"chip\" href=\"").append(esc(link(s, "general", 1))).append("\">").append(esc(s)).append("</a>")
            }
            out.append("</div>")
        }

        if (items.length() == 0) {
            out.append("<p class=\"empty\">No results on this page in this category. Try another category or search again.</p>")
        } else if (category == "images") {
            out.append("<div class=\"grid\">")
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val url = item.optString("url")
                val thumb = item.optString("img_src").ifBlank { item.optString("thumbnail") }
                if (!isWeb(url) || !isWeb(thumb)) continue
                out.append("<a class=\"tile\" href=\"").append(esc(url)).append("\"><img loading=\"lazy\" src=\"")
                    .append(esc(thumb)).append("\" alt=\"\"><span>").append(esc(item.optString("title"))).append("</span></a>")
            }
            out.append("</div>")
        } else {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val url = item.optString("url")
                if (!isWeb(url)) continue
                val title = item.optString("title").ifBlank { url }
                val content = item.optString("content")
                val thumb = item.optString("thumbnail").ifBlank { item.optString("img_src") }
                val date = item.optString("publishedDate")
                out.append("<article class=\"r\"><div class=\"site\">").append(esc(hostOf(url)))
                if (date.isNotBlank()) out.append(" · ").append(esc(date.take(16)))
                item.optJSONArray("engines")?.length()?.takeIf { it > 1 }?.let { out.append(" · ").append(it).append(" engines") }
                out.append("</div><div class=\"row\"><div class=\"text\"><a class=\"t\" href=\"").append(esc(url))
                    .append("\">").append(esc(title)).append("</a>")
                if (content.isNotBlank()) out.append("<p class=\"s\">").append(esc(content)).append("</p>")
                out.append("</div>")
                if (isWeb(thumb)) out.append("<img class=\"th\" loading=\"lazy\" alt=\"\" src=\"").append(esc(thumb)).append("\">")
                out.append("</div></article>")
            }
        }
        out.append(pager(query, category, page))
        return out.toString()
    }

    private fun infobox(box: JSONObject): String {
        val title = box.optString("infobox")
        val content = box.optString("content")
        val img = box.optString("img_src")
        val out = StringBuilder("<section class=\"info\">")
        if (isWeb(img)) out.append("<img alt=\"\" src=\"").append(esc(img)).append("\">")
        out.append("<div><h2>").append(esc(title)).append("</h2>")
        if (content.isNotBlank()) out.append("<p>").append(esc(content)).append("</p>")
        val urls = box.optJSONArray("urls")
        if (urls != null) {
            for (i in 0 until minOf(urls.length(), 6)) {
                val u = urls.optJSONObject(i) ?: continue
                val url = u.optString("url")
                if (isWeb(url)) {
                    out.append("<a class=\"link\" href=\"").append(esc(url)).append("\">")
                        .append(esc(u.optString("title").ifBlank { hostOf(url) })).append("</a>")
                }
            }
        }
        out.append("</div></section>")
        return out.toString()
    }

    private fun pager(query: String, category: String, page: Int): String {
        val out = StringBuilder("<nav class=\"pager\" aria-label=\"Result pages\">")
        if (page > 1) out.append("<a href=\"").append(esc(link(query, category, page - 1))).append("\">‹ Previous</a>")
        out.append("<span class=\"cur\">Page ").append(page).append("</span>")
        out.append("<a href=\"").append(esc(link(query, category, page + 1))).append("\">Next ›</a>")
        out.append("<form class=\"jump\" action=\"").append(esc(BASE)).append("\" method=\"get\">")
        out.append("<input type=\"hidden\" name=\"q\" value=\"").append(esc(query)).append("\">")
        out.append("<input type=\"hidden\" name=\"c\" value=\"").append(esc(category)).append("\">")
        out.append("<input name=\"p\" type=\"number\" min=\"1\" max=\"500\" inputmode=\"numeric\" placeholder=\"Page\" aria-label=\"Go to page\">")
        out.append("<button type=\"submit\">Go</button></form></nav>")
        return out.toString()
    }

    private fun categoryBar(query: String, category: String): String {
        val out = StringBuilder("<nav class=\"cats\" aria-label=\"Categories\">")
        for ((id, label) in CATEGORIES) {
            val current = if (id == category) " class=\"on\" aria-current=\"page\"" else ""
            out.append("<a").append(current).append(" href=\"").append(esc(link(query, id, 1))).append("\">")
                .append(esc(label)).append("</a>")
        }
        out.append("</nav>")
        return out.toString()
    }

    private fun searchBox(query: String, category: String): String =
        "<form class=\"box\" action=\"" + esc(BASE) + "\" method=\"get\">" +
            "<input name=\"q\" value=\"" + esc(query) + "\" autocomplete=\"off\" placeholder=\"Search the web\" aria-label=\"Search\">" +
            "<input type=\"hidden\" name=\"c\" value=\"" + esc(category) + "\">" +
            "<button type=\"submit\">Search</button></form>"

    private fun home(): String =
        "<div class=\"home\"><h1>Omni Search</h1><p>Type a search above. Results come from many search services at once, " +
            "through SearXNG. Your searches are not kept by Omni.</p></div>"

    /**
     * 31.3: no SearXNG server answered. The reader still gets results: the same search goes to
     * Google, with a line that says why, and the link opens it at once.
     */
    private fun fallbackToGoogle(query: String, category: String, page: Int): String {
        val tbm = when (category) {
            "images" -> "&tbm=isch"
            "news" -> "&tbm=nws"
            "videos" -> "&tbm=vid"
            "shopping" -> "&tbm=shop"
            else -> ""
        }
        val start = if (page > 1) "&start=" + (page - 1) * 10 else ""
        val target = "https://www.google.com/search?q=" + enc(query) + tbm + start
        return "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<meta http-equiv=\"refresh\" content=\"3;url=" + esc(target) + "\">" +
            "<title>" + esc(query) + " · Google</title><style>" + CSS + "</style></head><body>" +
            "<header>" + searchBox(query, category) + "</header><main>" +
            "<p class=\"empty\">No SearXNG server answered just now, so this search opens on Google. " +
            "<a href=\"" + esc(target) + "\">Open it now</a></p></main></body></html>"
    }

    private fun document(title: String, header: String, main: String): String =
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>" + esc(title) + "</title><style>" + CSS + "</style></head><body>" +
            "<header>" + header + "</header><main>" + main + "</main>" +
            "<footer>Results come from SearXNG, which merges many search services. Omni does not keep your searches.</footer>" +
            "</body></html>"

    private const val CSS = """
:root{--bg:#0b0b12;--fg:#eceef6;--mut:#9aa0b4;--acc:#00f0ff;--hot:#ff2a6d;--card:#13131c;--line:#2c2c3a}
@media (prefers-color-scheme: light){:root{--bg:#fff;--fg:#202124;--mut:#5f6368;--acc:#1a0dab;--hot:#c5221f;--card:#fff;--line:#e3e3e3}}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--fg);font:15px/1.45 system-ui,-apple-system,Roboto,sans-serif}
header{position:sticky;top:0;z-index:2;background:var(--bg);padding:10px 14px 0;border-bottom:1px solid var(--line)}
.box{display:flex;gap:8px;max-width:760px;margin:0 auto 8px}
.box input[name=q]{flex:1;min-width:0;height:42px;border-radius:21px;border:1px solid var(--line);background:var(--card);color:var(--fg);padding:0 16px;font:inherit}
.box button,.jump button{height:42px;padding:0 16px;border-radius:21px;border:0;background:var(--acc);color:#0b0b12;font:inherit;font-weight:700}
.cats{display:flex;gap:4px;overflow-x:auto;max-width:760px;margin:0 auto;padding-bottom:0}
.cats a{flex:none;padding:10px 12px;color:var(--mut);text-decoration:none;border-bottom:3px solid transparent}
.cats a.on{color:var(--fg);border-bottom-color:var(--acc);font-weight:700}
main,.home{max-width:760px;margin:0 auto;padding:12px 14px 40px}
.home{text-align:center;padding-top:60px}
.home h1{font-size:34px;color:var(--acc);margin:0 0 12px}
.meta{color:var(--mut);font-size:13px;margin:6px 0 14px}
.chips{display:flex;flex-wrap:wrap;gap:8px;margin:0 0 16px}
.chip{padding:6px 12px;border:1px solid var(--line);border-radius:16px;color:var(--fg);text-decoration:none;font-size:14px}
.r{margin:0 0 22px}
.site{color:var(--mut);font-size:12.5px;margin-bottom:2px;word-break:break-all}
.row{display:flex;gap:12px;align-items:flex-start}
.text{flex:1;min-width:0}
.t{color:var(--acc);font-size:18px;text-decoration:none;word-break:break-word}
.t:visited{color:var(--hot)}
.s{margin:4px 0 0;color:var(--mut);word-break:break-word}
.th{width:96px;height:64px;object-fit:cover;border-radius:8px;flex:none}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:10px}
.tile{display:block;color:var(--fg);text-decoration:none}
.tile img{width:100%;aspect-ratio:4/3;object-fit:cover;border-radius:10px;background:var(--card)}
.tile span{display:block;font-size:13px;margin-top:4px;word-break:break-word}
.info{display:flex;gap:14px;border:1px solid var(--line);border-radius:12px;padding:14px;margin:0 0 18px;background:var(--card)}
.info img{width:110px;height:110px;object-fit:cover;border-radius:10px;flex:none}
.info h2{font-size:20px;margin:0 0 6px}
.info p{margin:0 0 8px;color:var(--mut)}
.info .link{display:inline-block;margin:0 8px 6px 0;color:var(--acc)}
.empty{color:var(--mut);padding:24px 0}
.pager{display:flex;flex-wrap:wrap;align-items:center;justify-content:center;gap:10px;margin:28px 0 0}
.pager a{padding:8px 14px;border:1px solid var(--line);border-radius:16px;color:var(--acc);text-decoration:none}
.pager .cur{color:var(--mut)}
.jump{display:flex;gap:6px;margin:0}
.jump input{width:76px;height:38px;border-radius:12px;border:1px solid var(--line);background:var(--card);color:var(--fg);padding:0 8px;font:inherit}
.jump button{height:38px;border-radius:12px}
footer{color:var(--mut);font-size:12px;text-align:center;padding:20px}
"""

    // ------------------------------------------------------------------ helpers

    private fun link(query: String, category: String, page: Int): String =
        BASE + "?q=" + enc(query) + "&c=" + enc(category) + "&p=" + page

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun parseQuery(url: String): Map<String, String> {
        val out = HashMap<String, String>()
        val raw = url.substringAfter('?', "").substringBefore('#')
        if (raw.isEmpty()) return out
        for (pair in raw.split('&')) {
            val key = pair.substringBefore('=')
            if (key.isEmpty()) continue
            val value = pair.substringAfter('=', "")
            out[key] = try {
                URLDecoder.decode(value, "UTF-8")
            } catch (t: Throwable) {
                value
            }
        }
        return out
    }

    private fun isWeb(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

    private fun hostOf(url: String): String = try {
        URI(url).host?.removePrefix("www.") ?: url
    } catch (t: Throwable) {
        url
    }

    private fun esc(s: String): String {
        val out = StringBuilder(s.length)
        for (c in s) {
            when (c) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&#39;")
                else -> out.append(c)
            }
        }
        return out.toString()
    }
}
