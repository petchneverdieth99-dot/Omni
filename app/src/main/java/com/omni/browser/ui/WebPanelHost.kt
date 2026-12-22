package com.omni.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.WebPanelsRepository
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.Ui

/**
 * The sliding "web panel" next to the main tab.
 *
 * A pinned site (ChatGPT, WhatsApp, X, Keep, anything) opens in a phone sized
 * WebView that covers part of the screen, with its own header, its own history
 * and a chip row to switch between the pinned panels. Cookies are shared with the
 * browser, so a site you are signed in to in a tab is signed in here too.
 */
class WebPanelHost(private val context: Context) {

    private val root = FrameLayout(context)
    private val card = LinearLayout(context)
    private val titleView = TextView(context)
    private val chipRow = LinearLayout(context)
    private val progress = ProgressBar(context)
    private val web = WebView(context)
    private val container = FrameLayout(context)

    private var currentId: String = ""
    private var expanded = false
    private var onClosed: (() -> Unit)? = null

    private val mobileUa =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/125.0.0.0 Mobile Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    fun build(): View {
        WebPanelsRepository.load()
        root.visibility = View.GONE
        root.setBackgroundColor(0x66000000)

        card.orientation = LinearLayout.VERTICAL
        card.background = Ui.roundedStroke(
            panel(), hairline(), Ui.dp(context, 1f).toFloat(), 0f
        )
        card.elevation = Ui.dp(context, 12f).toFloat()

        val header = LinearLayout(context)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(Ui.dp(context, 12f), Ui.dp(context, 8f), Ui.dp(context, 6f), Ui.dp(context, 4f))

        val icon = ImageView(context)
        icon.setImageDrawable(Avatars.of(context, "panel", 20))
        header.addView(icon, LinearLayout.LayoutParams(Ui.dp(context, 20f), Ui.dp(context, 20f)).apply {
            marginEnd = Ui.dp(context, 8f)
        })

        titleView.textSize = 13f
        titleView.typeface = com.omni.browser.util.ThemeManager.headingTypeface()
        titleView.setTextColor(accent())
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val expand = TextView(context)
        expand.text = "⤢"
        expand.textSize = 16f
        expand.gravity = Gravity.CENTER
        expand.setPadding(Ui.dp(context, 8f), Ui.dp(context, 4f), Ui.dp(context, 8f), Ui.dp(context, 4f))
        expand.setTextColor(accent())
        expand.setOnClickListener { toggleWidth() }
        header.addView(expand)

        val close = TextView(context)
        close.text = "✕"
        close.textSize = 15f
        close.gravity = Gravity.CENTER
        close.setPadding(Ui.dp(context, 8f), Ui.dp(context, 4f), Ui.dp(context, 8f), Ui.dp(context, 4f))
        close.setTextColor(text())
        close.setOnClickListener { hide() }
        header.addView(close)

        card.addView(header)

        val chipsScroll = android.widget.HorizontalScrollView(context)
        chipsScroll.isHorizontalScrollBarEnabled = false
        chipRow.orientation = LinearLayout.HORIZONTAL
        chipRow.setPadding(Ui.dp(context, 8f), 0, Ui.dp(context, 8f), Ui.dp(context, 6f))
        chipsScroll.addView(chipRow)
        card.addView(chipsScroll)

        progress.max = 100
        progress.progressTintList = android.content.res.ColorStateList.valueOf(accent())
        progress.visibility = View.GONE
        card.addView(
            progress,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 2f))
        )

        web.settings.apply {
            javaScriptEnabled = SettingsRepository.javascriptEnabled
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = mobileUa
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null && url.startsWith("http")) Favicons.put(context, url, favicon)
                titleView.text = view.title ?: ""
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean = false
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                if (view.title != null) titleView.text = view.title
            }
        }
        container.addView(
            web,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        card.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val params = FrameLayout.LayoutParams(
            (context.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            FrameLayout.LayoutParams.MATCH_PARENT,
            Gravity.END
        )
        root.addView(card, params)
        root.setOnClickListener { /* swallow taps next to the panel */ }
        rebuildChips()
        return root
    }

    fun onClose(listener: () -> Unit) {
        onClosed = listener
    }

    fun isOpen(): Boolean = root.visibility == View.VISIBLE

    fun currentPanelId(): String = currentId

    fun show(panelId: String? = null) {
        WebPanelsRepository.load()
        rebuildChips()
        val target = when {
            panelId != null -> WebPanelsRepository.panels.firstOrNull { it.id == panelId }
            currentId.isNotEmpty() -> WebPanelsRepository.panels.firstOrNull { it.id == currentId }
            else -> WebPanelsRepository.panels.firstOrNull()
        } ?: run {
            Ui.toast(context, "No web panel pinned yet")
            return
        }
        root.visibility = View.VISIBLE
        load(target)
    }

    fun hide() {
        root.visibility = View.GONE
        onClosed?.invoke()
    }

    fun destroy() {
        try {
            web.loadUrl("about:blank")
            web.destroy()
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun load(panel: WebPanelsRepository.Panel) {
        currentId = panel.id
        titleView.text = panel.title
        if (panel.url.isNotBlank() && web.url != panel.url) web.loadUrl(panel.url)
        rebuildChips()
    }

    private fun rebuildChips() {
        chipRow.removeAllViews()
        WebPanelsRepository.load()
        WebPanelsRepository.panels.forEach { panel ->
            val active = panel.id == currentId
            val chip = TextView(context)
            chip.text = panel.title.ifBlank { Avatars.hostLabel(panel.url) }
            chip.textSize = 11.5f
            chip.maxLines = 1
            chip.setPadding(Ui.dp(context, 10f), Ui.dp(context, 5f), Ui.dp(context, 10f), Ui.dp(context, 5f))
            chip.setTextColor(if (active) Color.WHITE else text())
            chip.background = Ui.rounded(
                if (active) accent() else hairline(),
                Ui.dp(context, 12f).toFloat()
            )
            chip.setOnClickListener { load(panel) }
            chip.setOnLongClickListener {
                val activity = context as? android.app.Activity
                if (activity == null) {
                    WebPanelsRepository.remove(panel.id)
                    rebuildChips()
                    return@setOnLongClickListener true
                }
                Ui.confirm(
                    activity,
                    "Remove “${panel.title}”?",
                    "The panel is unpinned. The website itself is untouched.",
                    "Remove"
                ) {
                    WebPanelsRepository.remove(panel.id)
                    if (currentId == panel.id) {
                        WebPanelsRepository.panels.firstOrNull()?.let { first -> load(first) }
                            ?: hide()
                    }
                    rebuildChips()
                }
                true
            }
            chipRow.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = Ui.dp(context, 6f) })
        }
    }

    private fun toggleWidth() {
        expanded = !expanded
        val width = (context.resources.displayMetrics.widthPixels * if (expanded) 1.0f else 0.90f).toInt()
        val params = card.layoutParams as FrameLayout.LayoutParams
        params.width = width
        card.layoutParams = params
    }

    private fun panel(): Int = com.omni.browser.util.ThemeManager.panel()

    private fun text(): Int = com.omni.browser.util.ThemeManager.text()

    private fun hairline(): Int = com.omni.browser.util.ThemeManager.alpha(
        com.omni.browser.util.ThemeManager.accentColor(), 45
    )

    private fun accent(): Int = com.omni.browser.util.ThemeManager.accentColor()
}
