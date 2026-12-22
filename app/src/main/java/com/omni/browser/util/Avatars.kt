package com.omni.browser.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri

/** Locally generated letter avatars - no tracking pixels, no favicon requests. */
object Avatars {

    fun of(context: Context, label: String, sizeDp: Int = 48): BitmapDrawable {
        val size = Ui.dp(context, sizeDp.toFloat()).coerceAtLeast(24)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val source = label.ifBlank { "?" }
        val hash = source.hashCode()
        val hue = ((hash % 360) + 360) % 360
        val startColor = Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.52f, 0.82f))
        val endColor = Color.HSVToColor(floatArrayOf(((hue + 34) % 360).toFloat(), 0.68f, 0.62f))

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            startColor, endColor, Shader.TileMode.CLAMP
        )
        val radius = size * 0.3f
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, paint)

        paint.shader = null
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = size * 0.46f
        paint.textAlign = Paint.Align.CENTER
        val letter = source.trim().take(1).uppercase().ifBlank { "?" }
        val metrics = paint.fontMetrics
        val baseline = size / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(letter, size / 2f, baseline, paint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun hostLabel(url: String): String {
        val host = try {
            Uri.parse(url).host ?: url
        } catch (t: Throwable) {
            url
        }
        return host.removePrefix("www.")
    }

    fun titleFor(url: String, fallback: String = ""): String {
        if (fallback.isNotBlank()) return fallback
        val host = hostLabel(url)
        if (host.isBlank()) return url
        val name = host.substringBefore('.')
        return name.replaceFirstChar { it.uppercase() }
    }
}
