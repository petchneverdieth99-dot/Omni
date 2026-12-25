package com.omni.browser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.omni.browser.data.SearchEngine
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * 13.0: the word lookup. A long press on a word highlights it and copies it, and this sheet
 * shows the search results for it, the way Chrome's "Search" from a text selection does.
 *
 * The sheet opens half way up the screen and can be dragged up to nearly the full height (or
 * down to close). The results are the search engine's own page, shown in a WebView; ⤢ opens
 * the same results as a full tab, ✕ closes the sheet.
 */
class WordLookupSheet(
    private val activity: Activity,
    private val word: String,
    private val engine: SearchEngine,
    private val onExpand: (String) -> Unit
) {

    private var dialog: BottomSheetDialog? = null
    private var web: WebView? = null
    private val titleView = TextView(activity)
    private val subtitleView = TextView(activity)
    private val progress = ProgressBar(activity)

    private val mobileUa =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/125.0.0.0 Mobile Safari/537.36"

    private val searchUrl: String = engine.searchUrl(word)

    fun isOpen(): Boolean = dialog?.isShowing == true

    fun close() {
        dialog?.dismiss()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun show() {
        val sheet = BottomSheetDialog(activity)
        val screenHeight = activity.resources.displayMetrics.heightPixels
        val sheetHeight = (screenHeight * 0.94f).toInt()

        // The body has an exact height, so the sheet can measure it (see LivePreviewSheet):
        // the results view below the header takes the remaining height.
        val holder = FrameLayout(activity)
        Ui.roundPanel(holder, activity)
        val body = LinearLayout(activity)
        body.orientation = LinearLayout.VERTICAL
        body.setBackgroundColor(ThemeManager.panel())
        holder.addView(
            body,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, sheetHeight - dp(24))
        )

        // ---- drag handle
        val handle = View(activity)
        handle.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 55))
        val handleParams = LinearLayout.LayoutParams(dp(38), dp(4))
        handleParams.gravity = Gravity.CENTER_HORIZONTAL
        handleParams.topMargin = dp(8)
        body.addView(handle, handleParams)

        // ---- header: magnifier · the word · engine · expand · close
        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(12), dp(8), dp(6), dp(6))

        val icon = TextView(activity)
        icon.text = "⌕"
        icon.textSize = 18f
        icon.setTextColor(ThemeManager.accentColor())
        icon.setPadding(0, 0, dp(10), 0)
        header.addView(icon)

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        titleView.text = "“$word”"
        titleView.textSize = 15f
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        titleView.setTextColor(ThemeManager.text())
        texts.addView(titleView)
        subtitleView.text = "${engine.label} · search results"
        subtitleView.textSize = 11f
        subtitleView.maxLines = 1
        subtitleView.ellipsize = android.text.TextUtils.TruncateAt.END
        subtitleView.setTextColor(ThemeManager.accentColor())
        subtitleView.typeface = ThemeManager.headingTypeface()
        texts.addView(subtitleView)
        header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val expand = TextView(activity)
        expand.text = "⤢"
        expand.contentDescription = "Open these results as a full tab"
        expand.textSize = 17f
        expand.gravity = Gravity.CENTER
        expand.setPadding(dp(10), dp(4), dp(10), dp(4))
        expand.setTextColor(ThemeManager.accentColor())
        expand.setOnClickListener {
            val target = web?.url?.takeIf { it.startsWith("http") } ?: searchUrl
            close()
            onExpand(target)
        }
        header.addView(expand)

        val closeView = TextView(activity)
        closeView.text = "✕"
        closeView.contentDescription = "Close the search results"
        closeView.textSize = 15f
        closeView.gravity = Gravity.CENTER
        closeView.setPadding(dp(10), dp(4), dp(10), dp(4))
        closeView.setTextColor(ThemeManager.muted())
        closeView.setOnClickListener { close() }
        header.addView(closeView)
        body.addView(header)

        val hairline = View(activity)
        hairline.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 45))
        body.addView(hairline, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        progress.max = 100
        progress.visibility = View.GONE
        progress.progressTintList = android.content.res.ColorStateList.valueOf(ThemeManager.accentColor())
        body.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))

        // ---- the results
        val view = WebView(activity)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = mobileUa
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.webViewClient = object : WebViewClient() {
            override fun onPageFinished(w: WebView, u: String?) {
                super.onPageFinished(w, u)
                // the results page keeps the engine's own title; the sheet shows the word
                if (!u.isNullOrBlank()) subtitleView.text = "${engine.label} · search results"
            }

            override fun shouldOverrideUrlLoading(
                w: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean = !request.url.toString().startsWith("http")
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(w: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }
        view.loadUrl(searchUrl)
        // weight 1 inside a column of exact height: the results take every pixel the header
        // does not, and they scroll inside the sheet.
        body.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        sheet.setContentView(holder)
        // Fit to contents, so the expanded height is the body's (94 % of the screen). The
        // sheet opens at half the screen and can be dragged up to the expanded height; it
        // can be dragged down to close it.
        sheet.behavior.isFitToContents = true
        sheet.behavior.skipCollapsed = false
        sheet.behavior.isHideable = true
        sheet.behavior.isDraggable = true
        sheet.behavior.peekHeight = (screenHeight * 0.5f).toInt()
        try {
            sheet.behavior.state = BottomSheetBehavior.STATE_COLLAPSED
        } catch (t: Throwable) {
            // the default state is collapsed already
        }
        sheet.setOnDismissListener {
            try {
                view.stopLoading()
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            } catch (t: Throwable) {
                // the sheet is already gone
            }
            web = null
        }
        web = view
        dialog = sheet
        sheet.show()
    }

    private fun dp(value: Int): Int = Ui.dp(activity, value.toFloat())
}
