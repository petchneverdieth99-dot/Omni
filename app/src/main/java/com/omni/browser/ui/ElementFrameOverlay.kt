package com.omni.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui
import kotlin.math.max

/**
 * The **native** half of the element editor (6.0).
 *
 * It is a transparent overlay that sits directly on top of the WebView and draws
 * the selection frame, the eight resize handles and a size badge. Because these
 * are real Android views, a finger on a handle always lands on the handle — that
 * was the whole problem with the in-page version, where the handles lived in a
 * zero-sized fixed box and Chromium decided whether the touch reached them.
 *
 * Only the handles and the frame interior consume touches; every other pixel of
 * the overlay lets the tap fall through to the page, so links keep working while
 * the editor is open.
 */
class ElementFrameOverlay(context: Context) : FrameLayout(context) {

    /** Live geometry in CSS pixels: `w`/`h` are 0 when the drag did not resize. */
    var onApply: ((dx: Int, ty: Int, w: Int, h: Int) -> Unit)? = null
    var onFinished: ((dx: Int, ty: Int, w: Int, h: Int) -> Unit)? = null

    private val accent = ThemeManager.accentColor()
    private val frame = Frame(context)
    private val badge = TextView(context)
    private val handles = ArrayList<Handle>(8)

    private var ratio = 1f                     // native px per CSS px
    private val liveRect = RectF()             // CSS px inside the visual viewport
    private var tx = 0
    private var ty = 0
    private var dragging = false

    private var dragDir = ""
    private var dragStartX = 0f
    private var dragStartY = 0f
    private val dragStartRect = RectF()
    private var dragStartTx = 0
    private var dragStartTy = 0

    private val directions = arrayOf("nw", "n", "ne", "e", "se", "s", "sw", "w")

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        isClickable = false
        isFocusable = false
        setBackgroundColor(0x00000000)

        frame.visibility = GONE
        addView(frame, LayoutParams(0, 0))

