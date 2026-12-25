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
import com.omni.browser.browser.PageZoom
import com.omni.browser.browser.SiteIdentity
import com.omni.browser.data.ZoomRepository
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
        val screenHeight = activity.resources.displayMetrics.heightPixels
        val sheetHeight = (screenHeight * 0.94f).toInt()

        // 6.2: the sheet's height is fixed in pixels. A bottom sheet measures its
        // content with wrap_content, so the WebView below the header used to be
        // given a height of zero — that is why "Preview page" only showed its top
        // bar. With an exact height on the column, the weight below resolves.
        val holder = FrameLayout(activity)
        Ui.roundPanel(holder, activity)
        val body = LinearLayout(activity)
        body.orientation = LinearLayout.VERTICAL
        body.setBackgroundColor(ThemeManager.panel())
        holder.addView(
            body,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                sheetHeight - dp(24)
            )
        )

        // ---- header: favicon · title · domain · expand · close
        val handle = android.view.View(activity)
        handle.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 55))
        val handleParams = LinearLayout.LayoutParams(dp(38), dp(4))
        handleParams.gravity = Gravity.CENTER_HORIZONTAL
        handleParams.topMargin = dp(8)
        body.addView(handle, handleParams)

        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(12), dp(8), dp(6), dp(6))

        iconView.layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(10) }
        iconView.setImageDrawable(Favicons.drawable(activity, url, 16))
        header.addView(iconView)

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        titleView.text = SiteIdentity.headerUrl(url)
        titleView.textSize = 14f
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        titleView.maxLines = 1
        titleView.setTextColor(ThemeManager.text())
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(titleView)
        domainView.text = SiteIdentity.headerUrl(url)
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
        body.addView(header)

        val hairline = android.view.View(activity)
        hairline.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 45))
        body.addView(hairline, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        progress.max = 100
        progress.visibility = View.GONE
        progress.progressTintList = android.content.res.ColorStateList.valueOf(ThemeManager.accentColor())
        body.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))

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
        // 10.0: the header names the page the preview shows: its title, and its own address
        // on the second line (not just the host, which is what every site shares).
        fun showAddress(title: String?, address: String) {
            titleView.text = if (title.isNullOrBlank()) SiteIdentity.headerUrl(address) else title.trim()
            domainView.text = SiteIdentity.headerUrl(address)
        }
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(w: WebView, u: String?, favicon: Bitmap?) {
                super.onPageStarted(w, u, favicon)
                if (u != null && u.startsWith("http")) Favicons.put(activity, u, favicon)
                showAddress(w.title, u ?: url)
            }

            override fun onPageFinished(w: WebView, u: String?) {
                super.onPageFinished(w, u)
                showAddress(w.title, u ?: url)
                iconView.setImageDrawable(Favicons.drawable(activity, u ?: url, 16))
                // the preview honours the same zoom, in the same mode, as a real tab
                val host = Ui.hostOf(u ?: url)
                try {
                    if (ZoomRepository.textOnly) {
                        val text = ZoomRepository.getText(host)
                        if (w.settings.textZoom != text) w.settings.textZoom = text
                    } else {
                        val target = ZoomRepository.get(host)
                        if (target != 100) {
                            val px = if (w.width > 0) w.width else activity.resources.displayMetrics.widthPixels
                            w.evaluateJavascript(
                                PageZoom.scriptWithRetry(target, px / activity.resources.displayMetrics.density), null
                            )
                        }
                    }
                } catch (t: Throwable) {
                    // a page that refuses scripts keeps its size
                }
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
                if (!w.title.isNullOrBlank()) titleView.text = w.title
            }

            override fun onReceivedTitle(w: WebView, title: String?) {
                super.onReceivedTitle(w, title)
                if (!title.isNullOrBlank()) titleView.text = title.trim()
            }
        }
        view.loadUrl(url)
        // weight 1 inside a column of exact height: the page gets every pixel the
        // header does not use and scrolls inside the sheet.
        body.addView(
            view,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        sheet.setContentView(holder)
        // A tall, fixed sheet: the page inside scrolls like a page, so the sheet
        // itself must not steal vertical drags. ✕, ⤢ or Back closes it.
        sheet.behavior.peekHeight = sheetHeight
        sheet.behavior.isDraggable = false
        sheet.behavior.skipCollapsed = true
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
