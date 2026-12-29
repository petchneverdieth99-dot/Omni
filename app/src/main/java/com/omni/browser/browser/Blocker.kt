package com.omni.browser.browser

import com.omni.browser.data.BlockLevel

import android.content.Context
import com.omni.browser.data.Store
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class FilterList(
    val id: String,
    val name: String,
    val fileName: String,
    var enabled: Boolean,
    val builtin: Boolean,
    var domains: Int = 0,
    var cosmetic: Int = 0,
    var importedAt: Long = 0L
)

data class ImportReport(
    val domains: Int,
    val cosmetic: Int,
    val skipped: Int
)

/**
 * Network level ad/tracker blocking plus Adblock-style cosmetic filters.
 *
 * This is what makes "uBlock Origin style" blocking possible without a real
 * Chromium extension runtime: uBlock/Adblock filter lists are imported, their
 * network rules are enforced with shouldInterceptRequest() and their cosmetic
 * rules are injected as a page-local style sheet.
 */
object Blocker {

    private const val LISTS_DIR = "lists"
    private const val INDEX_FILE = "lists/index.json"
    private const val BUILTIN_ASSET = "filters/omni-base.txt"
    private const val MANUAL_ID = "manual"

    private val domains = HashSet<String>()
    private val cosmeticRules = ArrayList<CosmeticRule>()

    val lists = mutableListOf<FilterList>()

    var enabled: Boolean = true
    var cosmeticEnabled: Boolean = true

    private var loaded = false

