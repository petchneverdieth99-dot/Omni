package com.omni.browser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.omni.browser.R
import com.omni.browser.util.Favicons
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * "Preview page": the link opens in a live WebView inside a draggable bottom
 * sheet on top of the current tab.
 *
 * The header shows the favicon, the page title and the domain, with ⤢ to promote
 * the preview into a real tab (inside the group of the page it came from) and ✕
 * to close. The preview keeps its own history, so Back inside it behaves like a
 * small browser.
 */
class LivePreviewSheet(
    private val activity: Activity,
    private val url: String,
    private val onExpand: (String) -> Unit
) {

    private var dialog: BottomSheetDialog? = null
    private var web: WebView? = null
    private val titleView = TextView(activity)
    private val domainView = TextView(activity)
    private val iconView = ImageView(activity)
    private val progress = ProgressBar(activity)

    private val mobileUa =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/125.0.0.0 Mobile Safari/537.36"

    fun isOpen(): Boolean = dialog?.isShowing == true

    fun currentUrl(): String = try {
        web?.url ?: url
    } catch (t: Throwable) {
        url
    }

    fun close() {
        dialog?.dismiss()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun show() {
        val sheet = BottomSheetDialog(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(ThemeManager.panel())

        // ---- header: favicon · title · domain · expand · close
        val handle = android.view.View(activity)
        handle.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 55))
        val handleParams = LinearLayout.LayoutParams(dp(38), dp(4))
        handleParams.gravity = Gravity.CENTER_HORIZONTAL
        handleParams.topMargin = dp(8)
        root.addView(handle, handleParams)

        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(12), dp(8), dp(6), dp(6))

        iconView.layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
        iconView.setImageDrawable(Favicons.drawable(activity, url, 16))
        header.addView(iconView)

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        titleView.text = Ui.hostOf(url)
        titleView.textSize = 14f
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        titleView.maxLines = 1
        titleView.setTextColor(ThemeManager.text())
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(titleView)
        domainView.text = Ui.hostOf(url)
        domainView.textSize = 11f
        domainView.setTextColor(ThemeManager.accentColor())
        domainView.typeface = ThemeManager.headingTypeface()
        texts.addView(domainView)
        header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val expand = TextView(activity)
        expand.text = "⤢"
        expand.contentDescription = "Open this preview as a full tab"
        expand.textSize = 17f
        expand.gravity = Gravity.CENTER
        expand.setPadding(dp(10), dp(4), dp(10), dp(4))
        expand.setTextColor(ThemeManager.accentColor())
        expand.setOnClickListener {
            val target = currentUrl()
            close()
            onExpand(target)
        }
        header.addView(expand)

        val closeView = TextView(activity)
        closeView.text = "✕"
        closeView.contentDescription = "Close the preview"
        closeView.textSize = 15f
        closeView.gravity = Gravity.CENTER
        closeView.setPadding(dp(10), dp(4), dp(10), dp(4))
        closeView.setTextColor(ThemeManager.muted())
        closeView.setOnClickListener { close() }
        header.addView(closeView)
        root.addView(header)

        val hairline = android.view.View(activity)
        hairline.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 45))
        root.addView(hairline, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        progress.max = 100
        progress.visibility = View.GONE
        progress.progressTintList = android.content.res.ColorStateList.valueOf(ThemeManager.accentColor())
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))

        val view = WebView(activity)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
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
            override fun onPageStarted(w: WebView, u: String?, favicon: Bitmap?) {
                super.onPageStarted(w, u, favicon)
                if (u != null && u.startsWith("http")) Favicons.put(activity, u, favicon)
                titleView.text = w.title ?: Ui.hostOf(u ?: url)
                domainView.text = Ui.hostOf(u ?: url)
            }

            override fun onPageFinished(w: WebView, u: String?) {
                super.onPageFinished(w, u)
                titleView.text = w.title ?: Ui.hostOf(u ?: url)
                domainView.text = Ui.hostOf(u ?: url)
                iconView.setImageDrawable(Favicons.drawable(activity, u ?: url, 16))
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
                if (w.title != null) titleView.text = w.title
            }

            override fun onReceivedTitle(w: WebView, title: String?) {
                super.onReceivedTitle(w, title)
                if (!title.isNullOrBlank()) titleView.text = title
            }
        }
        view.loadUrl(url)
        root.addView(
            view,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        sheet.setContentView(root)
        // 6.0: a tall sheet that does not fight the page for vertical drags. The page
        // inside scrolls like a page; ✕ (or Back) closes it.
        sheet.behavior.peekHeight = (activity.resources.displayMetrics.heightPixels * 0.9f).toInt()
        sheet.behavior.isDraggable = false
        try {
            sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        } catch (t: Throwable) {
            // older material versions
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
