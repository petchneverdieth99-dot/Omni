package com.omni.browser.util

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/**
 * 14.0: a tab group drawn as a folder of a file explorer: a small tab on the top-left,
 * and a body under it. [tabWidth] is the fraction of the width the tab takes, [tabHeight]
 * the fraction of the height. The tab keeps its own fill so the name sits on the body.
 */
class FolderDrawable(
    private val fill: Int,
    private val stroke: Int,
    private val strokePx: Float,
    private val density: Float,
    private val tabWidth: Float = 0.42f,
    private val tabHeight: Float = 0.26f
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fill
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = stroke
    }
    private val path = Path()
    private val slant = 4f * density

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val left = b.left + strokePx / 2
        val top = b.top + strokePx / 2
        val right = b.right - strokePx / 2
        val bottom = b.bottom - strokePx / 2
        val tabTop = top
        val bodyTop = top + (bottom - top) * tabHeight
        val tabRight = left + (right - left) * tabWidth
        path.reset()
        path.moveTo(left, bottom)
        path.lineTo(left, tabTop + slant)
        path.lineTo(left + slant, tabTop)
        path.lineTo(tabRight - slant, tabTop)
        path.lineTo(tabRight, bodyTop)
        path.lineTo(right, bodyTop)
        path.lineTo(right, bottom)
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
