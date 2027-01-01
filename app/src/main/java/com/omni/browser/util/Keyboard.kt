package com.omni.browser.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/**
 * 12.0: the one place that opens and closes the on-screen keyboard.
 *
 * - Focusing a text box never opens the keyboard by itself. A tab that closes, a page that
 *   changes or the focus moving to the first field on screen leaves the keyboard closed. Text
 *   boxes are set up with [quiet], which tells Android not to open the keyboard on focus.
 * - A real tap on a text box opens it ([open], called from that box's click listener).
 * - While the user types, the keyboard stays open. Typing ends by an explicit action: the
 *   Done/Go key, the Back button, a tap outside the box on the page or home screen, or a tab /
 *   screen change. Each of those calls [finish], which always hides the keyboard and gives the
 *   focus up, so it can never be left on screen.
 * - Picking an option from the suggestion list keeps the keyboard and the cursor in the box.
 *   That list is its own popup window, so its taps never reach the screen's touch handling.
 */
object Keyboard {

    private val handler = Handler(Looper.getMainLooper())

    /** The box no longer opens the keyboard when it gains focus; a tap still does. */
    fun quiet(field: EditText) {
        try {
            field.showSoftInputOnFocus = false
        } catch (t: Throwable) {
            // very old platforms: the box simply behaves as before
        }
    }

    /** Opens the keyboard for [view]. Only call this from a user tap on that view. */
    fun open(view: View) {
        try {
            if (!view.hasFocus()) view.requestFocus()
            val manager = manager(view.context) ?: return
            manager.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
            // the first tap is sometimes ignored while the window settles: ask once more
            handler.postDelayed({
                try {
                    if (view.isAttachedToWindow && view.hasFocus()) {
                        manager.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                    }
                } catch (t: Throwable) {
                    // a missing keyboard must never crash the browser
                }
            }, 200L)
        } catch (t: Throwable) {
            // a missing input method must never crash the browser
        }
    }

    /**
     * Closes the keyboard and gives up the focus of [view]. Does nothing when [view] does not
     * have focus, so a keyboard that belongs to something else (a web page's field) stays open.
     */
    fun close(view: View) {
        if (!view.hasFocus()) return
        try {
            manager(view.context)?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        } catch (t: Throwable) {
            // ignore
        }
    }

    /**
     * Ends typing for good: hides the keyboard and gives up the focus of [view], whether or not it
     * has it. Every explicit way of finishing (Done, Back, leaving the screen) goes through here.
     */
    fun finish(view: View) {
        try {
            manager(view.context)?.hideSoftInputFromWindow(view.windowToken, 0)
            view.clearFocus()
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun manager(context: Context): InputMethodManager? =
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
}
