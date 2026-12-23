package com.omni.browser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.omni.browser.util.Avatars
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Quick page preview shown in a bottom sheet. It can be swiped away, expanded
 * to a real tab, or the link can be copied.
 */
class PreviewSheet(
    private val activity: Activity,
    private val url: String,
    private val onOpenTab: (String) -> Unit
) {

    private val dialog = BottomSheetDialog(activity)
    private val web = WebView(activity)

    @SuppressLint("SetJavaScriptEnabled")
    fun show() {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()

        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        Ui.roundPanel(
            root,
            activity,
            fill = if (ThemeManager.isNight()) 0xFF14171E.toInt() else Color.WHITE
        )

        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(14), dp(10), dp(8), dp(8))

        val favicon = android.widget.ImageView(activity)
        favicon.setImageDrawable(Avatars.of(activity, Avatars.hostLabel(url), 26))
        header.addView(favicon, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })

        val title = TextView(activity)
        title.text = Avatars.hostLabel(url)
        title.textSize = 13f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(if (ThemeManager.isNight()) Color.WHITE else 0xFF1B1D22.toInt())
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val open = TextView(activity)
        open.text = "Open tab"
        open.textSize = 12f
        open.setPadding(dp(10), dp(6), dp(10), dp(6))
        open.setTextColor(ThemeManager.accentColor())
        open.setOnClickListener {
            dialog.dismiss()
            onOpenTab(url)
        }
        header.addView(open)

        val copy = TextView(activity)
        copy.text = "Copy"
        copy.textSize = 12f
        copy.setPadding(dp(10), dp(6), dp(10), dp(6))
        copy.setTextColor(ThemeManager.accentColor())
        copy.setOnClickListener {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("link", url))
            Ui.toast(activity, "Link copied")
        }
        header.addView(copy)
        root.addView(header)

        val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
        progress.max = 100
        progress.progressTintList = android.content.res.ColorStateList.valueOf(ThemeManager.accentColor())
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)))

        val container = FrameLayout(activity)
        container.setBackgroundColor(Color.WHITE)
        web.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        web.setBackgroundColor(Color.WHITE)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadWithOverviewMode = true
        web.settings.useWideViewPort = true
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.GONE
                if (!view.title.isNullOrBlank()) title.text = view.title
            }
        }
        web.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }
        }
        web.loadUrl(url)
        container.addView(web)
        root.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        dialog.setContentView(root)
        dialog.behavior.peekHeight = (activity.resources.displayMetrics.heightPixels * 0.66f).toInt()
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnDismissListener {
            try {
                (web.parent as? ViewGroup)?.removeView(web)
                web.stopLoading()
                web.destroy()
            } catch (t: Throwable) {
                // ignore
            }
        }
        dialog.show()
    }
}
