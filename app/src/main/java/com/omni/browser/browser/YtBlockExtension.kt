package com.omni.browser.browser

import com.omni.browser.data.Store

/**
 * 8.0: YTBlock is the YouTube blocker now. It replaces the built-in YouTube
 * blocklist, and the app installs it from the Chrome Web Store once, on the first
 * launch of 8.0. The flag file keeps a finished install from running again; a
 * failed install leaves no flag, so the next launch tries again.
 */
object YtBlockExtension {
    /** The Chrome Web Store id of YTBlock (edoan). */
    const val STORE_ID = "nedcanggplmbbgmlpcjiafgjcpdimpea"

    private const val FLAG = "ytblock-extension-installed.flag"

    /** True once the one-time install has finished for this profile. */
    fun doneBefore(): Boolean = Store.exists(FLAG)

    fun markDone() {
        Store.write(FLAG, "1")
    }

    /** True when an extension whose name says YTBlock is already installed. */
    fun isInstalled(): Boolean =
        ExtensionsRepository.extensions.any { it.name.contains("ytblock", ignoreCase = true) }
}
