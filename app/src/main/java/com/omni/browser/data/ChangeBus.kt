package com.omni.browser.data

/**
 * Tiny in-process signal so the browser knows it should reload the current page
 * after rules or filters changed in another screen.
 */
object ChangeBus {
    var rulesVersion: Int = 0
    var filtersVersion: Int = 0
    var bookmarksVersion: Int = 0
    var tabsVersion: Int = 0

    /** 7.4: the YouTube blocklist changed (a block or an undo). */
    fun rulesChanged() { rulesVersion++ }
    fun filtersChanged() { filtersVersion++ }
    fun bookmarksChanged() { bookmarksVersion++ }
    fun tabsChanged() { tabsVersion++ }
}
