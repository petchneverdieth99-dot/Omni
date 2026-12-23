package com.omni.browser

import com.omni.browser.browser.AdRules as Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 7.0 ad-destination rules, tested on the exact URLs that were opening tabs
 * and on the pages that must still load.
 */
class BlockerRulesTest {

    private val tsyndicate =
        "https://tsyndicate.com/api/v1/direct/0bc055bb36574d61af44e899991ea12c"

    private val routhskabaka =
        "https://routhskabaka.cyou/f/ttSoUlUL2SXcl3bTACEXdrFrwhwWY74NlED8xhw5Nc_xoasg7XwMi7*" +
            "prDQ_YxkwFAm9jvSNq1B15*MEIkJkFqeQS_wJrc5I0O0nXGzM*1CHTzFo_bwEjRHZOAswMXh_Dkxa3CE" +
            "cMQQdHuXpPFvJL9rho*pIzP3YYGcenCTA7EHArHg4TuNvIBvTFXUk2cRK"

    private val pm8club = "https://pm8club.com/register?inviteCode=ADNReachef"

    private val clickadu =
        "https://adv.clickadu.net/sklnk/2126121?var=2126121&rv=1&bavar=0&pt=7722543196180871372"

    @Test
    fun theReportedAdTabsAreRefused() {
        assertTrue(Rules.isAdDestination(tsyndicate))
        assertTrue(Rules.isAdDestination(routhskabaka))
        assertTrue(Rules.isAdDestination(pm8club))
        assertTrue(Rules.isAdDestination(clickadu))
    }

    @Test
    fun adServersAreRecognisedByTheirSubdomainToo() {
        assertTrue(Rules.isAdSubdomain("https://adv.clickadu.net/x"))
        assertTrue(Rules.isAdSubdomain("https://ads.example.com/x"))
        assertTrue(Rules.isAdSubdomain("https://adserver.example.com/x"))
        assertFalse(Rules.isAdSubdomain("https://advocate.com/x"))
        assertFalse(Rules.isAdSubdomain("https://adidas.com/shoes"))
        assertFalse(Rules.isAdSubdomain("https://example.com/ads/"))
    }

    @Test
    fun theReportedAdTabsAreAlsoJunkOrTrackerUrls() {
        assertTrue(Rules.isJunkHost(routhskabaka))
        assertTrue(Rules.isTrackerUrl(tsyndicate))
        assertTrue(Rules.isTrackerUrl(pm8club))
    }

    @Test
    fun normalPagesStillLoad() {
        assertFalse(Rules.isAdDestination("https://nhentai.net/g/123456/"))
        assertFalse(
            Rules.isAdDestination(
                "https://wtr-lab.com/en/novel/128223/star-lord-my-summoning-pool-is-a-rice-pool/chapter-1"
            )
        )
        assertFalse(Rules.isAdDestination("https://www.google.com/search?q=omni+browser"))
        assertFalse(Rules.isAdDestination("https://github.com/petchneverdieth99-dot/Omni"))
        assertFalse(Rules.isAdDestination("https://forum.example.com/register?inviteCode=abc"))
        assertFalse(Rules.isAdDestination("about:blank"))
        assertFalse(Rules.isAdDestination("https://advocate.com/article/1"))
        assertFalse(Rules.isAdDestination("https://adidas.com/shoes"))
    }

    @Test
    fun aTappedShortenerIsStillTheirChoice() {
        assertTrue(Rules.allowsTap("https://adf.ly/1234567/some-file"))
        assertTrue(Rules.allowsTap("https://ouo.io/abc"))
        assertFalse(Rules.allowsTap(tsyndicate))
        assertFalse(Rules.allowsTap(pm8club))
    }

    @Test
    fun hostOfHandlesTheOrdinaryShapes() {
        assertEquals("example.com", Rules.hostOf("https://example.com/a?b=1#c"))
        assertEquals("example.com", Rules.hostOf("https://EXAMPLE.com:8443/a"))
        assertEquals("example.com", Rules.hostOf("https://user:pw@example.com/a"))
        assertEquals("example.com", Rules.hostOf("//example.com/a"))
        assertEquals("example.com", Rules.hostOf("example.com"))
        assertEquals("example.com", Rules.hostOf("https://example.com./a"))
        assertNull(Rules.hostOf(""))
        assertNull(Rules.hostOf("about:blank"))
    }

    @Test
    fun abareIpHostCountsAsJunkOnlyWhenLong() {
        assertTrue(Rules.isJunkHost("http://185.234.219.17/x"))
        assertFalse(Rules.isJunkHost("http://10.0.0.1:8080/"))
    }

    @Test
    fun theReportedPopUnderTabIsRefused() {
        // the page a pop-under opened, and the landing site it redirects to
        assertTrue(Rules.isAdDestination("https://www.wantboobs.com/sexpops.html"))
        assertTrue(Rules.isAdDestination(
            "https://www.hornystudents.com/?track=309513&click_id=pop20261223.6b2c3daf97cf33.27052708"
        ))
        assertTrue(Rules.isPopClick("https://example.com/?x=1&click_id=pop123"))
        // an ordinary page is still allowed
        assertFalse(Rules.isAdDestination("https://www.reddit.com/r/all/"))
        assertFalse(Rules.isPopClick("https://example.com/?click_id=abc"))
        assertFalse(Rules.isPopClick("https://example.com/?click_id=popular"))
    }
}
