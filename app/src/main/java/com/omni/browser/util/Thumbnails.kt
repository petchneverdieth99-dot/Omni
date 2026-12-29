package com.omni.browser.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.LruCache
import android.view.View
import android.webkit.WebView
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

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

    // 30.3: bookmark previews are kept on disk, one small JPEG per page URL, so the bookmark
    // manager can show them after a restart.

    private val pageCache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val diskWriter = Executors.newSingleThreadExecutor { r ->
        Thread(r, "omni-previews").apply { isDaemon = true }
    }

    private fun previewFile(context: Context, url: String): File {
        val dir = File(context.filesDir, "bookmark-previews").apply { mkdirs() }
        val key = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$key.jpg")
    }

    /** Captures the visible [view] for [url] (UI thread) and saves it in the background. */
    fun saveForUrl(context: Context, url: String, view: WebView?) {
        if (!url.startsWith("http") || view == null || view.visibility != View.VISIBLE) return
        try {
            val width = view.width
            val height = view.height
            if (width <= 0 || height <= 0) return
            val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(full))
            val targetWidth = 360
            val targetHeight = (targetWidth * height / width).coerceIn(160, 640)
            val scaled = Bitmap.createScaledBitmap(full, targetWidth, targetHeight, true)
            if (scaled !== full) full.recycle()
            pageCache.put(url, scaled)
            val file = previewFile(context.applicationContext, url)
            diskWriter.execute {
                try {
                    file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                } catch (t: Throwable) {
                    // a missing preview is only a missing picture
                }
            }
        } catch (t: Throwable) {
            // a preview is a help, never a reason for a page to fail
        }
    }

    /** The saved preview of [url], or null when it was never captured. */
    fun forUrl(context: Context, url: String): Bitmap? {
        pageCache.get(url)?.let { return it }
        return try {
            val file = previewFile(context.applicationContext, url)
            if (!file.exists()) return null
            BitmapFactory.decodeFile(file.path)?.also { pageCache.put(url, it) }
        } catch (t: Throwable) {
            null
        }
    }

    /** Removes the saved preview of [url] (after its bookmark is deleted). */
    fun dropForUrl(context: Context, url: String) {
        pageCache.remove(url)
        try {
            previewFile(context.applicationContext, url).delete()
        } catch (t: Throwable) {
            // nothing to remove
        }
    }
}