    data class CosmeticRule(val domains: List<String>, val selector: String)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        lists.clear()
        readIndex()
        if (lists.none { it.builtin }) {
            lists.add(
                FilterList(
                    id = "builtin",
                    name = "Omni starter list (ads & trackers)",
                    fileName = "builtin",
                    enabled = true,
                    builtin = true
                )
            )
        }
        rebuild(context)
        saveIndex()
    }

    fun reload(context: Context) {
        loaded = false
        load(context)
    }

    private fun readIndex() {
        val raw = Store.read(INDEX_FILE)
        if (raw.isBlank()) return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                lists.add(
                    FilterList(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        fileName = o.optString("fileName"),
                        enabled = o.optBoolean("enabled", true),
                        builtin = o.optBoolean("builtin", false),
                        domains = o.optInt("domains", 0),
                        cosmetic = o.optInt("cosmetic", 0),
                        importedAt = o.optLong("importedAt", 0L)
                    )
                )
            }
        } catch (t: Throwable) {
            lists.clear()
        }
    }

    private fun saveIndex() {
        val arr = JSONArray()
        lists.forEach { list ->
            arr.put(
                JSONObject()
                    .put("id", list.id)
                    .put("name", list.name)
                    .put("fileName", list.fileName)
                    .put("enabled", list.enabled)
                    .put("builtin", list.builtin)
                    .put("domains", list.domains)
                    .put("cosmetic", list.cosmetic)
                    .put("importedAt", list.importedAt)
            )
        }
        Store.write(INDEX_FILE, arr.toString(2))
    }

    private fun rebuild(context: Context) {
        domains.clear()
        cosmeticRules.clear()
        labels.clear()
        lists.forEach { list ->
            val text = if (list.builtin) {
                readAsset(context, BUILTIN_ASSET)
            } else {
                Store.read("$LISTS_DIR/${list.fileName}")
            }
            if (!list.enabled) {
                list.domains = 0
                list.cosmetic = 0
                return@forEach
            }
            val report = parseInto(text)
            list.domains = report.domains
            list.cosmetic = report.cosmetic
        }
    }

    private val labels = HashMap<String, String>()

    private fun readAsset(context: Context, asset: String): String = try {
        context.assets.open(asset).bufferedReader().use { it.readText() }
    } catch (t: Throwable) {
        ""
    }

    private fun parseInto(raw: String): ImportReport {
        var domainCount = 0
        var cosmeticCount = 0
        var skipped = 0
        raw.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.startsWith("#!")) {
                return@forEach
            }
            // Cosmetic filter: domains##selector  (##  #@#  #?#  #$# ...)
            val cosmeticIndex = line.indexOf("##")
            if (cosmeticIndex >= 0) {
                if (line.contains("#@#") || line.contains("#?#") || line.contains("#$#") || line.contains("#%#")) {
                    skipped++
                    return@forEach
                }
                val domainPart = line.substring(0, cosmeticIndex).trim()
                val selector = line.substring(cosmeticIndex + 2).trim()
                if (selector.isEmpty() || !isSafeSelector(selector)) {
                    skipped++
                    return@forEach
                }
                val domainList = if (domainPart.isEmpty()) {
                    emptyList()
                } else {
                    domainPart.split(',').map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() && it != "~" && !it.startsWith("~") }
                }
                if (domainPart.contains('~')) {
                    // Exception domains are not supported; skip instead of
                    // over-blocking a site.
                    skipped++
                    return@forEach
                }
                cosmeticRules.add(CosmeticRule(domainList, selector))
                cosmeticCount++
                return@forEach
            }
            if (line.startsWith("@@") || line.contains("##") || line.contains('$')) {
                skipped++
                return@forEach
            }
            val domain = extractDomain(line)
            if (domain == null) {
                skipped++
            } else {
                domains.add(domain)
                domainCount++
            }
        }
        return ImportReport(domainCount, cosmeticCount, skipped)
    }

    private fun extractDomain(line: String): String? {
        var candidate = line
        if (candidate.startsWith("||")) {
            candidate = candidate.substring(2)
            val cut = candidate.indexOfFirst { it == '^' || it == '/' || it == '*' }
            if (cut >= 0) candidate = candidate.substring(0, cut)
        } else {
            // hosts file style: "0.0.0.0 ads.example.com"
            val parts = candidate.split(' ', '\t').filter { it.isNotBlank() }
            if (parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::")) {
                candidate = parts[1]
            } else if (parts.size == 1) {
                candidate = parts[0]
            } else {
                return null
            }
        }
        candidate = candidate.trim().lowercase().trimEnd('.')
        if (candidate.startsWith("*.")) candidate = candidate.substring(2)
        if (candidate.length < 4 || !candidate.contains('.')) return null
        if (!candidate.matches(Regex("^[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}$"))) return null
        return candidate
    }

    /**
     * 30.3: sign-in, payment, captcha and bot-check hosts. They are never blocked at any level,
     * so a site that needs them keeps working.
     */
    private val safeHosts = listOf(
        "recaptcha.net", "gstatic.com", "googleapis.com", "hcaptcha.com", "challenges.cloudflare.com",
        "accounts.google.com", "accounts.youtube.com", "myaccount.google.com",
        "login.microsoftonline.com", "login.live.com", "appleid.apple.com",
        "js.stripe.com", "checkout.stripe.com", "paypal.com", "paypalobjects.com",
        "line.me", "access.line.me", "discord.com", "steampowered.com"
    )

    fun isSafeHost(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return safeHosts.any { host == it || host.endsWith(".$it") }
    }

    /**
     * 15.0 / 30.3: a sub-resource the reader should never load at this [level]. Nothing is blocked
     * when the level is Off or when the blocker is switched off. The page's own site and the
     * sign-in and captcha hosts are never blocked.
     *
     *  - Light: known ad networks, ad-tag addresses, and trackers.
     *  - Strong: also filter-list domains and ad-like subdomains.
     *  - Aggressive: also junk domains (throw-away TLDs, bare IPs) and pop-click tags.
     */
    fun isAdRequest(url: String, pageUrl: String? = null, level: BlockLevel = BlockLevel.LIGHT): Boolean {
        if (!enabled || level == BlockLevel.OFF) return false
        if (pageUrl != null && pageUrl.startsWith("http") && SiteIdentity.sameSite(pageUrl, url)) return false
        if (isSafeHost(url)) return false
        // 30.3: the abusive-ads list applies at every level above Off
        if (AbuseList.matches(url)) return true
        if (AdRules.isKnownAdHost(url) || AdRules.hasAdUrlFragment(url)) return true
        if (AdRules.isTrackerUrl(url)) return true
        if (level == BlockLevel.LIGHT) return false
        if (isBlocked(url) || AdRules.isAdSubdomain(url)) return true
        if (level == BlockLevel.STRONG) return false
        return AdRules.isJunkHost(url) || AdRules.isPopClick(url)
    }

    /**
     * 22.0: an ad network on its own (the known list, the filter lists, ad-tag address
     * fragments, pop-click tags). Refused even on a tap, except a tapped shortener.
     */
    fun isHardAdHost(url: String): Boolean =
        isKnownAdHost(url) || AdRules.hasAdUrlFragment(url) || AdRules.isPopClick(url)

    /** Blocks a request URL, keeping the main frame untouched. */
    fun isBlocked(url: String): Boolean {
        if (!enabled) return false
        val host = hostOf(url) ?: return false
        if (domains.isEmpty()) return false
        if (!host.contains('.')) return false
        return matchesDomain(host)
    }

    /**
     * 6.0: known ad / popunder networks by name.
     *
     * `isBlocked` only looks at the filter lists; a main-frame navigation to a
     * network that is famous for hijacking taps should be refused even when the
     * user has no list imported.
     */
    fun isKnownAdHost(url: String): Boolean {
        if (AdRules.isKnownAdHost(url)) return true
        val host = hostOf(url) ?: return false
        if (!host.contains('.')) return false
        return enabled && domains.isNotEmpty() && matchesDomain(host)
    }

    // 7.0: the pure rules live in [AdRules] so they can be unit-tested; these are
    // thin delegates that keep the call sites in MainActivity unchanged.

    fun isJunkHost(url: String): Boolean = AdRules.isJunkHost(url)

    fun isTrackerUrl(url: String): Boolean = AdRules.isTrackerUrl(url)

    fun allowsTap(url: String): Boolean = AdRules.allowsTap(url)

    /**
     * True when [url] is a destination no reader ever means to open: an ad
     * network, a burn-domain popunder or an ad API path. A host that is on the
     * imported filter lists counts too.
     */
    fun isAdDestination(url: String): Boolean {
        if (!url.startsWith("http")) return false
        if (AdRules.isAdDestination(url)) return true
        return isKnownAdHost(url)
    }


    private fun matchesDomain(host: String): Boolean {
        if (domains.contains(host)) return true
        var index = host.indexOf('.')
        while (index >= 0 && index < host.length - 1) {
            val parent = host.substring(index + 1)
            if (domains.contains(parent)) return true
            index = host.indexOf('.', index + 1)
        }
        return false
    }

    fun cosmeticCss(host: String): String {
        if (!cosmeticEnabled) return ""
        if (cosmeticRules.isEmpty()) return ""
        val builder = StringBuilder()
        var count = 0
        for (rule in cosmeticRules) {
            if (rule.domains.isNotEmpty() && rule.domains.none { domainApplies(it, host) }) continue
            builder.append(rule.selector).append("{display:none !important;}\n")
            count++
            if (count >= 4000 || builder.length > 250_000) break
        }
        return builder.toString()
    }

    private fun domainApplies(ruleDomain: String, host: String): Boolean {
        val a = ruleDomain.removePrefix("www.")
        val b = host.removePrefix("www.")
        return b == a || b.endsWith(".$a")
    }

    fun importList(context: Context, name: String, raw: String): ImportReport {
        load(context)
        val id = UUID.randomUUID().toString().replace("-", "").substring(0, 10)
        val fileName = "$id.txt"
        Store.dir(LISTS_DIR)
        Store.write("$LISTS_DIR/$fileName", raw)
        val list = FilterList(
            id = id,
            name = name.ifBlank { "Imported list" },
            fileName = fileName,
            enabled = true,
            builtin = false,
            importedAt = System.currentTimeMillis()
        )
        lists.add(list)
        rebuild(context)
        saveIndex()
        return ImportReport(list.domains, list.cosmetic, 0)
    }

    fun deleteList(context: Context, id: String) {
        val list = lists.firstOrNull { it.id == id } ?: return
        if (list.builtin) return
        Store.delete("$LISTS_DIR/${list.fileName}")
        lists.remove(list)
        rebuild(context)
        saveIndex()
    }

    fun setEnabled(context: Context, id: String, value: Boolean) {
        val list = lists.firstOrNull { it.id == id } ?: return
        list.enabled = value
        rebuild(context)
        saveIndex()
    }

    fun refresh(context: Context) {
        rebuild(context)
        saveIndex()
    }

    /** The host of [url]; see [AdRules.hostOf]. */
    fun hostOf(url: String): String? = AdRules.hostOf(url)


    /** Adds (or creates) the manual domain block list entry. */
    fun addManualDomain(context: Context, rawDomain: String): Boolean {
        load(context)
        val domain = rawDomain.trim().lowercase()
            .removePrefix("http://").removePrefix("https://").removePrefix("www.")
            .substringBefore('/')
        if (!domain.matches(Regex("^[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}$"))) return false
        var list = lists.firstOrNull { it.id == MANUAL_ID }
        if (list == null) {
            list = FilterList(
                id = MANUAL_ID,
                name = "Manual domain blocks",
                fileName = "manual.txt",
                enabled = true,
                builtin = false,
                importedAt = System.currentTimeMillis()
            )
            lists.add(list)
        }
        val existing = Store.read("$LISTS_DIR/manual.txt")
        val content = (if (existing.isBlank()) "! Omni manual blocks\n" else existing.trimEnd() + "\n") +
            "||" + domain + "^\n"
        Store.write("$LISTS_DIR/manual.txt", content)
        rebuild(context)
        saveIndex()
        return true
    }

    fun removeManualDomain(context: Context, domain: String): Boolean {
        load(context)
        val existing = Store.read("$LISTS_DIR/manual.txt")
        if (existing.isBlank()) return false
        val lines = existing.lines().filterNot { it.trim().equals("||$domain^", true) }
        Store.write("$LISTS_DIR/manual.txt", lines.joinToString("\n"))
        rebuild(context)
        saveIndex()
        return true
    }

    fun manualDomains(): List<String> {
        val existing = Store.read("$LISTS_DIR/manual.txt")
        if (existing.isBlank()) return emptyList()
        return existing.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("||") && trimmed.endsWith("^")) {
                trimmed.removePrefix("||").removeSuffix("^")
            } else {
                null
            }
        }
    }

    /** Rejects selectors that could smuggle CSS declarations. */
    fun isSafeSelector(selector: String): Boolean {
        if (selector.isEmpty() || selector.length > 600) return false
        if (selector.contains('{') || selector.contains('}') || selector.contains('@')) return false
        if (selector.contains("/*") || selector.contains('\\')) return false
        return true
    }
}
