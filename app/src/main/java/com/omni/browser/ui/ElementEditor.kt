package com.omni.browser.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.omni.browser.browser.EditorScript
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SiteRule
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Photo-editor style element editor.
 *
 * The page script draws a selection rectangle with eight resize handles and a
 * centre move box. This class persists every change as a normal site rule, so
 * the result survives a reload and can be reviewed in "Element rules".
 */
class ElementEditor(
    private val activity: Activity,
    private val webView: WebView,
    private val host: String,
    private val onChanged: () -> Unit
) {

    private var dialog: BottomSheetDialog? = null
    private var selector = ""
    private var tag = ""
    private var text = ""
    private var cssText = ""
    private var hidden = false
    private var removed = false
    private var tx = 0
    private var ty = 0
    private var width = 0
    private var height = 0
    private var sourceUrl = ""
    private var rectW = 0f          // last measured element size, in CSS pixels
    private var rectH = 0f
    private var info: TextView? = null
    private var opened = false

    /** 6.0: the frame and its handles are real Android views on top of the WebView. */
    private var overlay: ElementFrameOverlay? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pollRect = object : Runnable {
        override fun run() {
            if (!opened) return
            queryRect()
            handler.postDelayed(this, 180L)
        }
    }

    fun start() {
        opened = true
        attachOverlay()
        webView.evaluateJavascript(EditorScript.SCRIPT, null)
        handler.postDelayed(pollRect, 120L)
    }

    private fun attachOverlay() {
        try {
            val parent = webView.parent as? ViewGroup ?: return
            if (overlay?.parent === parent) return
            val view = ElementFrameOverlay(activity)
            view.onApply = { dx, dy, w, h ->
                evaluate("window.__omniEditorApply && window.__omniEditorApply($dx,$dy,$w,$h);")
            }
            view.onFinished = { dx, dy, w, h ->
                tx = dx
                ty = dy
                width = w
                height = h
                evaluate("window.__omniEditorFinish && window.__omniEditorFinish($dx,$dy,$w,$h);")
                updateInfo()
            }
            parent.addView(
                view,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            overlay = view
        } catch (t: Throwable) {
            // the editor still works through the panel buttons
        }
    }

    /** Asks the page where the selected element is right now. */
    private fun queryRect() {
        try {
            webView.evaluateJavascript("(window.__omniEditorRect ? window.__omniEditorRect() : '');") { raw ->
                val decoded = try {
                    JSONTokener(raw ?: "").nextValue() as? String ?: ""
                } catch (t: Throwable) {
                    ""
                }
                if (decoded.isBlank() || decoded == "null") {
                    overlay?.clear()
                    return@evaluateJavascript
                }
                val json = try {
                    JSONObject(decoded)
                } catch (t: Throwable) {
                    return@evaluateJavascript
                }
                val left = json.optDouble("l", 0.0).toFloat()
                val top = json.optDouble("t", 0.0).toFloat()
                val w = json.optDouble("w", 0.0).toFloat()
                val h = json.optDouble("h", 0.0).toFloat()
                val vw = json.optDouble("vw", 0.0).toFloat()
                if (w <= 0f || h <= 0f) {
                    overlay?.clear()
                    return@evaluateJavascript
                }
                rectW = w
                rectH = h
                val incoming = json.optString("selector")
                if (incoming.isNotBlank() && incoming != selector) {
                    selector = incoming
                    tag = json.optString("tag", tag)
                    sourceUrl = json.optString("pageUrl", sourceUrl)
                    text = ""
                    cssText = ""
                    hidden = false
                    removed = false
                    showPanel()
                }
                overlay?.show(
                    android.graphics.RectF(left, top, left + w, top + h),
                    vw,
                    json.optInt("tx", tx),
                    json.optInt("ty", ty)
                )
            }
        } catch (t: Throwable) {
            // ignore
        }
    }

    fun isOpen(): Boolean = opened

    fun onSelect(payload: JSONObject) {
        selector = payload.optString("selector")
        tag = payload.optString("tag")
        text = ""
        cssText = ""
        hidden = false
        removed = false
        tx = payload.optInt("tx")
        ty = payload.optInt("ty")
        width = 0
        height = 0
        sourceUrl = payload.optString("pageUrl")
        showPanel()
    }

    fun onGeometry(payload: JSONObject) {
        val incoming = payload.optString("selector")
        if (incoming.isNotBlank() && incoming != selector) {
            // a drag finished on a different element than the panel knows about
            selector = incoming
            sourceUrl = sourceUrl.ifBlank { webView.url ?: "" }
        }
        tx = payload.optInt("tx")
        ty = payload.optInt("ty")
        width = payload.optInt("width")
        height = payload.optInt("height")
        updateInfo()
        saveRule()
    }

    fun stop() {
        opened = false
        try {
            handler.removeCallbacks(pollRect)
        } catch (t: Throwable) {
            // ignore
        }
        overlay?.let { view ->
            try {
                view.clear()
                (view.parent as? ViewGroup)?.removeView(view)
            } catch (t: Throwable) {
                // ignore
            }
        }
        overlay = null
        try {
            webView.evaluateJavascript(
                "(function(){try{if(window.__omniEditorStop){window.__omniEditorStop();}}catch(e){}})();",
                null
            )
        } catch (t: Throwable) {
            // ignore
        }
        dialog?.dismiss()
        dialog = null
    }

    private fun dp(value: Int): Int = Ui.dp(activity, value.toFloat())

    private fun night(): Boolean = ThemeManager.isNight()
    private fun onColor(): Int = if (night()) Color.WHITE else 0xFF1B1D22.toInt()
    private fun panelColor(): Int = if (night()) 0xFF14171E.toInt() else Color.WHITE

    private fun showPanel() {
        if (dialog?.isShowing == true) {
            updateInfo()
            return
        }
        val sheet = BottomSheetDialog(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(panelColor())
        root.setPadding(dp(16), dp(12), dp(16), dp(14))

        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL

        val title = TextView(activity)
        title.text = "Edit element"
        title.textSize = 16f
        title.setTypeface(title.typeface, Typeface.BOLD)
        title.setTextColor(onColor())
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val done = TextView(activity)
        done.text = "Done"
        done.textSize = 13f
        done.setPadding(dp(12), dp(6), dp(4), dp(6))
        done.setTextColor(ThemeManager.accentColor())
        done.setOnClickListener { stop() }
        header.addView(done)
        root.addView(header)

        val subtitle = TextView(activity)
        subtitle.text = "<$tag>  ${selector.take(70)}"
        subtitle.textSize = 11f
        subtitle.setTextColor(0xFF8A93A6.toInt())
        subtitle.maxLines = 2
        root.addView(subtitle)

        info = TextView(activity)
        info?.textSize = 11.5f
        info?.setTextColor(0xFF8A93A6.toInt())
        info?.setPadding(0, dp(4), 0, dp(8))
        root.addView(info)
        updateInfo()

        val scroll = ScrollView(activity)
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        scroll.addView(box)

        box.addView(actionRow(
            listOf(
                "Text" to { promptText() },
                "Colour" to { promptColor("color") },
                "Fill" to { promptColor("background-color") }
            )
        ))
        box.addView(actionRow(
            listOf(
                "Hide" to { toggleHide() },
                "Remove" to { removeElement() },
                "Reset" to { resetElement() }
            )
        ))
        box.addView(actionRow(
            listOf(
                "Move up" to { moveElement("up") },
                "Move down" to { moveElement("down") },
                "Cancel" to { stop() }
            )
        ))
        // 6.0: text controls that always work, even if a page fights the drag.
        box.addView(actionRow(
            listOf(
                "◀ 10" to { nudge(-10, 0) },
                "▲ 10" to { nudge(0, -10) },
                "▼ 10" to { nudge(0, 10) },
                "10 ▶" to { nudge(10, 0) }
            )
        ))
        box.addView(actionRow(
            listOf(
                "Narrower" to { resize(-20, 0) },
                "Wider" to { resize(20, 0) },
                "Shorter" to { resize(0, -20) },
                "Taller" to { resize(0, 20) }
            )
        ))

        val hint = TextView(activity)
        hint.text = "The white squares on the picture are real handles: drag one to resize, drag " +
            "inside the frame to move. If a page fights the squeeze, use ◀ ▲ ▼ ▶ and " +
            "Narrower/Wider/Shorter/Taller below. Changes are saved as rules for $host."
        hint.textSize = 11f
        hint.setTextColor(0xFF8A93A6.toInt())
        hint.setPadding(0, dp(10), 0, 0)
        box.addView(hint)

        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        sheet.setContentView(root)
        sheet.behavior.peekHeight = (activity.resources.displayMetrics.heightPixels * 0.62f).toInt()
        sheet.setOnDismissListener {
            opened = false
            try {
                webView.evaluateJavascript(
                    "(function(){try{if(window.__omniEditorStop){window.__omniEditorStop();}}catch(e){}})();",
                    null
                )
            } catch (t: Throwable) {
                // ignore
            }
        }
        dialog = sheet
        sheet.show()
    }

    private fun actionRow(actions: List<Pair<String, () -> Unit>>): View {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(4), 0, dp(4))
        actions.forEach { (label, action) ->
            val button = TextView(activity)
            button.text = label
            button.textSize = 12f
            button.gravity = Gravity.CENTER
            button.setPadding(0, dp(10), 0, dp(10))
            button.setTextColor(onColor())
            button.background = Ui.rounded(
                if (night()) 0xFF232833.toInt() else 0xFFEDF0F5.toInt(),
                dp(10).toFloat()
            )
            button.setOnClickListener { action() }
            row.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            })
        }
        return row
    }

    private fun updateInfo() {
        val parts = ArrayList<String>()
        if (width > 0 || height > 0) parts.add("$width × $height px")
        if (tx != 0 || ty != 0) parts.add("moved $tx,$ty")
        if (hidden) parts.add("hidden")
        info?.text = if (parts.isEmpty()) "Tap another element to switch" else parts.joinToString(" · ")
    }

    private fun promptText() {
        Ui.input(activity, "Element text", text, "New text") { value ->
            text = value
            evaluate("window.__omniEditorSetText && window.__omniEditorSetText(" + JSONObject.quote(value) + ");")
            saveRule()
        }
    }

    private fun promptColor(property: String) {
        val label = if (property == "color") "Text colour" else "Background colour"
        Ui.input(activity, label, "#ffffff", "CSS colour, e.g. #ffcc00 or red") { value ->
            val safe = value.trim()
            if (safe.isEmpty() || safe.length > 40 || safe.contains(';') || safe.contains('(')) {
                Ui.toast(activity, "Use a simple CSS colour")
                return@input
            }
            evaluate(
                "window.__omniEditorSetStyle && window.__omniEditorSetStyle(" +
                    JSONObject.quote(property) + "," + JSONObject.quote(safe) + ");"
            )
            cssText = if (cssText.isBlank()) "$property: $safe" else "$cssText; $property: $safe"
            saveRule()
        }
    }

    private fun toggleHide() {
        hidden = !hidden
        if (hidden) {
            evaluate("window.__omniEditorHide && window.__omniEditorHide();")
        } else {
            evaluate("window.__omniEditorSetStyle && window.__omniEditorSetStyle('display','');")
        }
        updateInfo()
        saveRule()
    }

    private fun removeElement() {
        if (selector.isBlank()) return
        removed = true
        saveRule()
        evaluate("window.__omniEditorRemove && window.__omniEditorRemove();")
        stop()
    }

    private fun moveElement(direction: String) {
        evaluate(
            "window.__omniEditorMove && window.__omniEditorMove(" + JSONObject.quote(direction) + ");"
        )
    }

    private fun resetElement() {
        if (selector.isBlank()) return
        evaluate("window.__omniEditorReset && window.__omniEditorReset();")
        val matches = RulesRepository.rules.filter { it.site == host && it.selector == selector }
        matches.forEach { RulesRepository.delete(it.id) }
        ChangeBus.rulesChanged()
        onChanged()
        Ui.toast(activity, "Element reset")
        stop()
        try {
            webView.reload()
        } catch (t: Throwable) {
            // ignore
        }
    }

    /** Moves the element by [dx]/[dy] CSS pixels from the panel. */
    private fun nudge(dx: Int, dy: Int) {
        if (selector.isBlank()) {
            Ui.toast(activity, "Tap an element first")
            return
        }
        tx += dx
        ty += dy
        evaluate("window.__omniEditorFinish && window.__omniEditorFinish($tx,$ty,$width,$height);")
        updateInfo()
    }

    /** Grows or shrinks the element by [dw]/[dh] CSS pixels from the panel. */
    private fun resize(dw: Int, dh: Int) {
        if (selector.isBlank()) {
            Ui.toast(activity, "Tap an element first")
            return
        }
        val w = if (width <= 0) overlayWidth() else width
        val h = if (height <= 0) overlayHeight() else height
        width = (w + dw).coerceAtLeast(24)
        height = (h + dh).coerceAtLeast(16)
        evaluate("window.__omniEditorFinish && window.__omniEditorFinish($tx,$ty,$width,$height);")
        updateInfo()
    }

    /** The element's current width, in CSS pixels (measured when it was selected). */
    private fun overlayWidth(): Int = when {
        rectW > 0f -> rectW.toInt()
        else -> 240
    }

    private fun overlayHeight(): Int = when {
        rectH > 0f -> rectH.toInt()
        else -> 160
    }

    private fun evaluate(js: String) {
        try {
            webView.evaluateJavascript("(function(){try{$js}catch(e){}})();", null)
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun saveRule() {
        if (selector.isBlank() || removed) {
            if (removed && selector.isNotBlank()) {
                val rule = SiteRule(
                    site = host,
                    label = "Remove <$tag>",
                    matchType = SiteRule.MATCH_CSS,
                    selector = selector,
                    sourceUrl = sourceUrl,
                    remove = true,
                    createdAt = System.currentTimeMillis()
                )
                RulesRepository.upsert(rule)
                ChangeBus.rulesChanged()
                onChanged()
            }
            return
        }
        val rule = SiteRule(
            site = host,
            label = "Edit <$tag>",
            matchType = SiteRule.MATCH_CSS,
            selector = selector,
            sourceUrl = sourceUrl,
            hide = hidden,
            text = text,
            cssText = cssText,
            dx = tx,
            dy = ty,
            width = width.coerceAtLeast(0),
            height = height.coerceAtLeast(0),
            createdAt = System.currentTimeMillis()
        )
        RulesRepository.upsert(rule)
        ChangeBus.rulesChanged()
        onChanged()
    }
}
