package com.omni.browser.util

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * 12.0: puts a video into an MP4 file without re-encoding it. The compressed pictures and sound
 * are copied as they are, which takes seconds, and the quality is unchanged.
 *
 * It works for the containers Android can read (MPEG-TS, WebM, Matroska, MP4) as long as the
 * codecs can live in an MP4 (H.264, H.265, MPEG-4 video and AAC sound). A track that cannot be
 * kept is left out and named in the result; if no video can be kept at all, the result is null
 * and the caller saves the original file.
 */
object Remux {

    /** The sound and picture codecs an MP4 file can hold. */
    private val MP4_VIDEO = setOf("video/avc", "video/hevc", "video/mp4v-es")
    private val MP4_AUDIO = setOf("audio/mp4a-latm")
    private const val BUFFER_BYTES = 4 * 1024 * 1024

    /** What was kept: the video codec and the names of the tracks that were left out. */
    class Outcome(val videoCodec: String, val dropped: List<String>)

    /** Blocking. Writes [output] (an .mp4 file) and returns what was kept, or null. */
    fun toMp4(input: File, output: File): Outcome? {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            extractor.setDataSource(input.absolutePath)
            val count = extractor.trackCount
            val keep = IntArray(count) { -1 }
            val formats = arrayOfNulls<MediaFormat>(count)
            val dropped = ArrayList<String>()
            var videoCodec: String? = null
            var videoTaken = false
            var audioTaken = false
            var bufferSize = BUFFER_BYTES
            for (i in 0 until count) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                formats[i] = format
                when {
                    mime.startsWith("video/") && !videoTaken && mime in MP4_VIDEO -> {
                        keep[i] = 0
                        videoTaken = true
                        videoCodec = mime
                    }
                    mime.startsWith("audio/") && !audioTaken && mime in MP4_AUDIO -> {
                        keep[i] = 0
                        audioTaken = true
                    }
                    mime.startsWith("video/") || mime.startsWith("audio/") -> dropped.add(mime)
                    else -> Unit
                }
                if (keep[i] >= 0 && format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    bufferSize = maxOf(bufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }
            if (!videoTaken) return null

            val outputs = IntArray(count) { -1 }
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            for (i in 0 until count) {
                if (keep[i] < 0) continue
                val format = formats[i] ?: continue
                outputs[i] = muxer.addTrack(format)
                extractor.selectTrack(i)
            }
            muxer.start()
            started = true

            val buffer = ByteBuffer.allocate(bufferSize.coerceAtMost(16 * 1024 * 1024))
            val info = MediaCodec.BufferInfo()
            val firstTime = LongArray(count) { Long.MIN_VALUE }
            var written = 0L
            while (true) {
                val track = extractor.sampleTrackIndex
                if (track < 0) break
                if (outputs[track] < 0) {
                    extractor.advance()
                    continue
                }
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val time = extractor.sampleTime
                if (firstTime[track] == Long.MIN_VALUE) firstTime[track] = time
                info.offset = 0
                info.size = size
                info.presentationTimeUs = maxOf(0L, time - firstTime[track])
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                muxer.writeSampleData(outputs[track], buffer, info)
                written++
                extractor.advance()
            }
            if (written == 0L) {
                output.delete()
                return null
            }
            return Outcome(videoCodec ?: "video", dropped)
        } catch (t: Throwable) {
            output.delete()
            return null
        } finally {
            try {
                if (started) muxer?.stop()
            } catch (t: Throwable) {
                // a muxer that failed to stop leaves a file that is discarded below
            }
            try {
                muxer?.release()
            } catch (t: Throwable) {
                // nothing else to release
            }
            try {
                extractor.release()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }
}
