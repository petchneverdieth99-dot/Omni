package com.omni.browser.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Saves a video the browser found, without leaving a half written file behind.
 *
 * Progressive files (mp4 / webm) are streamed straight into the public Movies
 * folder. HLS streams are fetched segment by segment and stitched into one
 * `.ts` file, which every video player on the phone can open.
 */
object MediaSaver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    sealed class Result {
        data class Saved(val displayName: String, val location: String) : Result()
        data class Failed(val message: String) : Result()
    }

    /** Blocking. Call from a worker thread. [onProgress] gets 0..100 or -1 when unknown. */
    fun save(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit
    ): Result {
        return try {
            if (url.contains(".m3u8")) saveHls(context, url, fileName, onProgress)
            else saveFile(context, url, fileName, onProgress)
        } catch (t: Throwable) {
            Result.Failed(t.message ?: "Download failed")
        }
    }

    private fun safeName(fileName: String): String {
        val cleaned = fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(60)
        return if (cleaned.isBlank()) "video-" + System.currentTimeMillis() else cleaned
    }

    private fun saveFile(context: Context, url: String, fileName: String, onProgress: (Int) -> Unit): Result {
        val name = safeName(fileName).let { if (it.contains('.')) it else "$it.mp4" }
        val total = VideoProbe.contentLength(url)
        return openTarget(context, name, mimeOf(name)) { output ->
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Referer", refererFor(url))
            }
            try {
                if (connection.responseCode !in 200..299) {
                    return@openTarget Result.Failed("The server answered ${connection.responseCode}")
                }
                connection.inputStream.use { input ->
                    val buffer = ByteArray(128 * 1024)
                    var written = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) onProgress(((written * 100) / total).toInt().coerceIn(0, 99))
                    }
                }
                onProgress(100)
                Result.Saved(name, "Movies/Omni")
            } finally {
                try {
                    connection.disconnect()
                } catch (t: Throwable) {
                    // ignore
                }
            }
        }
    }

    private fun saveHls(context: Context, url: String, fileName: String, onProgress: (Int) -> Unit): Result {
        val playlist = VideoProbe.fetchText(url)
            ?: return Result.Failed("Could not read the stream playlist")
        if (playlist.contains("#EXT-X-KEY") && playlist.contains("URI=")) {
            return Result.Failed("This stream is encrypted (DRM) and cannot be saved")
        }
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            // A master playlist: follow its first variant, which is the smallest one
            // the site offers and therefore the quickest to fetch.
            val firstVariant = playlist.lines()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: return Result.Failed("The stream has no playable variant")
            return saveHls(context, resolve(url, firstVariant), fileName, onProgress)
        }

        // fMP4 playlists carry an init segment; without it the saved file is useless.
        var mapUrl = ""
        val segments = ArrayList<String>()
        playlist.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXT-X-MAP") && trimmed.contains("URI=")) {
                val raw = trimmed.substringAfter("URI=\"", "").substringBefore("\"")
                if (raw.isNotEmpty()) mapUrl = resolve(url, raw)
                return@forEach
            }
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            segments.add(resolve(url, trimmed))
        }
        if (segments.isEmpty()) return Result.Failed("The stream playlist is empty")

        // 6.0: always hand back a .mp4, as asked. An fMP4 playlist plus its init
        // segment is a real MP4; a classic .ts playlist is MPEG-TS that most players
        // read anyway (VLC/MX always do).
        val name = safeName(fileName).let { if (it.contains('.')) it else "$it.mp4" }
        return openTarget(context, name, "video/mp4") { output ->
            if (mapUrl.isNotEmpty()) {
                downloadSegment(mapUrl, url, output)
            }
            segments.forEachIndexed { index, segment ->
                downloadSegment(segment, url, output)
                onProgress((((index + 1) * 100) / segments.size).coerceIn(0, 99))
            }
            onProgress(100)
            Result.Saved(name, "Movies/Omni")
        }
    }

    private fun downloadSegment(segment: String, referer: String, output: OutputStream) {
        val connection = (URL(segment).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Referer", refererFor(referer))
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("A stream segment failed (${connection.responseCode})")
            }
            connection.inputStream.use { input -> input.copyTo(output) }
        } finally {
            try {
                connection.disconnect()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    /**
     * Writes into Movies/Omni through MediaStore on Android 10+, and into the
     * public Movies folder on older releases.
     */
    private fun openTarget(
        context: Context,
        name: String,
        mime: String,
        block: (OutputStream) -> Result
    ): Result {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Omni")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result.Failed("Could not create the file in Movies/Omni")
            try {
                val result = resolver.openOutputStream(uri)?.use { output -> block(output) }
                    ?: return Result.Failed("Could not open the new file")
                val finalValues = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, finalValues, null, null)
                return result
            } catch (t: Throwable) {
                try {
                    resolver.delete(uri, null, null)
                } catch (inner: Throwable) {
                    // ignore
                }
                return Result.Failed(t.message ?: "Download failed")
            }
        }
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Omni")
        if (!folder.exists() && !folder.mkdirs()) return Result.Failed("Could not create Movies/Omni")
        val file = File(folder, name)
        return try {
            FileOutputStream(file).use { output -> block(output) }
        } catch (t: Throwable) {
            file.delete()
            Result.Failed(t.message ?: "Download failed")
        }
    }

    private fun refererFor(url: String): String = try {
        val parsed = URL(url)
        parsed.protocol + "://" + parsed.host + "/"
    } catch (t: Throwable) {
        ""
    }

    private fun resolve(base: String, relative: String): String = try {
        URL(URL(base), relative).toString()
    } catch (t: Throwable) {
        relative
    }

    private fun mimeOf(name: String): String = when {
        name.endsWith(".webm") -> "video/webm"
        name.endsWith(".mkv") -> "video/x-matroska"
        name.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
        else -> "video/mp4"
    }
}
