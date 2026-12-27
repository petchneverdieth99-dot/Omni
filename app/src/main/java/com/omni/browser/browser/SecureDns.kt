package com.omni.browser.browser

import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.omni.browser.data.SettingsRepository
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 21.0 / 24.0: the DNS choices. [SYSTEM] leaves the phone's own resolver in charge.
 */
object DnsProviders {
    const val SYSTEM = "system"

    class Provider(
        val id: String,
        val label: String,
        val url: String,
        val bootstrap: List<String>
    )

    val all: List<Provider> = listOf(
        Provider(
            "cloudflare", "Cloudflare (1.1.1.1)",
            "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1")
        ),
        Provider(
            "opendns", "OpenDNS",
            "https://doh.opendns.com/dns-query", listOf("208.67.222.222", "208.67.220.220")
        ),
        Provider(
            "google", "Google Public DNS (8.8.8.8)",
            "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4")
        )
    )

    fun find(id: String): Provider? = all.firstOrNull { it.id == id }
}

/**
 * 24.0: secure DNS without a VPN, the way Chrome's "Use secure DNS" works. Names are looked up
 * over HTTPS by the app itself; nothing is installed in the system and no VPN key appears.
 *
 * The browser asks [intercept] for each page and file it loads. The app fetches it over the chosen
 * provider and hands it back to the WebView, with the WebView's cookies. Anything the app cannot
 * fetch the same way (a body is sent, part of a file is asked for, the fetch fails) returns null,
 * and the WebView loads it on its own exactly as before, so a page never breaks because of this.
 */
object SecureDns {

    @Volatile private var chosen: String? = null
    @Volatile private var appClient: OkHttpClient? = null
    @Volatile private var pageClient: OkHttpClient? = null

    private val charsetPattern = Regex("charset=\"?([^\";\\s]+)", RegexOption.IGNORE_CASE)

    /** Request headers the app sets itself, so they are not copied from the WebView. */
    private val skipRequest = setOf(
        "host", "connection", "keep-alive", "accept-encoding", "cookie", "content-length",
        "transfer-encoding", "upgrade", "te", "expect", "range", "if-range", "if-match",
        "if-none-match", "if-modified-since", "if-unmodified-since", "proxy-connection"
    )

    /** Response headers that describe the old body, which is re-sent decoded. */
    private val skipResponse = setOf(
        "content-encoding", "content-length", "transfer-encoding", "connection", "keep-alive",
        "set-cookie", "set-cookie2", "alt-svc"
    )

    /** The DNS the reader chose: a provider id, or "system". */
    fun current(): String {
        chosen?.let { return it }
        val saved = SettingsRepository.dnsProvider
        chosen = saved
        return saved
    }

    fun setProvider(id: String) {
        chosen = if (DnsProviders.find(id) != null) id else DnsProviders.SYSTEM
        appClient = null
        pageClient = null
    }

    fun isSecure(): Boolean = DnsProviders.find(current()) != null

    /** The client for the app's own requests, such as translation. Same DNS as the browser. */
    fun client(): OkHttpClient {
        appClient?.let { return it }
        val built = build(current(), cookies = false)
        appClient = built
        return built
    }

    private fun build(id: String, cookies: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
        val provider = DnsProviders.find(id)
        if (provider != null) {
            val bootstrap = OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val doh = DnsOverHttps.Builder()
                .client(bootstrap)
                .url(provider.url.toHttpUrl())
                .bootstrapDnsHosts(provider.bootstrap.map { InetAddress.getByName(it) })
                .build()
            // a name the provider cannot answer falls back to the phone's own resolver
            builder.dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return try {
                        doh.lookup(hostname)
                    } catch (t: Exception) {
                        Dns.SYSTEM.lookup(hostname)
                    }
                }
            })
        }
        if (cookies) builder.addNetworkInterceptor(cookieBridge)
        return builder.build()
    }

    /**
     * The WebView's cookies travel with the app's own requests, and cookies the server sets come
     * back into the WebView's jar. Runs once per hop, so redirects keep their cookies too.
     */
    private val cookieBridge = Interceptor { chain ->
        val request = chain.request()
        val url = request.url.toString()
        val jar = CookieManager.getInstance()
        val cookie = jar.getCookie(url)
        val outgoing = if (!cookie.isNullOrBlank() && request.header("Cookie") == null) {
            request.newBuilder().header("Cookie", cookie).build()
        } else {
            request
        }
        val response = chain.proceed(outgoing)
        for (line in response.headers("Set-Cookie")) {
            jar.setCookie(url, line)
        }
        response
    }

    /**
     * The page or file the WebView asks for, fetched over the chosen DNS. Null means "let the
     * WebView load it itself" (nothing is chosen, a body is sent, part of a file is asked for,
     * the fetch failed, or the answer is a redirect the WebView must follow).
     */
    fun intercept(request: WebResourceRequest, userAgent: String?): WebResourceResponse? {
        if (!isSecure()) return null
        val method = request.method ?: return null
        if (method != "GET" && method != "HEAD") return null
        val url = request.url?.toString() ?: return null
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        val incoming = request.requestHeaders.orEmpty()
        if (incoming.keys.any { it.equals("Range", ignoreCase = true) }) return null

        val client = pageClient ?: build(current(), cookies = true).also { pageClient = it }
        var fetched: Response? = null
        return try {
            val builder = Request.Builder().url(url).method(method, null)
            for ((name, value) in incoming) {
                if (name.lowercase(Locale.ROOT) !in skipRequest) builder.header(name, value)
            }
            if (!userAgent.isNullOrBlank() && incoming.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                builder.header("User-Agent", userAgent)
            }
            val answer = client.newCall(builder.build()).execute()
            fetched = answer
            val code = answer.code
            val body = answer.body
            if (body == null || code in 300..399) {
                answer.close()
                return null
            }
            // a file the page offers for download stays a download, so the WebView fetches it
            if (answer.header("Content-Disposition")?.contains("attachment", ignoreCase = true) == true) {
                answer.close()
                return null
            }
            val contentType = answer.header("Content-Type")
            val mime = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
                ?: mimeFromUrl(url)
                ?: if (request.isForMainFrame) "text/html" else "application/octet-stream"
            val charset = contentType?.let { charsetPattern.find(it)?.groupValues?.get(1) }
            val headers = HashMap<String, String>()
            for (name in answer.headers.names()) {
                if (name.lowercase(Locale.ROOT) in skipResponse) continue
                headers[name] = answer.headers(name).joinToString(", ")
            }
            WebResourceResponse(
                mime,
                charset,
                code,
                answer.message.ifBlank { "OK" },
                headers,
                body.byteStream()
            )
        } catch (t: Throwable) {
            try {
                fetched?.close()
            } catch (ignored: Throwable) {
                // already closed
            }
            null
        }
    }

    private fun mimeFromUrl(url: String): String? {
        val extension = MimeTypeMap.getFileExtensionFromUrl(url)
        if (extension.isNullOrBlank()) return null
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase(Locale.ROOT))
    }
}
