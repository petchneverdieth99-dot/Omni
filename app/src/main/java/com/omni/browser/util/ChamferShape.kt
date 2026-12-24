package com.omni.browser.util

import android.graphics.Canvas
import android.graphics.Outline
import android.os.Build
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import kotlin.math.max
import kotlin.math.min

/**
 * 12.0: a panel shape with its corners cut at 45 degrees, the way the interface of
 * Cyberpunk 2077 frames its windows, instead of rounded corners.
 *
 * It is a [GradientDrawable], so it can be used anywhere a rounded shape is used: the colour
 * and the border are set through the same calls. [radius] (in pixels) sets how far each corner
 * is cut; the cut never takes more than a third of the shorter side, so small chips stay whole.
 */
class ChamferShape(initialRadius: Float) : GradientDrawable() {

    /** The radius the caller set last; callers often set it after construction, so it follows [setCornerRadius]. */
    private var radius = initialRadius

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private var fillColor = Color.TRANSPARENT
    private var hasFill = false
    private var strokeWidth = 0f
    private var hasStroke = false
    private var alphaValue = 255

    init {
        cornerRadius = radius
    }

    override fun setCornerRadius(value: Float) {
        super.setCornerRadius(value)
        radius = value
        invalidateSelf()
    }

    override fun setColor(argb: Int) {
        super.setColor(argb)
        fillColor = argb
        hasFill = true
        invalidateSelf()
    }

    override fun setStroke(width: Int, color: Int) {
        super.setStroke(width, color)
        strokeWidth = max(width, 0).toFloat()
        hasStroke = width > 0
        strokePaint.color = color
        strokePaint.strokeWidth = strokeWidth
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        super.setAlpha(alpha)
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    /** The cut-corner outline of [left]..[right] x [top]..[bottom], with corners of size [c]. */
    private fun outlineInto(target: Path, left: Float, top: Float, right: Float, bottom: Float, c: Float) {
        target.reset()
        target.moveTo(left + c, top)
        target.lineTo(right - c, top)
        target.lineTo(right, top + c)
        target.lineTo(right, bottom - c)
        target.lineTo(right - c, bottom)
        target.lineTo(left + c, bottom)
        target.lineTo(left, bottom - c)
        target.lineTo(left, top + c)
        target.close()
    }

    /** The size of a cut for the current bounds: a share of the radius, never more than a third of the shorter side. */
    private fun cutFor(width: Float, height: Float): Float =
        min(radius * CUT_RATIO, min(width, height) / 3f).coerceAtLeast(0f)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val inset = strokeWidth / 2f
        val cut = cutFor(b.width().toFloat(), b.height().toFloat())
        outlineInto(
            path,
            b.left + inset,
            b.top + inset,
            b.right - inset,
            b.bottom - inset,
            max(0f, cut - inset)
        )
        if (hasFill) {
            val alpha = Color.alpha(fillColor) * alphaValue / 255
            fillPaint.color = Color.argb(alpha, Color.red(fillColor), Color.green(fillColor), Color.blue(fillColor))
            canvas.drawPath(path, fillPaint)
        }
        if (hasStroke) {
            val alpha = Color.alpha(strokePaint.color) * alphaValue / 255
            strokePaint.alpha = alpha
            canvas.drawPath(path, strokePaint)
        }
    }

    /** Clipping (a panel's content) follows the cut corners, not a rounded rectangle. */
    override fun getOutline(outline: Outline) {
        val b = bounds
        if (b.isEmpty) return
        if (Build.VERSION.SDK_INT >= 30) {
            val shape = Path()
            outlineInto(shape, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
                cutFor(b.width().toFloat(), b.height().toFloat()))
            outline.setConvexPath(shape)
        } else {
            outline.setRect(b)
        }
    }

    private companion object {
        /** A corner is cut to this share of the radius the caller asked for. */
        const val CUT_RATIO = 0.6f
    }
}
