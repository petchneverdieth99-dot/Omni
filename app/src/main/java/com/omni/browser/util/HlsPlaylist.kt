package com.omni.browser.util

import java.net.URL

/**
 * 12.0: reads an HLS playlist (`.m3u8`) the way the downloader needs it. Plain Kotlin, so the
 * unit tests run it on the JVM.
 *
 * - A master playlist lists its variants (`#EXT-X-STREAM-INF`); the best one is the highest
 *   bandwidth, not the first one listed.
 * - A media playlist lists its segments, the AES-128 key in force for each of them (`#EXT-X-KEY`),
 *   the byte ranges (`#EXT-X-BYTERANGE`) and the fMP4 init segment (`#EXT-X-MAP`).
 * - A stream the downloader cannot decrypt (SAMPLE-AES, or a key that needs a DRM system) is
 *   reported in [Media.unsupported] instead of being downloaded as garbage.
 */
object HlsPlaylist {

    data class Variant(val url: String, val bandwidth: Int, val height: Int)

    /** The key in force for a segment: AES-128 with its own IV, or null when there is no encryption. */
    class Key(val uri: String, val iv: ByteArray?)

    data class Segment(
        val url: String,
        val sequence: Long,
        val key: Key?,
        /** Byte range of the segment inside [url]; -1 when the whole file is the segment. */
        val byteLength: Long,
        val byteOffset: Long
    )

    data class Media(
        val initUrl: String?,
        val segments: List<Segment>,
        val ended: Boolean,
        /** Why the stream cannot be saved (DRM, SAMPLE-AES); null when it can. */
        val unsupported: String?
    )

    data class Parsed(val variants: List<Variant>, val media: Media?)

    fun parse(text: String, baseUrl: String): Parsed {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") || it.startsWith("#EXT") }) {
            // not a playlist at all: treat it as a single media file
            return Parsed(emptyList(), null)
        }
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            return Parsed(parseVariants(lines, baseUrl), null)
        }
        return Parsed(emptyList(), parseMedia(lines, baseUrl))
    }

    private fun parseVariants(lines: List<String>, baseUrl: String): List<Variant> {
        val variants = ArrayList<Variant>()
        var pending: String? = null
        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                pending = line
                continue
            }
            if (line.startsWith("#")) continue
            val info = pending ?: continue
            val bandwidth = attribute(info, "BANDWIDTH")?.toIntOrNull()
                ?: attribute(info, "AVERAGE-BANDWIDTH")?.toIntOrNull() ?: 0
            val height = attribute(info, "RESOLUTION")?.substringAfter('x', "")?.toIntOrNull() ?: 0
            variants.add(Variant(resolve(baseUrl, line), bandwidth, height))
            pending = null
        }
        return variants
    }

    private fun parseMedia(lines: List<String>, baseUrl: String): Media {
        var sequence = 0L
        var key: Key? = null
        var initUrl: String? = null
        var unsupported: String? = null
        var ended = false
        var nextRange: Pair<Long, Long>? = null
        var lastRangeEnd = -1L
        var index = 0L
        val segments = ArrayList<Segment>()
        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = attribute(line, "METHOD") ?: "NONE"
                    val keyFormat = attribute(line, "KEYFORMAT")
                    when {
                        method == "NONE" -> key = null
                        method == "AES-128" && (keyFormat == null || keyFormat == "identity") -> {
                            val uri = attribute(line, "URI")
                            if (uri.isNullOrBlank()) {
                                unsupported = "The stream key is missing"
                            } else {
                                key = Key(resolve(baseUrl, uri), attribute(line, "IV")?.let { hexIv(it) })
                            }
                        }
                        method == "SAMPLE-AES" -> unsupported = "This stream uses sample encryption (DRM) and cannot be saved"
                        else -> unsupported = "This stream uses a protection ($method) that cannot be saved"
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    attribute(line, "URI")?.let { initUrl = resolve(baseUrl, it) }
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val spec = line.substringAfter(':').trim()
                    val length = spec.substringBefore('@').toLongOrNull() ?: -1L
                    val offset = if (spec.contains('@')) spec.substringAfter('@').toLongOrNull() ?: 0L else lastRangeEnd
                    if (length > 0) nextRange = Pair(length, offset)
                }
                line.startsWith("#EXT-X-ENDLIST") -> ended = true
                line.startsWith("#") -> Unit
                else -> {
                    var length = -1L
                    var offset = -1L
                    nextRange?.let { (l, o) ->
                        length = l
                        offset = o
                        lastRangeEnd = o + l
                    }
                    nextRange = null
                    segments.add(
                        Segment(
                            url = resolve(baseUrl, line),
                            sequence = sequence + index,
                            key = key,
                            byteLength = length,
                            byteOffset = offset
                        )
                    )
                    index++
                }
            }
        }
        return Media(initUrl, segments, ended, unsupported)
    }

    /** The highest bandwidth variant; the first one listed when none states a bandwidth. */
    fun bestVariant(variants: List<Variant>): Variant? =
        variants.maxWithOrNull(compareBy<Variant> { it.bandwidth }.thenBy { it.height })

    /** The IV of a segment without an explicit one: its media sequence number, 128-bit big-endian. */
    fun sequenceIv(sequence: Long): ByteArray {
        val iv = ByteArray(16)
        for (i in 0 until 8) {
            iv[15 - i] = ((sequence ushr (8 * i)) and 0xFF).toByte()
        }
        return iv
    }

    /** `0x…` hexadecimal IV, left-padded to 16 bytes; null when it is not hexadecimal. */
    fun hexIv(text: String): ByteArray? {
        val hex = text.trim().removePrefix("0x").removePrefix("0X")
        if (hex.isEmpty() || hex.length > 32 || hex.any { Character.digit(it, 16) < 0 }) {
            return null
        }
        val padded = hex.padStart(32, '0')
        return ByteArray(16) { i -> padded.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    /** The value of an attribute (`NAME=value` or `NAME="value"`) in a playlist tag. */
    fun attribute(line: String, name: String): String? {
        val pattern = Regex("(?:^|[:,])\\s*" + Regex.escape(name) + "=(\"[^\"]*\"|[^,]*)")
        val raw = pattern.find(line)?.groupValues?.get(1) ?: return null
        return raw.trim().removeSurrounding("\"")
    }

    fun resolve(base: String, relative: String): String = try {
        URL(URL(base), relative).toString()
    } catch (t: Throwable) {
        relative
    }
}
