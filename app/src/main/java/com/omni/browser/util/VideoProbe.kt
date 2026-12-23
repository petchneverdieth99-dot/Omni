package com.omni.browser.util

import com.omni.browser.browser.VideoScanner
import java.net.HttpURLConnection
import java.net.URL

/**
 * Turns a media URL into the quality ladder the download panel shows.
 *
 *  - an HLS master playlist (`#EXT-X-STREAM-INF`) is split into its variants and
 *    each variant's bitrate is turned into an estimated file size,
 *  - a progressive `mp4`/`webm` file is measured with a HEAD request,
 *  - anything else is listed as one entry with unknown size.
 */
object VideoProbe {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    private val LABELS = listOf(144 to "144p", 240 to "240p", 360 to "360p", 480 to "480p", 640 to "640p", 720 to "720p", 1080 to "1080p")

    fun probe(url: String, durationSeconds: Int): List<VideoScanner.Variant> {
        if (url.isBlank()) return emptyList()
        return try {
            when {
                url.contains(".m3u8") -> probeHls(url, durationSeconds)
                url.contains(".mpd") -> listOf(
                    VideoScanner.Variant("DASH stream", 0, 0, url, 0)
                )
                else -> probeFile(url)
            }
        } catch (t: Throwable) {
            listOf(VideoScanner.Variant(fallbackLabel(url), 0, 0, url, 0))
        }
    }

    private fun probeHls(url: String, durationSeconds: Int): List<VideoScanner.Variant> {
        val text = fetchText(url) ?: return listOf(VideoScanner.Variant("HLS stream", 0, 0, url, 0))
        if (!text.contains("#EXT-X-STREAM-INF")) {
            // a media playlist: a single quality, size = segments * bitrate guess
            return listOf(
                VideoScanner.Variant(
                    "HLS stream",
                    0,
                    0,
                    url,
                    estimateFromSegments(text)
                )
            )
        }
        val variants = ArrayList<VideoScanner.Variant>()
        val lines = text.lines()
        var pending: String? = null
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-STREAM-INF")) {
                pending = trimmed
                continue
            }
            if (pending != null && trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                val info = pending
                val bandwidth = Regex("BANDWIDTH=(\\d+)").find(info)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val height = Regex("RESOLUTION=\\d+x(\\d+)").find(info)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val variantUrl = resolve(url, trimmed)
                val seconds = if (durationSeconds > 0) durationSeconds else 0
                val bytes = if (bandwidth > 0 && seconds > 0) bandwidth.toLong() * seconds / 8 else 0L
                variants.add(
                    VideoScanner.Variant(label(height), height, bandwidth, variantUrl, bytes)
                )
                pending = null
            }
        }
        if (variants.isEmpty()) {
            return listOf(VideoScanner.Variant("HLS stream", 0, 0, url, 0))
        }
        return variants.sortedByDescending { it.height }
    }

    private fun probeFile(url: String): List<VideoScanner.Variant> {
        val size = contentLength(url)
        return listOf(
            VideoScanner.Variant(
                fallbackLabel(url),
                0,
                0,
                url,
                size
            )
        )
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

    fun fetchText(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 20_000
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

    private fun estimateFromSegments(playlist: String): Long {
        var seconds = 0.0
        playlist.lines().forEach { line ->
            if (line.startsWith("#EXTINF:")) {
                line.removePrefix("#EXTINF:").substringBefore(',').toDoubleOrNull()?.let { seconds += it }
            }
        }
        // 2.5 Mbit/s is the mobile HLS average; only used for the size hint.
        return (seconds * 2_500_000 / 8).toLong()
    }

    private fun resolve(base: String, relative: String): String = try {
        URL(URL(base), relative).toString()
    } catch (t: Throwable) {
        relative
    }

    private fun label(height: Int): String {
        if (height <= 0) return "auto"
        val known = LABELS.firstOrNull { it.first >= height - 40 && it.first <= height + 40 }
        return known?.second ?: (height.toString() + "p")
    }

    private fun fallbackLabel(url: String): String {
        val name = url.substringAfterLast('/').substringBefore('?')
        return if (name.isBlank()) "video" else name
    }

    /** "12.4 MB", "840 KB" - what the panel shows next to each quality. */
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
