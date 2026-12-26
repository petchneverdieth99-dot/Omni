package com.omni.browser.browser

import android.content.Context
import android.util.AttributeSet
import android.view.ActionMode
import android.view.MotionEvent
import android.webkit.WebView

/**
 * 14.0: a WebView that knows when the reader has pinch-zoomed in to inspect the page.
 *
 * The state is "zoomed in" when the page's own scale ends a pinch above the scale the page
 * opened at. Toolbar zoom and text size change the page through CSS and the text setting,
 * not this scale, so they never set it. [onZoomedInChanged] fires only when the state changes.
 */
class PinchWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : WebView(context, attrs) {

    /** Called with true when a pinch takes the page past its opening scale, false when it returns. */
    var onZoomedInChanged: ((Boolean) -> Unit)? = null

    /** The scale the page opened at. Zero until the page has finished loading. */
    private var baseScale = 0f
    private var zoomedIn = false

    /** A second finger has been down during the current touch. */
    private var multiTouch = false

    /** Records the opening scale once a page has finished loading. */
    fun markBaseScale() {
        baseScale = scale
        setZoomedIn(false)
    }

    /** A new page starts unfrozen; its document is new, so nothing from the last one applies. */
    fun resetForNewPage() {
        baseScale = 0f
        multiTouch = false
        setZoomedIn(false)
    }

    /**
     * 16.0: the page's floating text toolbar is not shown over the words. The reader gets Copy,
     * Select All and Look Up in a small menu placed beside the selection instead. Text fields keep
     * their own menu, so paste still works there.
     */
    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        if (keepsNativeMenu()) super.startActionMode(callback) else null

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        if (keepsNativeMenu()) super.startActionMode(callback, type) else null

    private fun keepsNativeMenu(): Boolean =
        hitTestResult?.type == WebView.HitTestResult.EDIT_TEXT_TYPE

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
            MotionEvent.ACTION_MOVE -> if (event.pointerCount >= 2) multiTouch = true
            MotionEvent.ACTION_POINTER_UP -> {
                // one finger is lifting; if two were down, a pinch has just ended
                if (event.pointerCount == 2) evaluate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (multiTouch) evaluate()
                multiTouch = false
            }
        }
        return super.dispatchTouchEvent(event)
    }

    /**
     * Called from the page client's onScaleChanged (WebView itself has no such callback).
     * Only a pinch counts: the page may change its own scale while it loads.
     */
    fun onPageScaleChanged() {
        if (multiTouch) evaluate()
    }

    private fun evaluate() {
        setZoomedIn(baseScale > 0f && scale > baseScale * ZOOM_IN_MARGIN)
    }

    private fun setZoomedIn(on: Boolean) {
        if (on == zoomedIn) return
        zoomedIn = on
        onZoomedInChanged?.invoke(on)
    }

    private companion object {
        /** A pinch must end at least 2% above the opening scale to count as zoomed in. */
        const val ZOOM_IN_MARGIN = 1.02f
    }
}
