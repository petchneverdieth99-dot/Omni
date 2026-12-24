package com.omni.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaSnifferTest {

    @Test
    fun kindsOfVideoRequests() {
        assertEquals("hls", MediaSniffer.kindOf("https://a.test/x/master.m3u8?token=1", null))
        assertEquals("mp4", MediaSniffer.kindOf("https://a.test/clip.MP4#t=3", null))
        assertEquals("webm", MediaSniffer.kindOf("https://a.test/clip.webm", null))
        assertEquals("dash", MediaSniffer.kindOf("https://a.test/manifest.mpd", null))
        assertEquals("video", MediaSniffer.kindOf("https://a.test/watch?id=9", "video/mp4,*/*"))
    }

    @Test
    fun streamPiecesAndImagesAreNotListed() {
        assertNull(MediaSniffer.kindOf("https://a.test/seg-0001.ts", null))
        assertNull(MediaSniffer.kindOf("https://a.test/frag.m4s", null))
        assertNull(MediaSniffer.kindOf("https://a.test/thumb.jpg", "image/jpeg"))
        assertNull(MediaSniffer.kindOf("https://a.test/app.js", null))
    }

    @Test
    fun listIsPerTabAndResetsOnNewPage() {
        MediaSniffer.pageStarted("t1", "https://a.test/one")
        MediaSniffer.record("t1", "https://cdn.test/v.m3u8", null)
        MediaSniffer.record("t1", "https://cdn.test/v.m3u8", null)
        MediaSniffer.record("t2", "https://cdn.test/other.mp4", null)
        assertEquals(1, MediaSniffer.listFor("t1").size)
        assertEquals("https://a.test/one", MediaSniffer.listFor("t1")[0].pageUrl)
        assertEquals(0, MediaSniffer.listFor("t2").size)
        MediaSniffer.pageStarted("t1", "https://a.test/two")
        assertEquals(0, MediaSniffer.listFor("t1").size)
        MediaSniffer.record("t1", "ftp://x/y.mp4", null)
        assertEquals(0, MediaSniffer.listFor("t1").size)
    }
}
