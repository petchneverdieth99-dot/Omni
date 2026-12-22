package com.omni.browser.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.omni.browser.data.Store
import java.io.File
import java.io.FileOutputStream

/**
 * Real site favicons, captured from the WebView itself.
 *
 * [com.omni.browser.MainActivity] hands every icon the page reports to [put],
 * which keeps it in memory for the tab strip and on disk so the bookmark
 * manager, the tab switcher and the speed dial still have an icon after a
 * restart. Sites without an icon fall back to the generated letter avatar, so
 * there is no network request and nothing leaks.
 */
object Favicons {

    private const val DIR = "favicons"

    private val memory = HashMap<String, Bitmap>()
    private val missing = HashSet<String>()

    fun keyFor(url: String): String = Avatars.hostLabel(url).lowercase()

    private fun fileName(key: String): String =
        key.replace(Regex("[^a-z0-9._-]"), "_") + ".png"

    fun put(context: Context, url: String, bitmap: Bitmap?) {
        if (bitmap == null) return
        val key = keyFor(url)
        if (key.isBlank()) return
        try {
            val size = Ui.dp(context, 32f).coerceAtLeast(16)
            val scaled = Bitmap.createScaledBitmap(bitmap, size, size, true)
            memory[key] = scaled
            missing.remove(key)
            val file = File(Store.dir(DIR), fileName(key))
            val out = FileOutputStream(file)
            scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
            out.flush()
            out.close()
        } catch (t: Throwable) {
            // A favicon is decoration: never let it break a page load.
        }
    }

    fun bitmap(context: Context, url: String): Bitmap? {
        val key = keyFor(url)
        if (key.isBlank()) return null
        memory[key]?.let { return it }
        if (missing.contains(key)) return null
        return try {
            val file = File(Store.dir(DIR), fileName(key))
            if (!file.exists()) {
                missing.add(key)
                return null
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath)
            if (decoded == null) {
                missing.add(key)
                return null
            }
            memory[key] = decoded
            decoded
        } catch (t: Throwable) {
            missing.add(key)
            null
        }
    }

    fun drawable(context: Context, url: String, sizeDp: Int = 16): Drawable {
        val icon = bitmap(context, url)
        if (icon != null) return BitmapDrawable(context.resources, icon)
        return Avatars.of(context, Avatars.hostLabel(url), sizeDp)
    }
}
