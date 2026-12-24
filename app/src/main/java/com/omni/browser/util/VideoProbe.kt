package com.omni.browser.util

import com.omni.browser.browser.VideoScanner
import java.net.HttpURLConnection
import java.net.URL

/**
 * Turns a media URL into the quality ladder the download panel shows.
 *
 *  - an HLS master playlist is split into its variants (best quality first); each variant's
 *    bitrate is turned into an estimated file size from the video's length,
 *  - an HLS media playlist is one quality,
 *  - a progressive file is measured with a HEAD request,
 *  - DASH (`.mpd`) is listed but marked as not downloadable.
 */
object VideoProbe {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    private val LABELS = listOf(144, 240, 360, 480, 640, 720, 1080, 1440, 2160)

    fun probe(url: String, durationSeconds: Int): List<VideoScanner.Variant> {
        if (url.isBlank()) return emptyList()
        return try {
            val path = url.substringBefore('#').substringBefore('?').lowercase()
            when {
                path.endsWith(".m3u8") -> probeHls(url, durationSeconds)
                path.endsWith(".mpd") -> listOf(VideoScanner.Variant("DASH (not supported)", 0, 0, url, 0))
                else -> listOf(VideoScanner.Variant(fallbackLabel(url), 0, 0, url, contentLength(url)))
            }
        } catch (t: Throwable) {
            listOf(VideoScanner.Variant(fallbackLabel(url), 0, 0, url, 0))
        }
    }

    private fun probeHls(url: String, durationSeconds: Int): List<VideoScanner.Variant> {
        val text = fetchText(url) ?: return listOf(VideoScanner.Variant("HLS stream", 0, 0, url, 0))
        val parsed = HlsPlaylist.parse(text, url)
        if (parsed.variants.isEmpty()) {
            // a media playlist: a single quality; its size is estimated from its own length
            val media = parsed.media
            val seconds = if (durationSeconds > 0) durationSeconds.toDouble() else 0.0
            val bytes = if (seconds > 0) (2_500_000 * seconds / 8).toLong() else 0L
            val note = media?.unsupported
            val label = if (note != null) "HLS (not supported)" else "HLS stream"
            return listOf(VideoScanner.Variant(label, 0, 0, url, bytes))
        }
        return parsed.variants
            .sortedWith(compareByDescending<HlsPlaylist.Variant> { it.height }.thenByDescending { it.bandwidth })
            .map { variant ->
                val bytes = if (variant.bandwidth > 0 && durationSeconds > 0) {
                    variant.bandwidth.toLong() * durationSeconds / 8
                } else {
                    0L
                }
                VideoScanner.Variant(label(variant.height), variant.height, variant.bandwidth, variant.url, bytes)
            }
    }

    /** File size for a regular file, -1 when the server hides it. */
    fun contentLength(url: String): Long {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                requestMethod = "HEAD"
                setRequestProperty("User-Agent", UA)
            }
            val length = connection.contentLengthLong
            if (length > 0) length else -1L
        } catch (t: Throwable) {
            -1L
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    /** The text of a small resource (playlists), or null when it cannot be read. */
    fun fetchText(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader().use { it.readText().take(2_000_000) }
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

    private fun label(height: Int): String {
        if (height <= 0) return "auto"
        val known = LABELS.firstOrNull { it >= height - 40 && it <= height + 40 }
        return if (known != null) "${known}p" else "${height}p"
    }

    private fun fallbackLabel(url: String): String {
        val name = url.substringAfterLast('/').substringBefore('?')
        return if (name.isBlank()) "video" else name
    }

    /** KB / MB / GB / TB, as the download list shows it. */
    fun humanSize(bytes: Long): String = when {
        bytes <= 0 -> "size unknown"
        bytes >= 1024L * 1024L * 1024L * 1024L ->
            String.format(java.util.Locale.US, "%.2f TB", bytes / 1099511627776.0)
        bytes >= 1024L * 1024L * 1024L ->
            String.format(java.util.Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1024L * 1024L ->
            String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        else -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }
}
