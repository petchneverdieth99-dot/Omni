package com.omni.browser

import com.omni.browser.browser.CrxInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The Chrome Web Store link parser.
 *
 * "Install from the store" lives or dies by turning whatever the reader pastes
 * into the 32-letter extension id the CRX endpoint needs — a store page URL, a
 * `chrome.google.com/webstore/detail/...` URL, a `.crx` link or the bare id.
 */
class ExtensionInstallTest {

    private val id = "cjpalhdlnbpafiamejdnhcphjbkeiagm" // uBlock Origin

    @Test
    fun bareIdIsAccepted() {
        assertEquals(id, CrxInstaller.extensionId(id))
    }

    @Test
    fun modernStoreUrlIsAccepted() {
        val url = "https://chromewebstore.google.com/detail/ublock-origin/$id?hl=en"
        assertEquals(id, CrxInstaller.extensionId(url))
    }

    @Test
    fun legacyStoreUrlIsAccepted() {
        val url = "https://chrome.google.com/webstore/detail/ublock-origin/$id"
        assertEquals(id, CrxInstaller.extensionId(url))
    }

    @Test
    fun crxLinkIsAccepted() {
        val url = "https://clients2.google.com/service/update2/crx?x=id%3D$id%26uc"
        assertEquals(id, CrxInstaller.extensionId(url))
    }

    @Test
    fun junkIsRejected() {
        assertNull(CrxInstaller.extensionId(""))
        assertNull(CrxInstaller.extensionId("hello"))
        assertNull(CrxInstaller.extensionId("https://example.com/"))
        // too short / contains characters outside a-p
        assertNull(CrxInstaller.extensionId("abcdefghijklmnop"))
        assertNull(CrxInstaller.extensionId("zjpalhdlnbpafiamejdnhcphjbkeiagm"))
    }

    @Test
    fun crxEndpointUsesTheOfficialHost() {
        val url = CrxInstaller.crxUrl(id)
        assertNotNull(url)
        assertEquals(true, url.startsWith("https://clients2.google.com/service/update2/crx"))
        assertEquals(true, url.contains(id))
    }
}
