package com.omni.browser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.omni.browser.BaseActivity
import com.omni.browser.browser.CrxInstaller
import com.omni.browser.util.Favicons
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * 7.0: the Chrome Web Store, inside Omni.
 *
 * Vivaldi lets you open the store, find an extension and install it from the page
 * you are on. Omni does the same, but honestly: a WebView has no `chrome.webstore`
 * API, so the store's own "Add to Chrome" button cannot install anything. Instead
 * this screen watches the URL, and whenever it holds an extension id (any
 * `/detail/<name>/<id>` page) it offers an **Install** button that downloads the
 * official CRX from Google and unpacks it with [CrxInstaller].
 *
 * The page itself runs with a desktop user agent, because the store refuses to
 * show anything useful to a mobile browser.
 */
class StoreActivity : BaseActivity() {

    companion object {
        const val EXTRA_URL = "store_url"
        private const val HOME = "https://chromewebstore.google.com/"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/125.0.0.0 Safari/537.36"

        /** Opens the store on [url]; used by the extensions screen and the browser. */
        fun start(from: Activity, url: String = HOME) {
            from.startActivity(Intent(from, StoreActivity::class.java).putExtra(EXTRA_URL, url))
        }
    }

    private lateinit var web: WebView
    private lateinit var urlField: EditText
    private lateinit var progress: ProgressBar
    private lateinit var installBar: LinearLayout
    private lateinit var installLabel: TextView
    private var pendingId: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val self = this

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(ThemeManager.panel())

        // ---- toolbar: close · back · address · reload
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(ThemeManager.elevated())
        bar.setPadding(dp(4), dp(6), dp(6), dp(6))

        val close = iconButton("✕", "Close the store")
        close.setOnClickListener { finish() }
        bar.addView(close)

        val back = iconButton("‹", "Back")
        back.setOnClickListener { if (web.canGoBack()) web.goBack() }
        bar.addView(back)

        urlField = EditText(this)
        urlField.setText(HOME)
        urlField.textSize = 12f
        urlField.maxLines = 1
        urlField.setSingleLine(true)
        urlField.setPadding(dp(10), 0, dp(10), 0)
        urlField.setTextColor(ThemeManager.text())
        urlField.setHintTextColor(ThemeManager.muted())
        urlField.background = Ui.roundedStroke(
            ThemeManager.panel(),
            ThemeManager.alpha(ThemeManager.accentColor(), 45),
            dp(1).toFloat(),
            dp(10).toFloat()
        )
        urlField.setOnEditorActionListener { _, _, _ ->
            val text = urlField.text.toString().trim()
            if (text.isNotEmpty()) web.loadUrl(normalize(text))
            true
        }
        bar.addView(
            urlField,
            LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) }
        )

        val reload = iconButton("⟳", "Reload")
        reload.setOnClickListener { web.reload() }
        bar.addView(reload)
        root.addView(bar)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.progressTintList = android.content.res.ColorStateList.valueOf(
            ThemeManager.accentColor()
        )
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))

        web = WebView(this)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = DESKTOP_UA
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url != null) {
                    urlField.setText(url)
                    Favicons.put(self, url, favicon)
                    updateInstallBar(url)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (url != null) {
                    urlField.setText(url)
                    updateInstallBar(url)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean {
                val target = request.url.toString()
                if (target.startsWith("http")) return false
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.INVISIBLE
            }
        }
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- install bar, shown whenever the address holds an extension id
        installBar = LinearLayout(this)
        installBar.orientation = LinearLayout.HORIZONTAL
        installBar.gravity = Gravity.CENTER_VERTICAL
        installBar.setPadding(dp(12), dp(8), dp(8), dp(10))
        installBar.setBackgroundColor(ThemeManager.elevated())
        installBar.visibility = View.GONE

        installLabel = TextView(this)
        installLabel.textSize = 12f
        installLabel.maxLines = 2
        installLabel.setTextColor(ThemeManager.text())
        installBar.addView(
            installLabel,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val install = TextView(this)
        install.text = "Install"
        install.textSize = 13f
        install.gravity = Gravity.CENTER
        install.setPadding(dp(18), dp(9), dp(18), dp(9))
        install.setTextColor(ThemeManager.INK)
        install.background = Ui.rounded(
            ThemeManager.accentColor(),
            dp(12).toFloat()
        )
        install.setOnClickListener { installCurrent() }
        installBar.addView(install)
        root.addView(installBar)

        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (self::web.isInitialized && web.canGoBack()) {
                    web.goBack()
                } else {
                    finish()
                }
            }
        })

        web.loadUrl(intent.getStringExtra(EXTRA_URL) ?: HOME)
    }

    private fun installCurrent() {
        val id = pendingId
        if (id.isNullOrBlank()) {
            Ui.toast(this, "Open an extension page first")
            return
        }
        Ui.toast(this, "Downloading from the Chrome Web Store…")
        Thread {
            val result = CrxInstaller.installFromStore(this, id)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { info ->
                    com.omni.browser.data.ChangeBus.extensionsChanged()
                    val extra = if (info.unsupported.isEmpty()) "" else
                        "\nLimited here: " + info.unsupported.joinToString(", ")
                    Ui.toast(this, "Installed ${info.name} ${info.version}$extra")
                    installBar.visibility = View.GONE
                }.onFailure { error ->
                    Ui.toast(this, "Install failed: ${error.message ?: "unknown error"}")
                }
            }
        }.start()
    }

    private fun updateInstallBar(url: String) {
        val id = CrxInstaller.extensionId(url)
        val isDetail = id != null && url.contains("/detail/")
        if (!isDetail) {
            pendingId = null
            installBar.visibility = View.GONE
            return
        }
        pendingId = id
        installLabel.text = "Extension " + id + "\nInstall it into Omni"
        installBar.visibility = View.VISIBLE
    }

    private fun normalize(text: String): String {
        if (text.startsWith("http://") || text.startsWith("https://")) return text
        if (text.contains(' ')) {
            return "https://chromewebstore.google.com/search/" +
                android.net.Uri.encode(text)
        }
        return "https://" + text
    }

    private fun iconButton(glyph: String, description: String): TextView {
        val view = TextView(this)
        view.text = glyph
        view.textSize = 16f
        view.gravity = Gravity.CENTER
        view.contentDescription = description
        view.setTextColor(ThemeManager.text())
        view.setPadding(dp(9), 0, dp(9), 0)
        view.layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        return view
    }

    private fun dp(value: Int): Int = Ui.dp(this, value.toFloat())

    override fun onDestroy() {
        try {
            (web.parent as? ViewGroup)?.removeView(web)
            web.stopLoading()
            web.destroy()
        } catch (t: Throwable) {
            // the WebView was already gone
        }
        super.onDestroy()
    }
}
