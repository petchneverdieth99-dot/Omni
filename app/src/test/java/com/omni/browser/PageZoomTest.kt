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
    fun scriptCarriesTheFactorAsANumber() {
        assertTrue(PageZoom.script(150).contains("var z = 1.5;"))
        assertTrue(PageZoom.script(25).contains("var z = 0.25;"))
        assertTrue(PageZoom.script(100).contains("var z = 1.0;"))
    }

    @Test
    fun scriptClampsItselfToo() {
        // a stale zoom.json entry must not be able to print "50.0" or a negative
        assertTrue(PageZoom.script(9000).contains("var z = 5.0;"))
        assertTrue(PageZoom.script(0).contains("var z = 0.25;"))
    }

    @Test
    fun scriptZoomsTheBodyAndKeepsTheScroll() {
        val script = PageZoom.script(125)
        // the body is scaled, not <html>: the root stays the scroll container
        assertTrue(script.contains("document.body || document.documentElement"))
        assertTrue(script.contains("root.style.zoom"))
        assertTrue(script.contains("window.scrollTo"))
        // no Kotlin interpolation survived and no template literal needs a `$`
        assertFalse(script.contains("\$factor"))
        assertFalse(script.contains("\${"))
    }

    @Test
    fun scriptRemovesTheZoomAtOneHundredPercent() {
        assertTrue(PageZoom.script(100).contains("removeProperty('zoom')"))
    }

    @Test
    fun retryVariantReassertsTheZoomOnce() {
        val script = PageZoom.scriptWithRetry(150)
        assertTrue(script.contains("setTimeout"))
        assertTrue(script.contains("var z = 1.5;"))
        assertEquals(1, Regex("setTimeout").findAll(script).count())
    }
}
