package com.omni.browser.util

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared UI helpers, kept consistent across every screen. */
object Ui {

    val GROUP_COLORS = listOf(
        0xFF3D5AFE.toInt(),
        0xFF00BFA5.toInt(),
        0xFFF57C00.toInt(),
        0xFF8E24AA.toInt(),
        0xFFE53935.toInt(),
        0xFF43A047.toInt(),
        0xFF00ACC1.toInt(),
        0xFF546E7A.toInt()
    )

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    /**
     * 30.3: starts an activity for a link or a share; when no app can take it, says so instead of
     * crashing. Returns true when the activity was started.
     */
    fun startSafely(context: Context, intent: android.content.Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (t: Throwable) {
        toast(context, "No app can open this")
        false
    }

    fun toast(context: Context, message: String) {
        try {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            // A toast must never crash a screen.
        }
    }

    fun confirm(activity: Activity, title: String, message: String, positive: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(positive) { _, _ -> onYes() }
            .show()
    }

    fun input(
        activity: Activity,
        title: String,
        initial: String,
        hint: String,
        onOk: (String) -> Unit
    ) {
        val input = EditText(activity)
        input.setText(initial)
        input.hint = hint
        input.isSingleLine = true
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        val wrapper = FrameLayout(activity)
        val pad = dp(activity, 20f)
        wrapper.setPadding(pad, dp(activity, 6f), pad, 0)
        wrapper.addView(input)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("OK") { _, _ -> onOk(input.text.toString().trim()) }
            .show()
        // the keyboard opens only on the user's own tap in the field, never on open
        dialog.window?.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        )
    }

    fun pickColor(activity: Activity, initial: Int, onPick: (Int) -> Unit) {
        val names = GROUP_COLORS.map { colorName(it) }.toTypedArray()
        val checked = GROUP_COLORS.indexOf(initial).coerceAtLeast(0)
        MaterialAlertDialogBuilder(activity)
            .setTitle("Group colour")
            .setSingleChoiceItems(names, checked) { dialog, which ->
                dialog.dismiss()
                onPick(GROUP_COLORS[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun colorName(color: Int): String = when (color) {
        0xFF3D5AFE.toInt() -> "Indigo"
        0xFF00BFA5.toInt() -> "Teal"
        0xFFF57C00.toInt() -> "Orange"
        0xFF8E24AA.toInt() -> "Violet"
        0xFFE53935.toInt() -> "Red"
        0xFF43A047.toInt() -> "Green"
        0xFF00ACC1.toInt() -> "Cyan"
        0xFF546E7A.toInt() -> "Slate"
        else -> String.format("#%06X", 0xFFFFFF and color)
    }

    fun whenText(timestamp: Long): String {
        if (timestamp <= 0L) return "never"
        return try {
            SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(timestamp))
        } catch (t: Throwable) {
            "unknown"
        }
    }

    fun hostOf(url: String): String {
        if (url.isBlank()) return ""
        return try {
            val parsed = Uri.parse(url)
            val host = parsed.host ?: ""
            host.removePrefix("www.")
        } catch (t: Throwable) {
            ""
        }
    }

    fun shortUrl(url: String): String {
        if (url.isBlank()) return ""
        val host = hostOf(url)
        if (host.isEmpty()) return url.take(80)
        return host
    }

    /**
     * 12.0: the shape every panel and button is drawn with. In the Cyberpunk theme the corners
     * are cut at 45 degrees ([ChamferShape]); otherwise they are rounded as before.
     */
    fun newShape(radius: Float): GradientDrawable =
        if (ThemeManager.cyberpunk()) ChamferShape(radius) else GradientDrawable().apply { cornerRadius = radius }

    fun rounded(color: Int, radius: Float): GradientDrawable = newShape(radius).apply {
        setColor(color)
    }

    fun roundedStroke(fill: Int, stroke: Int, width: Float, radius: Float): GradientDrawable =
        newShape(radius).apply {
            setColor(fill)
            setStroke(width.toInt().coerceAtLeast(1), stroke)
        }

    /**
     * 7.1: a rectangle with per-corner radii, in dp, clockwise from the top-left.
     *
     * Used for the tab shape (rounded top, nearly square bottom) and for the
     * folder silhouette in the tab switcher.
     */
    fun shaped(
        fill: Int,
        stroke: Int,
        width: Float,
        topLeft: Float,
        topRight: Float,
        bottomRight: Float,
        bottomLeft: Float
    ): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        if (stroke != 0) setStroke(width.toInt().coerceAtLeast(1), stroke)
        cornerRadii = floatArrayOf(
            topLeft, topLeft, topRight, topRight,
            bottomRight, bottomRight, bottomLeft, bottomLeft
        )
    }

    /** The one radius every panel in Omni uses. */
    const val PANEL_RADIUS = 22f

    /**
     * 7.4: a panel — a sidebar, a sheet, a floating bar — is a card with round
     * corners on all four sides, never a rectangle that touches the edge.
     */
    fun panelShape(
        context: Context,
        top: Float = PANEL_RADIUS,
        bottom: Float = PANEL_RADIUS,
        fill: Int = ThemeManager.panel()
    ): GradientDrawable {
        val t = dp(context, top).toFloat()
        val b = dp(context, bottom).toFloat()
        // 12.0: in the Cyberpunk theme a panel is cut at its corners, not rounded
        if (ThemeManager.cyberpunk()) return newShape(maxOf(t, b)).apply { setColor(fill) }
        return shaped(fill, 0, 0f, t, t, b, b)
    }

    /** Applies [panelShape] to a whole panel and clips its content to the corners. */
    fun roundPanel(
        view: View,
        context: Context,
        top: Float = PANEL_RADIUS,
        bottom: Float = PANEL_RADIUS,
        fill: Int = ThemeManager.panel()
    ) {
        view.background = panelShape(context, top, bottom, fill)
        view.clipToOutline = true
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun label(context: Context, text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(withAlpha(Color.GRAY, 60))
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1f))
    }

    fun sectionHeader(context: Context, title: String): TextView =
        label(context, title, 12f, withAlpha(Color.GRAY, 220), bold = true).apply {
            letterSpacing = 0.08f
            setPadding(0, dp(context, 14f), 0, dp(context, 6f))
        }

    fun row(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(context, 14f), dp(context, 10f), dp(context, 14f), dp(context, 10f))
    }
}
