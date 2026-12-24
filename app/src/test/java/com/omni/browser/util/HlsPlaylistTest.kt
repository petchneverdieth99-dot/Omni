package com.omni.browser.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistTest {

    private val base = "https://cdn.example.com/show/index.m3u8"

    @Test
    fun masterPlaylistPicksHighestBandwidthNotFirstListed() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1280x720
            high/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=854x480
            mid/index.m3u8
        """.trimIndent()
        val parsed = HlsPlaylist.parse(text, base)
        assertEquals(3, parsed.variants.size)
        val best = HlsPlaylist.bestVariant(parsed.variants)!!
        assertEquals("https://cdn.example.com/show/high/index.m3u8", best.url)
        assertEquals(720, best.height)
        assertNull(parsed.media)
    }

    @Test
    fun mediaPlaylistKeepsSequenceAndByteRanges() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:4
            #EXT-X-MEDIA-SEQUENCE:7
            #EXT-X-BYTERANGE:1000@0
            #EXTINF:4.0,
            video.ts
            #EXT-X-BYTERANGE:1000
            #EXTINF:4.0,
            video.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val media = HlsPlaylist.parse(text, base).media!!
        assertTrue(media.ended)
        assertEquals(2, media.segments.size)
        assertEquals(7L, media.segments[0].sequence)
        assertEquals(1000L, media.segments[0].byteLength)
        assertEquals(0L, media.segments[0].byteOffset)
        // a range without an offset continues where the previous range ended
        assertEquals(1000L, media.segments[1].byteOffset)
        assertEquals("https://cdn.example.com/show/video.ts", media.segments[0].url)
    }

    @Test
    fun aes128KeyAppliesToFollowingSegmentsUntilChanged() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:0
            #EXT-X-KEY:METHOD=AES-128,URI="keys/a.key",IV=0x0000000000000000000000000000000A
            #EXTINF:2.0,
            s0.ts
            #EXTINF:2.0,
            s1.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:2.0,
            s2.ts
        """.trimIndent()
        val media = HlsPlaylist.parse(text, base).media!!
        assertEquals(null, media.unsupported)
        val first = media.segments[0].key!!
        assertEquals("https://cdn.example.com/show/keys/a.key", first.uri)
        assertArrayEquals(ByteArray(16) { i -> if (i == 15) 10 else 0 }, first.iv)
        assertEquals(first.uri, media.segments[1].key!!.uri)
        assertNull(media.segments[2].key)
    }

    @Test
    fun sampleAesAndUnknownProtectionAreReportedNotDownloaded() {
        val sample = "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"k\"\n#EXTINF:2,\na.ts\n"
        val reason = HlsPlaylist.parse(sample, base).media!!.unsupported
        assertTrue(reason!!.contains("DRM"))
        val widevine = "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,KEYFORMAT=\"com.widevine\",URI=\"k\"\n#EXTINF:2,\na.ts\n"
        assertTrue(HlsPlaylist.parse(widevine, base).media!!.unsupported != null)
    }

    @Test
    fun sequenceIvIsBigEndianInLastBytes() {
        val iv = HlsPlaylist.sequenceIv(0x0102L)
        assertEquals(16, iv.size)
        assertEquals(0x01.toByte(), iv[14])
        assertEquals(0x02.toByte(), iv[15])
        assertEquals(0.toByte(), iv[0])
    }

    @Test
    fun hexIvRejectsGarbageAndPads() {
        assertArrayEquals(ByteArray(16) { i -> if (i == 15) 1 else 0 }, HlsPlaylist.hexIv("0x1"))
        assertNull(HlsPlaylist.hexIv("0xZZ"))
        assertNull(HlsPlaylist.hexIv(""))
    }

    @Test
    fun plainTextIsNotAPlaylist() {
        val parsed = HlsPlaylist.parse("<html>hello</html>", base)
        assertTrue(parsed.variants.isEmpty())
        assertNull(parsed.media)
    }
}
