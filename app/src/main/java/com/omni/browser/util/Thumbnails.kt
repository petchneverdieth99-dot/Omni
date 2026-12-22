package com.omni.browser.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.webkit.WebView

/**
 * Page previews for the tab switcher.
 *
 * A tab is snapshotted while it is still visible (always on the UI thread) and
 * the scaled copy is kept in memory only: previews are a session hint, so they
 * cost nothing on disk and never leak a page the user closed.
 */
object Thumbnails {

    private val memory = HashMap<String, Bitmap>()

    fun capture(tabId: String, view: WebView?): Bitmap? {
        if (tabId.isBlank() || view == null) return null
        return try {
            if (view.visibility != View.VISIBLE) return memory[tabId]
            val width = view.width
            val height = view.height
            if (width <= 0 || height <= 0) return memory[tabId]
            val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(full))
            val targetWidth = 240
            val targetHeight = (targetWidth * height / width).coerceIn(120, 520)
            val scaled = Bitmap.createScaledBitmap(full, targetWidth, targetHeight, true)
            if (scaled !== full) full.recycle()
            memory[tabId] = scaled
            scaled
        } catch (t: Throwable) {
            null
        }
    }

    fun get(tabId: String): Bitmap? = memory[tabId]

    fun drop(tabId: String) {
        memory.remove(tabId)
    }

    fun dropAll() {
        memory.clear()
    }
}