        badge.textSize = 11f
        badge.setTextColor(ThemeManager.INK)
        badge.setPadding(dp(7), dp(3), dp(7), dp(3))
        badge.background = Ui.rounded(accent, dp(6).toFloat())
        badge.visibility = GONE
        addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        directions.forEach { dir ->
            val handle = Handle(context, dir)
            handle.visibility = GONE
            addView(handle, LayoutParams(dp(34), dp(34)))
            handles.add(handle)
        }
        visibility = GONE
    }

    private fun dp(value: Int): Int = Ui.dp(context, value.toFloat())

    /**
     * @param rect the element rectangle in CSS pixels, relative to the visual viewport
     * @param viewportWidth the visual viewport width in CSS pixels (for pinch zoom)
     */
    fun show(rect: RectF, viewportWidth: Float, currentTx: Int, currentTy: Int) {
        if (dragging) return
        liveRect.set(rect)
        tx = currentTx
        ty = currentTy
        ratio = if (viewportWidth > 1f && width > 0) {
            width / viewportWidth
        } else {
            resources.displayMetrics.density
        }
        if (visibility != VISIBLE) {
            visibility = VISIBLE
            frame.visibility = VISIBLE
            badge.visibility = VISIBLE
            handles.forEach { it.visibility = VISIBLE }
        }
        requestLayout()
        invalidate()
    }

    fun clear() {
        dragging = false
        visibility = GONE
        frame.visibility = GONE
        badge.visibility = GONE
        handles.forEach { it.visibility = GONE }
    }

    private fun frameLeft(): Float = liveRect.left * ratio
    private fun frameTop(): Float = liveRect.top * ratio
    private fun frameWidth(): Float = max(2f, liveRect.width() * ratio)
    private fun frameHeight(): Float = max(2f, liveRect.height() * ratio)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (visibility != VISIBLE) return
        val left = frameLeft()
        val top = frameTop()
        val w = frameWidth()
        val h = frameHeight()
        frame.layoutParams = LayoutParams(w.toInt(), h.toInt()).apply {
            leftMargin = left.toInt()
            topMargin = top.toInt()
        }
        badge.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = left.toInt()
            topMargin = (top - dp(28)).toInt().coerceAtLeast(0)
        }
        badge.text = "${liveRect.width().toInt()} × ${liveRect.height().toInt()}  ·  $tx,$ty"
        val half = dp(17)
        handles.forEach { handle ->
            val x = when {
                handle.direction.contains('w') -> left
                handle.direction.contains('e') -> left + w
                else -> left + w / 2f
            }
            val y = when {
                handle.direction.contains('n') -> top
                handle.direction.contains('s') -> top + h
                else -> top + h / 2f
            }
            handle.layoutParams = LayoutParams(dp(34), dp(34)).apply {
                leftMargin = (x - half).toInt()
                topMargin = (y - half).toInt()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (visibility != VISIBLE || frame.visibility != VISIBLE) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            color = accent
        }
        canvas.drawRoundRect(
            frameLeft(),
            frameTop(),
            frameLeft() + frameWidth(),
            frameTop() + frameHeight(),
            dp(4).toFloat(),
            dp(4).toFloat(),
            paint
        )
    }

    // ------------------------------------------------------------------ drag

    private fun startDrag(dir: String, rawX: Float, rawY: Float) {
        dragging = true
        dragDir = dir
        dragStartX = rawX
        dragStartY = rawY
        dragStartRect.set(liveRect)
        dragStartTx = tx
        dragStartTy = ty
    }

    private fun moveDrag(rawX: Float, rawY: Float) {
        if (!dragging) return
        val dxCss = (rawX - dragStartX) / ratio
        val dyCss = (rawY - dragStartY) / ratio
        liveRect.set(dragStartRect)
        tx = dragStartTx
        ty = dragStartTy
        var explicitW = 0
        var explicitH = 0
        if (dragDir == "move") {
            liveRect.offset(dxCss, dyCss)
            tx = dragStartTx + dxCss.toInt()
            ty = dragStartTy + dyCss.toInt()
        } else {
            if (dragDir.contains('e')) {
                liveRect.right = max(liveRect.left + 24f, dragStartRect.right + dxCss)
            }
            if (dragDir.contains('w')) {
                val newLeft = minOf(dragStartRect.right - 24f, dragStartRect.left + dxCss)
                liveRect.left = newLeft
                tx = dragStartTx + (newLeft - dragStartRect.left).toInt()
            }
            if (dragDir.contains('s')) {
                liveRect.bottom = max(liveRect.top + 16f, dragStartRect.bottom + dyCss)
            }
            if (dragDir.contains('n')) {
                val newTop = minOf(dragStartRect.bottom - 16f, dragStartRect.top + dyCss)
                liveRect.top = newTop
                ty = dragStartTy + (newTop - dragStartRect.top).toInt()
            }
            explicitW = liveRect.width().toInt()
            explicitH = liveRect.height().toInt()
        }
        requestLayout()
        invalidate()
        onApply?.invoke(tx, ty, explicitW, explicitH)
    }

    private fun finishDrag() {
        if (!dragging) return
        dragging = false
        val w = if (dragDir == "move") 0 else liveRect.width().toInt()
        val h = if (dragDir == "move") 0 else liveRect.height().toInt()
        onFinished?.invoke(tx, ty, w, h)
    }

    @SuppressLint("ClickableViewAccessibility")
    private inner class Handle(context: Context, val direction: String) : View(context) {
        init {
            isClickable = true
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            val dot = dp(18).toFloat()
            val left = (width - dot) / 2f
            val top = (height - dot) / 2f
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
                color = accent
            }
            canvas.drawRoundRect(left, top, left + dot, top + dot, dp(4).toFloat(), dp(4).toFloat(), fill)
            canvas.drawRoundRect(left, top, left + dot, top + dot, dp(4).toFloat(), dp(4).toFloat(), stroke)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startDrag(direction, event.rawX, event.rawY)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    moveDrag(event.rawX, event.rawY)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    finishDrag()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    /** The inside of the selection: dragging it moves the element. */
    private inner class Frame(context: Context) : View(context) {
        init {
            isClickable = true
            isFocusable = false
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startDrag("move", event.rawX, event.rawY)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    moveDrag(event.rawX, event.rawY)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    finishDrag()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
