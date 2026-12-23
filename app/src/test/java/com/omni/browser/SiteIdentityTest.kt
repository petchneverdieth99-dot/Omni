package com.omni.browser

import com.omni.browser.browser.SiteIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9.0: the long-press header shows the element's own address, and "same site" is decided by name. */
class SiteIdentityTest {

    @Test
    fun theHeaderShowsThePathNotOnlyTheHost() {
        assertEquals(
            "youtube.com/watch?v=abc123",
            SiteIdentity.headerUrl("https://www.youtube.com/watch?v=abc123")
        )
        assertEquals("i.redd.it/x9.jpg", SiteIdentity.headerUrl("https://i.redd.it/x9.jpg"))
    }

    @Test
    fun aLongAddressIsCut() {
        val long = "https://example.com/" + "a".repeat(200)
        val shown = SiteIdentity.headerUrl(long)
        assertTrue(shown.length <= SiteIdentity.HEADER_MAX)
        assertTrue(shown.startsWith("example.com/aaa"))
    }

    @Test
    fun aBlankOrOddAddressIsShownAsItIs() {
        assertEquals("", SiteIdentity.headerUrl(""))
        assertEquals("blob:whatever", SiteIdentity.headerUrl("blob:whatever"))
    }

    @Test
    fun subdomainsOfOneSiteAreTheSameSite() {
        assertTrue(SiteIdentity.sameSite("https://wtr-lab.com/en/series", "https://www.wtr-lab.com/library"))
        assertTrue(SiteIdentity.sameSite("https://a.bbc.co.uk/x", "https://b.bbc.co.uk/y"))
    }

    @Test
    fun otherSitesAreNotTheSameSite() {
        assertFalse(SiteIdentity.sameSite("https://wtr-lab.com/", "https://evil-wtr-lab.net/"))
        assertFalse(SiteIdentity.sameSite("https://a.bbc.co.uk/", "https://a.example.co.uk/"))
        assertFalse(SiteIdentity.sameSite("https://1.1.1.1/", "https://2.2.1.1/"))
        assertFalse(SiteIdentity.sameSite("about:blank", "https://example.com/"))
    }
}
