package com.omni.browser.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Chrome's long-press menu, rebuilt for Omni (6.1).
 *
 * The shape is what Chrome for Android shows: a bottom sheet, a drag handle, a
 * header with the site icon and the thing you pressed, then icon rows grouped by
 * what they do ("Open", "Copy & share", ...). One row per action, one tap per row,
 * and a ✕ in the corner for people who do not want to swipe.
 *
 * It replaces the plain `setItems` dialog that 5.0 and 6.0 used.
 */
object ChromeMenuSheet {

    data class Row(
        val glyph: String,
        val label: String,
        val subtitle: String? = null,
        val onTap: () -> Unit
    )

    data class Section(val title: String, val rows: List<Row>)

    fun show(
        activity: Activity,
        headerTitle: String,
        headerSubtitle: String,
        iconUrl: String?,
        sections: List<Section>
    ) {
        if (sections.isEmpty()) return
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(ThemeManager.panel())
        root.setPadding(0, 0, 0, dp(activity, 10))

        // ---- drag handle
        val handle = View(activity)
        handle.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 60))
        val handleParams = LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 4))
        handleParams.gravity = Gravity.CENTER_HORIZONTAL
        handleParams.topMargin = dp(activity, 8)
        root.addView(handle, handleParams)

        // ---- header: site icon, what was pressed, where it points
        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(activity, 16), dp(activity, 10), dp(activity, 6), dp(activity, 8))

        val icon = ImageView(activity)
        icon.setImageDrawable(
            if (iconUrl.isNullOrBlank()) {
                Avatars.of(activity, headerTitle, 20)
            } else {
                Favicons.drawable(activity, iconUrl, 20)
            }
        )
        header.addView(icon, LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20)).apply {
            marginEnd = dp(activity, 12)
        })

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        val title = Ui.label(activity, headerTitle, 14f, ThemeManager.text(), bold = true)
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(title)
        if (headerSubtitle.isNotBlank()) {
            val subtitle = Ui.label(activity, headerSubtitle, 11f, ThemeManager.muted())
            subtitle.maxLines = 1
            subtitle.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            texts.addView(subtitle)
        }
        header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val close = TextView(activity)
        close.text = "✕"
        close.textSize = 14f
        close.gravity = Gravity.CENTER
        close.setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6))
        close.setTextColor(ThemeManager.muted())
        close.contentDescription = "Close the menu"
        close.setOnClickListener { dialog.dismiss() }
        header.addView(close)
        root.addView(header)

        val divider = View(activity)
        divider.setBackgroundColor(ThemeManager.alpha(ThemeManager.muted(), 40))
        root.addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))

        // ---- rows
        val scroll = ScrollView(activity)
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        scroll.addView(column)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        sections.forEach { section ->
            val label = Ui.label(activity, section.title.uppercase(), 10.5f, ThemeManager.muted(), bold = true)
            label.setPadding(dp(activity, 18), dp(activity, 12), dp(activity, 18), dp(activity, 2))
            label.typeface = ThemeManager.headingTypeface()
            try {
                label.letterSpacing = 0.08f
            } catch (t: Throwable) {
                // cosmetic
            }
            column.addView(label)
            section.rows.forEach { row ->
                column.addView(rowView(activity, row) { dialog.dismiss() })
            }
        }

        dialog.setContentView(root)
        dialog.behavior.peekHeight = (activity.resources.displayMetrics.heightPixels * 0.62f).toInt()
        dialog.show()
    }

    private fun rowView(activity: Activity, row: Row, beforeTap: () -> Unit): View {
        val line = LinearLayout(activity)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 18), dp(activity, 8))
        line.isClickable = true
        // Chrome's rows flash under the finger, so the ripple needs real content.
        val ripple = android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(ThemeManager.alpha(ThemeManager.accentColor(), 34)),
            android.graphics.drawable.ColorDrawable(Color.TRANSPARENT),
            null
        )
        line.background = ripple

        val tile = TextView(activity)
        tile.text = row.glyph
        tile.textSize = 15f
        tile.gravity = Gravity.CENTER
        tile.setTextColor(ThemeManager.accentColor())
        tile.background = Ui.rounded(
            ThemeManager.alpha(ThemeManager.accentColor(), 16),
            dp(activity, 10).toFloat()
        )
        line.addView(tile, LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 34)).apply {
            marginEnd = dp(activity, 14)
        })

        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        column.addView(Ui.label(activity, row.label, 13.5f, ThemeManager.text()))
        val subtitleText = row.subtitle
        if (!subtitleText.isNullOrBlank()) {
            val sub = Ui.label(activity, subtitleText, 10.5f, ThemeManager.muted())
            sub.maxLines = 1
            sub.ellipsize = android.text.TextUtils.TruncateAt.END
            column.addView(sub)
        }
        line.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        line.setOnClickListener {
            beforeTap()
            try {
                row.onTap()
            } catch (t: Throwable) {
                android.util.Log.e("OmniMenu", "menu action failed", t)
            }
        }
        return line
    }

    private fun dp(activity: Activity, value: Int): Int = Ui.dp(activity, value.toFloat())
}
