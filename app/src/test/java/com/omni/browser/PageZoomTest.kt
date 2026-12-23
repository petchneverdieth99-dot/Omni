package com.omni.browser

import com.omni.browser.browser.PageZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the whole-page zoom.
 *
 * The JavaScript itself is executed in jsdom by `tools/rules-test`; here we check
 * the parts Kotlin decides: the clamp, the literal that goes into the script, and
 * that the generated text is a complete, self-contained script.
 */
class PageZoomTest {

    @Test
    fun zoomIsClampedToTheSupportedRange() {
        assertEquals(25, PageZoom.clamp(1))
        assertEquals(25, PageZoom.clamp(-400))
        assertEquals(100, PageZoom.clamp(100))
        assertEquals(250, PageZoom.clamp(250))
        assertEquals(500, PageZoom.clamp(900))
    }

    @Test
    fun scriptCarriesTheLevelAndTheScreenWidth() {
        val script = PageZoom.script(150, 411.5f)
        assertTrue(script.contains("var percent = 150;"))
        assertTrue(script.contains("var screenDp = 411.5;"))
        assertTrue(PageZoom.script(25, 360f).contains("var percent = 25;"))
        assertTrue(PageZoom.script(100, 360f).contains("var percent = 100;"))
    }

    @Test
    fun scriptClampsItselfToo() {
        // a stale zoom.json entry must not be able to print a level out of range
        assertTrue(PageZoom.script(9000, 360f).contains("var percent = 500;"))
        assertTrue(PageZoom.script(0, 360f).contains("var percent = 25;"))
    }

    @Test
    fun zoomChangesTheLayoutWidthLikeChromeNotJustTheBox() {
        val script = PageZoom.script(125, 360f)
        // the page's viewport is what changes: its width (the layout) and its initial scale
        assertTrue(script.contains("meta[name=\"viewport\"]"))
        assertTrue(script.contains("'width=' + width"))
        assertTrue(script.contains("'initial-scale=' + scale.toFixed(4)"))
        // the body is no longer scaled: the root stays the scroll container
        assertFalse(script.contains("root.style.zoom"))
        assertTrue(script.contains("window.scrollTo"))
        // no Kotlin interpolation survived and no template literal needs a `$`
        assertFalse(script.contains("\$level"))
        assertFalse(script.contains("\$screen"))
        assertFalse(script.contains("\${"))
    }

    @Test
    fun hundredPercentGivesThePagesOwnViewportBack() {
        val script = PageZoom.script(100, 360f)
        assertTrue(script.contains("data-omni-orig"))
        assertTrue(script.contains("data-omni-added"))
    }

    @Test
    fun aPageThatRewritesItsViewportIsZoomedAgain() {
        val script = PageZoom.script(150, 360f)
        assertTrue(script.contains("MutationObserver"))
        assertTrue(script.contains("attributeFilter: ['content', 'name']"))
    }

    @Test
    fun retryVariantIsTheSameZoomWithAOneShotReassert() {
        val script = PageZoom.scriptWithRetry(150, 360f)
        assertTrue(script.contains("setTimeout"))
        assertTrue(script.contains("var percent = 150;"))
        assertEquals(1, Regex("setTimeout").findAll(script).count())
    }
}
