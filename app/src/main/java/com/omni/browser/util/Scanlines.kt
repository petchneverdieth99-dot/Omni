package com.omni.browser.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * 25.0: the faint scanlines of the Cyberpunk 2077 interface, laid over a whole screen while the
 * cyberpunk theme is on. It takes no touches and reads no input, so the screen under it works as
 * before; it is drawn once and redrawn only when its size changes.
 */
class Scanlines(context: Context) : View(context) {

    private val paint = Paint().apply {
        color = Color.argb(30, 0, 0, 0)
        isAntiAlias = false
    }
    private val step = Ui.dp(context, 3f).coerceAtLeast(2)

    init {
        isClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        var y = 0f
        while (y < h) {
            canvas.drawRect(0f, y, w, y + 1f, paint)
            y += step
        }
    }
}
