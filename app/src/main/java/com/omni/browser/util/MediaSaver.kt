package com.omni.browser.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 12.0: saves a video the browser found as an `.mp4` file in Movies/Omni.
 *
 *  - An HLS stream (`.m3u8`) is read as the chosen quality, its segments are fetched four at a
 *    time but written in order, AES-128 segments are decrypted, and the result is converted.
 *  - A progressive file that is already MP4 is streamed straight into the library and resumes
 *    with an HTTP Range request if the connection drops.
 *  - Any other container (WebM, MKV, MOV, FLV, MPEG-TS) is downloaded, then copied into an MP4
 *    without re-encoding. The codecs must fit MP4 (H.264/H.265/MPEG-4 video, AAC sound).
 *
 * When a stream cannot be converted, the file is kept in its own container and the result says
 * so; nothing is ever renamed to `.mp4` while it is still another format.
 * DRM (Widevine, FairPlay, SAMPLE-AES) cannot be saved and is refused with a reason.
 */
object MediaSaver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

    private const val SEGMENT_THREADS = 4
    private const val ATTEMPTS = 4
    private const val CONNECT_MS = 20_000
    private const val READ_MS = 60_000

    sealed class Result {
        /** [uri] is the MediaStore content link (empty before Android 10); [converted] is false when the original container was kept. */
        data class Saved(
            val displayName: String,
            val location: String,
            val uri: String,
            val sizeBytes: Long,
            val converted: Boolean,
            val note: String
        ) : Result()

        data class Failed(val message: String) : Result()
    }

    private class Stop(message: String) : IOException(message)

    /** Blocking. Call from a worker thread. [onProgress] gets 0..100, or -1 when the total is unknown. */
    fun save(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (Int) -> Unit
    ): Result {
        val base = baseName(fileName)
        return try {
            val path = url.substringBefore('#').substringBefore('?').lowercase()
            when {
                path.endsWith(".mpd") -> Result.Failed("DASH streams are not supported yet")
                path.endsWith(".m3u8") -> saveHls(context, url, base, onProgress)
                else -> saveFile(context, url, base, onProgress)
            }
        } catch (t: Throwable) {
            Result.Failed(t.message ?: "Download failed")
        }
    }

    // ---------------------------------------------------------------- progressive files

    private fun saveFile(context: Context, url: String, base: String, onProgress: (Int) -> Unit): Result {
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        val ext = path.substringAfterLast('/', "").substringAfterLast('.', "")
        val total = VideoProbe.contentLength(url)
        val referer = refererFor(url)
        if (ext == "mp4" || ext == "m4v" || ext.isEmpty() && total <= 0L) {
            // already an MP4 (or unknown): stream it straight into the library, resumable
            val (written, location) = withTarget(context, "$base.mp4", "video/mp4") { output ->
                streamWithResume(url, referer, output, total, onProgress)
            }
            return Result.Saved("$base.mp4", location.first, location.second, written, true, "Saved as MP4")
        }
        // any other container: download, then convert without re-encoding
        val source = scratch(context, ".$ext")
        try {
            FileOutputStream(source).use { output -> streamWithResume(url, referer, output, total, onProgress) }
            return finish(context, source, base, container = ext.ifEmpty { "video" })
        } finally {
            source.delete()
        }
    }

    // ---------------------------------------------------------------- HLS

    private fun saveHls(context: Context, url: String, base: String, onProgress: (Int) -> Unit): Result {
        val text = VideoProbe.fetchText(url) ?: throw Stop("Could not read the stream playlist")
        val parsed = HlsPlaylist.parse(text, url)
        if (parsed.variants.isNotEmpty()) {
            // a master playlist: the caller already chose a quality, which is a media playlist.
            // Without that choice, take the best one.
            val best = HlsPlaylist.bestVariant(parsed.variants)?.url ?: throw Stop("The stream has no playable quality")
            return saveHls(context, best, base, onProgress)
        }
        val media = parsed.media ?: throw Stop("The stream playlist is empty")
        media.unsupported?.let { throw Stop(it) }
        if (media.segments.isEmpty()) throw Stop("The stream playlist is empty")

        val joined = scratch(context, ".ts")
        val keys = HashMap<String, ByteArray>()
        try {
            FileOutputStream(joined).use { output ->
                media.initUrl?.let { init -> output.write(fetchBytes(init, url, null)) }
                writeSegments(media.segments, url, output, keys, onProgress)
            }
            onProgress(100)
            return finish(context, joined, base, container = "ts")
        } finally {
            joined.delete()
        }
    }

    /** Fetches the segments [SEGMENT_THREADS] at a time and writes them in playlist order. */
    private fun writeSegments(
        segments: List<HlsPlaylist.Segment>,
        referer: String,
        output: OutputStream,
        keys: MutableMap<String, ByteArray>,
        onProgress: (Int) -> Unit
    ) {
        val pool = Executors.newFixedThreadPool(SEGMENT_THREADS)
        try {
            val pending = ArrayDeque<Future<ByteArray>>()
            var next = 0
            var done = 0
            while (done < segments.size) {
                while (pending.size < SEGMENT_THREADS && next < segments.size) {
                    val segment = segments[next++]
                    pending.add(pool.submit(Callable { fetchSegment(segment, referer, keys) }))
                }
                val bytes = pending.removeFirst().get()
                output.write(bytes)
                done++
                onProgress(((done * 100) / segments.size).coerceIn(0, 99))
            }
        } catch (t: java.util.concurrent.ExecutionException) {
            throw Stop(t.cause?.message ?: "A stream segment failed")
        } finally {
            pool.shutdownNow()
        }
    }

    private fun fetchSegment(segment: HlsPlaylist.Segment, referer: String, keys: MutableMap<String, ByteArray>): ByteArray {
        val range = if (segment.byteLength > 0) {
            "bytes=${segment.byteOffset}-${segment.byteOffset + segment.byteLength - 1}"
        } else {
            null
        }
        val raw = fetchBytes(segment.url, referer, range)
        val key = segment.key ?: return raw
        val keyBytes = synchronized(keys) {
            keys[key.uri] ?: fetchBytes(key.uri, referer, null).also { keys[key.uri] = it }
        }
        if (keyBytes.size != 16) throw Stop("The stream key has an unexpected size")
        val iv = key.iv ?: HlsPlaylist.sequenceIv(segment.sequence)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(raw)
    }

    private fun fetchBytes(url: String, referer: String, range: String?): ByteArray {
        var failure: IOException? = null
        for (attempt in 1..ATTEMPTS) {
            var connection: HttpURLConnection? = null
            try {
                connection = open(url, referer).apply { if (range != null) setRequestProperty("Range", range) }
                val code = connection.responseCode
                if (code !in 200..299) throw IOException("A stream part failed ($code)")
                return connection.inputStream.use { it.readBytes() }
            } catch (t: IOException) {
                failure = t
                Thread.sleep(600L * attempt)
            } finally {
                connection?.disconnect()
            }
        }
        throw Stop(failure?.message ?: "A stream part failed")
    }

    // ---------------------------------------------------------------- conversion

    /**
     * Turns [source] into an MP4 in the library. Remuxes when the codecs allow it; otherwise the
     * original container is saved under its own extension and the result says so.
     */
    private fun finish(context: Context, source: File, base: String, container: String): Result {
        val converted = scratch(context, ".mp4")
        try {
            val outcome = try {
                Remux.toMp4(source, converted)
            } catch (t: Throwable) {
                null
            }
            if (outcome != null && converted.length() > 0L) {
                val (written, location) = withTarget(context, "$base.mp4", "video/mp4") { output ->
                    converted.inputStream().use { it.copyTo(output) }
                    converted.length()
                }
                val note = when {
                    outcome.dropped.isEmpty() -> "Converted to MP4 without re-encoding"
                    else -> "Converted to MP4; ${outcome.dropped.size} track(s) could not be kept"
                }
                return Result.Saved("$base.mp4", location.first, location.second, written, true, note)
            }
            // could not convert: keep the real container, with an honest extension
            val real = containerOf(source) ?: container
            val name = "$base.$real"
            val (written, location) = withTarget(context, name, mimeFor(real)) { output ->
                source.inputStream().use { it.copyTo(output) }
                source.length()
            }
            return Result.Saved(
                name, location.first, location.second, written, false,
                "Not converted: this video's format cannot go into MP4, so the original file was kept"
            )
        } finally {
            converted.delete()
        }
    }

    /** The container from the file's first bytes: `mp4` (ftyp box), `ts` (MPEG-TS sync byte) or null. */
    private fun containerOf(file: File): String? {
        val head = ByteArray(12)
        val read = file.inputStream().use { it.read(head) }
        if (read < 8) return null
        if (head[4] == 'f'.code.toByte() && head[5] == 't'.code.toByte() && head[6] == 'y'.code.toByte() && head[7] == 'p'.code.toByte()) {
            return "mp4"
        }
        if (head[0] == 0x47.toByte()) return "ts"
        return null
    }

    // ---------------------------------------------------------------- network

    private fun open(url: String, referer: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_MS
            readTimeout = READ_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            // the Referer is the site's origin, which is what video hosts check
            val origin = refererFor(referer)
            if (origin.isNotEmpty()) setRequestProperty("Referer", origin)
        }

    /**
     * Copies a file into [output], counting bytes. When the connection drops, it asks for the rest
     * with a Range request, if the server supports that. Returns the number of bytes written.
     */
    private fun streamWithResume(
        url: String,
        referer: String,
        output: OutputStream,
        total: Long,
        onProgress: (Int) -> Unit
    ): Long {
        var written = 0L
        var failure: IOException? = null
        for (attempt in 1..ATTEMPTS) {
            var connection: HttpURLConnection? = null
            try {
                connection = open(url, referer).apply {
                    if (written > 0) setRequestProperty("Range", "bytes=$written-")
                }
                val code = connection.responseCode
                if (written > 0 && code != HttpURLConnection.HTTP_PARTIAL) {
                    throw Stop("The connection dropped and the server cannot resume it")
                }
                if (code !in 200..299) throw Stop("The server answered $code")
                connection.inputStream.use { input -> written = copy(input, output, written, total, onProgress) }
                if (total > 0 && written < total) throw IOException("The download stopped early")
                onProgress(100)
                return written
            } catch (t: IOException) {
                if (t is Stop) throw t
                failure = t
                Thread.sleep(800L * attempt)
            } finally {
                connection?.disconnect()
            }
        }
        throw Stop(failure?.message ?: "Download failed")
    }

    private fun copy(
        input: InputStream,
        output: OutputStream,
        start: Long,
        total: Long,
        onProgress: (Int) -> Unit
    ): Long {
        val buffer = ByteArray(128 * 1024)
        var written = start
        var lastReported = -1
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            written += read
            if (total > 0) {
                val percent = ((written * 100) / total).toInt().coerceIn(0, 99)
                if (percent != lastReported) {
                    lastReported = percent
                    onProgress(percent)
                }
            }
        }
        return written
    }

    // ---------------------------------------------------------------- storage

    private fun baseName(fileName: String): String {
        val withoutExt = fileName.trim().substringBeforeLast('.', fileName.trim())
        val cleaned = withoutExt.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(60)
        return if (cleaned.isBlank()) "video-" + System.currentTimeMillis() else cleaned
    }

    private fun scratch(context: Context, suffix: String): File =
        File(context.cacheDir, "dl-" + System.nanoTime() + suffix)

    /**
     * Writes into Movies/Omni through MediaStore on Android 10+. Returns the block's result and
     * the (location, content link) pair. Android 8–9 use the public Movies folder directly.
     */
    private fun <T> withTarget(context: Context, name: String, mime: String, block: (OutputStream) -> T): Pair<T, Pair<String, String>> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Omni")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw Stop("Could not create the file in Movies/Omni")
            try {
                val result = resolver.openOutputStream(uri)?.use { output -> block(output) }
                    ?: throw Stop("Could not open the new file")
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                return Pair(result, Pair("Movies/Omni", uri.toString()))
            } catch (t: Throwable) {
                try {
                    resolver.delete(uri, null, null)
                } catch (inner: Throwable) {
                    // ignore
                }
                throw t
            }
        }
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Omni")
        if (!folder.exists() && !folder.mkdirs()) throw Stop("Could not create Movies/Omni")
        val file = File(folder, name)
        try {
            val result = FileOutputStream(file).use { output -> block(output) }
            return Pair(result, Pair("Movies/Omni", ""))
        } catch (t: Throwable) {
            file.delete()
            throw t
        }
    }

    private fun refererFor(url: String): String = try {
        val parsed = URL(url)
        parsed.protocol + "://" + parsed.host + "/"
    } catch (t: Throwable) {
        ""
    }

    private fun mimeFor(ext: String): String = when (ext) {
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        else -> "video/mp4"
    }
}
