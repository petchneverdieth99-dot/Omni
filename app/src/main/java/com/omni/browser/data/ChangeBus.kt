package com.omni.browser.data

/**
 * Tiny in-process signal so the browser knows it should reload the current page
 * after rules, filters or extensions changed in another screen.
 */
object ChangeBus {
    var rulesVersion: Int = 0
    var filtersVersion: Int = 0
    var extensionsVersion: Int = 0
    var bookmarksVersion: Int = 0
    var tabsVersion: Int = 0

    /** 7.4: the YouTube blocklist changed (a block or an undo). */
    var youtubeVersion: Int = 0

    fun rulesChanged() { rulesVersion++ }
    fun filtersChanged() { filtersVersion++ }
    fun extensionsChanged() { extensionsVersion++ }
    fun bookmarksChanged() { bookmarksVersion++ }
    fun tabsChanged() { tabsVersion++ }
    fun youtubeBlocksChanged() { youtubeVersion++ }
}
