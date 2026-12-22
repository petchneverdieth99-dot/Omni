package com.omni.browser

import com.omni.browser.browser.Blocker
import com.omni.browser.browser.RuleScript
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SiteRule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the parts of the app that decide *what* a rule does.
 * They run on every CI build (gradle :app:testDebugUnitTest).
 */
class RuleLogicTest {

    @Test
    fun siteRulesApplyToSubdomains() {
        assertTrue(RulesRepository.siteMatches("youtube.com", "www.youtube.com"))
        assertTrue(RulesRepository.siteMatches("youtube.com", "m.youtube.com"))
        assertTrue(RulesRepository.siteMatches("www.youtube.com", "www.youtube.com"))
        assertTrue(RulesRepository.siteMatches("www.youtube.com", "youtube.com"))
        assertFalse(RulesRepository.siteMatches("youtube.com", "notyoutube.com"))
        assertFalse(RulesRepository.siteMatches("youtube.com", "youtube.com.evil.example"))
        assertFalse(RulesRepository.siteMatches("", "youtube.com"))
    }

    @Test
    fun ruleSurvivesJsonRoundTrip() {
        val rule = SiteRule(
            id = "abc",
            site = "danbooru.donmai.us",
            label = "Hide post 123",
            matchType = SiteRule.MATCH_DANBOORU_POST,
            targetId = "123",
            sourceUrl = "https://danbooru.donmai.us/posts/123",
            hide = true,
            cssText = "opacity:0.4;color:#ff0000",
            dx = 12,
            dy = -8,
            width = 640,
            height = 480,
            createdAt = 1700000000000L
        )
        val restored = SiteRule.fromJson(JSONObject(rule.toJson().toString()))
        assertEquals(rule.id, restored.id)
        assertEquals(rule.site, restored.site)
        assertEquals(rule.matchType, restored.matchType)
        assertEquals(rule.targetId, restored.targetId)
        assertTrue(restored.hide)
        assertEquals(12, restored.dx)
        assertEquals(-8, restored.dy)
        assertEquals(640, restored.width)
        assertTrue(restored.hasAppearance())
        assertTrue(restored.actionSummary().contains("hide"))
        assertEquals(rule.createdAt, restored.createdAt)
    }

    @Test
    fun declarationsAreParsedIntoPropertyValuePairs() {
        val decls = RuleScript.parseDeclarations(" color: #ffd400 ; background:#111;font-size: 18px; bad; :nope; ")
        assertEquals(3, decls.size)
        assertEquals("color" to "#ffd400", decls[0])
        assertEquals("background" to "#111", decls[1])
        assertEquals("font-size", decls[2].first)
    }

    @Test
    fun declarationsCannotLoadRemoteResourcesOrScript() {
        val decls = RuleScript.parseDeclarations(
            "background:url(https://evil.example/x.png); width:expression(alert(1)); " +
                "background:javascript:alert(1); color:red"
        )
        assertEquals(1, decls.size)
        assertEquals("color", decls[0].first)
    }

    @Test
    fun selectorsThatCouldInjectCssAreRejected() {
        assertTrue(Blocker.isSafeSelector("#video-title"))
        assertTrue(Blocker.isSafeSelector("article[data-id=\"123\"] > a"))
        assertFalse(Blocker.isSafeSelector("body{}"))
        assertFalse(Blocker.isSafeSelector("@import url(x)"))
        assertFalse(Blocker.isSafeSelector("a\\b"))
        assertFalse(Blocker.isSafeSelector(""))
    }

    @Test
    fun pickerLikeRuleBecomesUsableScript() {
        val rule = SiteRule(
            site = "www.youtube.com",
            label = "Hide video",
            matchType = SiteRule.MATCH_YOUTUBE_VIDEO,
            targetId = "dQw4w9WgXcQ",
            hide = true
        )
        val script = RuleScript.build(listOf(rule))
        assertTrue(script.contains("youtubeVideo"))
        assertTrue(script.contains("dQw4w9WgXcQ"))
        assertTrue(script.contains("MutationObserver"))
        // The script must not contain the app's storage file names.
        assertFalse(script.contains("rules.json"))
        assertFalse(script.contains("bookmarks.json"))
        assertNotNull(script)
    }

    @Test
    fun emptyRuleSetProducesNoScript() {
        assertEquals("", RuleScript.build(emptyList()))
    }
}
