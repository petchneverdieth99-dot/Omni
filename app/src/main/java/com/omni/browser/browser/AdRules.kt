package com.omni.browser.browser

/**
 * 7.0: the ad-destination rules, as pure string work.
 *
 * Everything here is deliberately free of `android.*` so the exact rules that
 * decide "does this navigation get to open a tab?" are unit-tested on a plain JVM
 * (`BlockerRulesTest`). [Blocker] keeps the stateful half — the filter lists — and
 * delegates the pure half to this object.
 */
object AdRules {

    /**
     * The host of [url], without `android.net.Uri`.
     *
     * Understands `scheme://host:port/path?query#fragment`, user info, a trailing
     * root dot, and scheme-less input (`//host/x`, `host`).
     */
    fun hostOf(url: String): String? {
        if (url.isBlank()) return null
        val raw = url.trim()
        // `about:blank`, `data:`, `omni://home` are not web hosts
        val opaqueScheme = raw.substringBefore(':', "").isNotEmpty() &&
            raw.substringBefore(':', "").all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }
        val afterScheme = when {
            raw.contains("://") -> raw.substringAfter("://")
            opaqueScheme -> return null
            else -> raw.removePrefix("//")
        }
        val cut = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = (if (cut >= 0) afterScheme.substring(0, cut) else afterScheme)
            .substringAfterLast('@')
        if (authority.isEmpty()) return null
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']') + "]"
        } else {
            authority.substringBefore(':')
        }
        return host.lowercase().trimEnd('.').ifEmpty { null }
    }

    /**
     * Networks that are famous for hijacking a tap into whole tabs. A main-frame
     * navigation to one of these is refused even when no filter list is imported.
     */
    val knownAdHosts = listOf(
        // 15.0: more ad, pop-under and push networks. The two trash tabs seen on device
        // (gleamingcount.com and adv.clickadu.net) are among them.
        "gleamingcount.com", "clickadu.net", "clickadu.com", "clickadu.org", "clickadu.io",
        "popads.net", "popcash.net", "propellerads.com", "propu.sh", "exoclick.com", "exosrv.com",
        "trafficjunky.net", "trafficstars.com", "juicyads.com", "adcash.com", "adcash.net",
        "onclickads.net", "admaven.com", "monetag.com", "richpush.co", "pushhouse.net", "pushwhy.com",
        "pusherr.com", "aclib.net", "a-ads.com", "bidvertiser.com", "zeropark.com", "plugrush.com",
        "adspyglass.com", "clickaine.com", "hilltopads.net", "adsterra.net", "popunder.net",
        "popmyads.com", "mobidea.com", "revcontent.com", "mgid.com", "taboola.com", "outbrain.com",
        "popads.net", "popcash.net", "popmyads.com", "propellerads.com", "propellerpops.com",
        "adsterra.com", "adsterra.org", "hilltopads.net", "clickadu.com", "exoclick.com",
        "juicyads.com", "tsyndicate.com", "tsyndicate.net", "realsrv.com", "exosrv.com",
        "adcash.com", "bidvertiser.com", "onclickads.net", "onclckds.com", "mgid.com",
        "revcontent.com", "zergnet.com", "trafficjunky.net", "awempire.com",
        "ero-advertising.com", "adxpansion.com", "clickaine.com", "adnium.com",
        "trafficfactory.biz", "traffichaus.com", "adf.ly", "shorte.st", "ouo.io",
        "linkvertise.com", "safelinkconverter.com", "ad-maven.com", "go.pub2srv.com",
        "pemsrv.com", "dtscout.com", "srvtrck.com",
        // 7.0: reported by a reader whose tabs were being taken away
        "routhskabaka.cyou", "pm8club.com", "pm8.club", "profitablecpmgate.com",
        "profitablegatecpm.com", "clickadilla.com", "trafficstars.com", "adskeeper.com",
        "moonclk.com", "onclickalgo.com", "clksite.com", "pushnami.com", "push-mania.com",
        "connectad.io", "adservetools.com", "nativo.com", "teads.tv", "smaato.net",
        "inmobi.com", "startapp.com", "applovin.com", "unityads.unity3d.com",
        "vungle.com", "chartboost.com", "ironsrc.com", "adsrvr.org",
        "googleadservices.com", "doubleclick.net", "googlesyndication.com",
        "clickadu.com", "clickadu.net", "clickadu.org", "adv.clickadu.net",
        "sklnk.clickadu.net", "googleadsserving.cn", "adservice.google.com",
        "pagead2.googlesyndication.com",
        "partner.googleadservices.com", "securepubads.g.doubleclick.net",
        "stats.g.doubleclick.net", "cm.g.doubleclick.net", "amazon-adsystem.com",
        "taboola.com", "outbrain.com", "criteo.com", "rubiconproject.com",
        "pubmatic.com", "openx.net", "adnxs.com", "casalemedia.com", "33across.com",
        "sharethrough.com", "moatads.com", "serving-sys.com", "media.net",
        "zedo.com", "adroll.com", "smartadserver.com", "yieldmo.com", "triplelift.com",
        "popunder.net", "popunderjs.com", "popunderx.com", "popunder.com",
        // 8.0: the adult pop-under networks, and the landing sites their taps are sent to
        "wantboobs.com", "hornystudents.com", "plugrush.com", "adultadworld.com",
        // 19.0: the trash tab from a video page (an ad host on a made-up domain and its pop-up landing site)
        "vampsferring.qpon", "guza888b.com", "av-th.net"
    )

    /**
     * 8.0: the tag a pop-under network puts on every click it sends out (`click_id=pop`
     * followed by a digit, as in `click_id=pop20261223.6b2c…`), and the landing page
     * path `/sexpops`. A plain `click_id=popular` is not a match.
     */
    private val popClickPattern = Regex("click_id=pop\\d|/sexpops", RegexOption.IGNORE_CASE)

    fun isPopClick(url: String): Boolean = popClickPattern.containsMatchIn(url)

    /**
     * Cheap throw-away TLDs popunders burn and discard. They are only refused for
     * *automatic* navigations — a link the reader taps is never judged by TLD.
     */
    val junkTlds = listOf(
        "cyou", "cfd", "icu", "sbs", "zest", "beauty", "makeup", "hair", "skin",
        "boats", "monster", "rest", "quest", "autos", "buzz", "surf",
        // 19.0: free or throw-away domains that ad tags are served from
        "qpon", "gq", "ml", "tk", "ga", "cf", "pw"
    )

    /**
     * 7.2: the first label of a host, when it is the word ad servers always put
     * there. `adv.clickadu.net` (the trash tab that was still opening) is caught by
     * "adv." alone, which is why it is here as a rule and not as one more list entry.
     */
    val adSubdomainPrefixes = listOf(
        "adv.", "ads.", "adx.", "adserv", "adserver.", "trk.",
        "click.", "clicks.", "popunder.", "popads.", "adclick.", "ad-delivery."
    )

    /** Path shapes only ad networks use, e.g. tsyndicate's `/api/v1/direct/`. */
    val trackerPaths = listOf(
        "/sklnk/", "/sklnk", "/api/v1/direct/", "/api/v2/direct/", "/api/direct/", "/direct/",
        "/register?invitecode=", "/invitecode=", "/offer/", "/click?", "/popunder",
        "/click.php", "/redirect.php", "/ad.php?", "/promo?", "/vignette",
        "/native/", "/push/", "/fp/", "/xhr/click", "/adserver/", "/delivery/"
    )

    /** Host words only ad-serving infrastructure uses in its first label. */
    private val trackerHostWords = listOf(
        "popunder", "popads", "popcash", "popmyads", "syndic", "adserv", "adserver",
        "adtrack", "tracker", "clicktrack", "clksite", "directad", "dtscout"
    )

    /**
     * Hosts the reader may legitimately be *tapping through* — link shorteners and
     * ad gateways that sit in front of a real file. A tap on one is honoured; an
     * automatic navigation to one is not.
     */
    val tapAllowedHosts = listOf(
        "adf.ly", "shorte.st", "ouo.io", "linkvertise.com", "safelinkconverter.com",
        "ouo.press", "bc.vc", "shrinkme.io", "shrinkearn.com", "exe.io", "fc.lc"
    )

    /**
     * 19.0: parts of an ad tag's address that no ordinary page uses, matched on any host so a
     * real site (for example a novel site that shows one ad) keeps working.
     */
    val adUrlFragments = listOf("pubadx.html", "/ads/pubadx", "ck9=eyj", "source=av-th.net", "av-th.net/")

    fun hasAdUrlFragment(url: String): Boolean {
        val lower = url.lowercase()
        return adUrlFragments.any { lower.contains(it) }
    }

    fun isKnownAdHost(url: String): Boolean {
        val host = hostOf(url) ?: return false
        if (!host.contains('.')) return false
        return knownAdHosts.any { host == it || host.endsWith("." + it) }
    }

    fun isJunkHost(url: String): Boolean {
        val host = hostOf(url) ?: return false
        val tld = host.substringAfterLast('.', "")
        if (tld.isNotEmpty() && junkTlds.contains(tld)) return true
        // a public bare IPv4 is where popunders park; a private one is a LAN
        // server the reader is deliberately using, so it never counts
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.isNotEmpty() && it.length <= 3 && it.all { c -> c.isDigit() } }) {
            val octets = parts.map { it.toIntOrNull() ?: return false }
            return !isPrivateIpv4(octets)
        }
        // a long all-digit first label is the same trick with a fake TLD
        val label = host.substringBefore('.')
        return label.length >= 7 && label.all { it.isDigit() }
    }

    private fun isPrivateIpv4(parts: List<Int>): Boolean {
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31) ||
            (a == 169 && b == 254)
    }

    fun isTrackerUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (trackerPaths.none { lower.contains(it) }) return false
        val host = hostOf(url) ?: return false
        // a real site's own path can contain "/offer/" or "/register?inviteCode=",
        // so the path only counts together with a host that is known-bad or named
        // like ad infrastructure
        val label = host.substringBefore('.')
        return isKnownAdHost(url) || isJunkHost(url) ||
            trackerHostWords.any { label.contains(it) }
    }

    fun allowsTap(url: String): Boolean {
        val host = hostOf(url) ?: return false
        return tapAllowedHosts.any { host == it || host.endsWith("." + it) }
    }

    /** True when the host *starts* with one of the words only ad servers use. */
    fun isAdSubdomain(url: String): Boolean {
        val host = hostOf(url) ?: return false
        if (!host.contains('.')) return false
        return adSubdomainPrefixes.any { host.startsWith(it) }
    }

    /** True when [url] is a destination no reader ever means to open. */
    fun isAdDestination(url: String): Boolean {
        if (!url.startsWith("http")) return false
        return isKnownAdHost(url) || isJunkHost(url) || isTrackerUrl(url) || isAdSubdomain(url) ||
            isPopClick(url) || hasAdUrlFragment(url)
    }
}
