package com.omni.browser.browser

import android.content.Context
import android.util.AttributeSet
import android.view.ActionMode
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import kotlin.math.abs

/**
 * 14.0: a WebView that knows when the reader has pinch-zoomed in to inspect the page.
 *
 * The state is "zoomed in" when the page's own scale ends a pinch above the scale the page
 * opened at. Toolbar zoom and text size change the page through CSS and the text setting,
 * not this scale, so they never set it. [onZoomedInChanged] fires only when the state changes.
 *
 * 16.0: a one-finger drag locks to the direction it starts in (up and down, or left and right),
 * zoomed in too, so the page moves along one line. A word selection and a long press are not
 * locked, so the selection handles move freely. The page's floating text toolbar is kept hidden:
 * the blue selection and its handles stay, and the app's own small menu sits beside them.
 */
class PinchWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    /** Called with true when a pinch takes the page past its opening scale, false when it returns. */
    var onZoomedInChanged: ((Boolean) -> Unit)? = null

    /**
     * 31.0: a second finger has just gone down. The page is held still from this moment, so the
     * page does not move while the zoom is made (the zoom itself stays on the touched spot).
     */
    var onPinchStarted: (() -> Unit)? = null

    /**
     * 31.0: a pinch has ended (or the page is still being pinched). Called every time with
     * whether the page is zoomed in now, so the hold is released whenever the zoom is back at
     * its opening scale, not only when the state changes.
     */
    var onPinchEnded: ((Boolean) -> Unit)? = null

    /** 16.0: true while a word is selected and its menu is open; the drag is then the reader's. */
    var selectionActive = false

    /** The scale the page opened at. Zero until the page has finished loading. */
    private var baseScale = 0f
    private var zoomedIn = false

    /** A second finger has been down during the current touch. */
    private var multiTouch = false

    // 16.0: the axis the current one-finger drag is locked to
    private var axis = AXIS_UNDECIDED
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private val touchSlop by lazy { ViewConfiguration.get(getContext()).scaledTouchSlop }

    /** Records the opening scale once a page has finished loading. */
    fun markBaseScale() {
        baseScale = scale
        setZoomedIn(false)
    }

    /** A new page starts unfrozen; its document is new, so nothing from the last one applies. */
    fun resetForNewPage() {
        baseScale = 0f
        multiTouch = false
        axis = AXIS_UNDECIDED
        setZoomedIn(false)
    }

    /**
     * 16.0: the floating text toolbar over the words is hidden, not removed: hiding keeps the
     * selection and its handles. Text fields keep their own menu, so paste still works there.
     */
    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        hideSelectionToolbar(super.startActionMode(callback))

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        hideSelectionToolbar(super.startActionMode(callback, type))

    private fun hideSelectionToolbar(mode: ActionMode?): ActionMode? {
        if (mode != null && hitTestResult?.type != WebView.HitTestResult.EDIT_TEXT_TYPE) {
            try {
                mode.hide(HIDDEN_FOR_MS)
            } catch (t: Throwable) {
                // the toolbar stays; the selection still works
            }
        }
        return mode
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTime = event.eventTime
                axis = AXIS_UNDECIDED
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (!multiTouch) onPinchStarted?.invoke()
                multiTouch = true
                axis = AXIS_NONE
            }
            MotionEvent.ACTION_MOVE -> if (event.pointerCount >= 2) {
                multiTouch = true
                axis = AXIS_NONE
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // one finger is lifting; if two were down, a pinch has just ended
                if (event.pointerCount == 2) evaluate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (multiTouch) evaluate()
                multiTouch = false
                axis = AXIS_UNDECIDED
            }
        }
        val vertical = axisLockFor(event) ?: return super.dispatchTouchEvent(event)
        // a new event with no history: the page only ever sees the locked line
        val locked = MotionEvent.obtain(
            event.downTime,
            event.eventTime,
            event.action,
            if (vertical) downX else event.x,
            if (vertical) event.y else downY,
            event.metaState
        )
        try {
            return super.dispatchTouchEvent(locked)
        } finally {
            locked.recycle()
        }
    }

    /**
     * 16.0: null when this event is not locked; true for a vertical lock, false for a horizontal one.
     * The lock is decided once the finger has moved past the touch slop.
     */
    private fun axisLockFor(event: MotionEvent): Boolean? {
        if (event.actionMasked != MotionEvent.ACTION_MOVE) return null
        if (event.pointerCount != 1 || selectionActive) return null
        if (axis == AXIS_NONE) return null
        if (axis == AXIS_UNDECIDED) {
            // a long press is a selection, not a scroll: it is never locked
            if (event.eventTime - downTime > ViewConfiguration.getLongPressTimeout()) {
                axis = AXIS_NONE
                return null
            }
            val dx = abs(event.x - downX)
            val dy = abs(event.y - downY)
            if (dx < touchSlop && dy < touchSlop) return null
            axis = if (dy >= dx) AXIS_VERTICAL else AXIS_HORIZONTAL
        }
        return axis == AXIS_VERTICAL
    }

    /**
     * Called from the page client's onScaleChanged (WebView itself has no such callback).
     * Only a pinch counts: the page may change its own scale while it loads.
     */
    fun onPageScaleChanged() {
        if (multiTouch) evaluate()
    }

    private fun evaluate() {
        val zoomed = baseScale > 0f && scale > baseScale * ZOOM_IN_MARGIN
        setZoomedIn(zoomed)
        onPinchEnded?.invoke(zoomed)
    }

    private fun setZoomedIn(on: Boolean) {
        if (on == zoomedIn) return
        zoomedIn = on
        onZoomedInChanged?.invoke(on)
    }

    private companion object {
        const val AXIS_UNDECIDED = 0
        const val AXIS_NONE = 1
        const val AXIS_VERTICAL = 2
        const val AXIS_HORIZONTAL = 3

        /** A pinch must end at least 2% above the opening scale to count as zoomed in. */
        const val ZOOM_IN_MARGIN = 1.02f

        /** The hidden toolbar stays hidden for a day; a new selection shows nothing new. */
        const val HIDDEN_FOR_MS = 86_400_000L
    }
}
