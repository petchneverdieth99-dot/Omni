package com.omni.browser.util

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Ui {

    val GROUP_COLORS = listOf(
        0xFF3D5AFE.toInt(),
        0xFF00BFA5.toInt(),
        0xFF43A047.toInt(),
        0xFFF9A825.toInt(),
        0xFFFB8C00.toInt(),
        0xFFE53935.toInt(),
        0xFFD81B60.toInt(),
        0xFF8E24AA.toInt(),
        0xFF546E7A.toInt()
    )

    val GROUP_COLOR_NAMES = listOf(
        "Indigo", "Teal", "Green", "Amber", "Orange", "Red", "Pink", "Purple", "Slate"
    )

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun colorName(color: Int): String {
        val index = GROUP_COLORS.indexOf(color)
        return if (index >= 0) GROUP_COLOR_NAMES[index] else "Custom"
    }

    fun readableOn(color: Int): Int {
        val lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
        return if (lum > 0.6) Color.BLACK else Color.WHITE
    }

    fun toast(context: Context, message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun confirm(
        context: Context,
        title: String,
        message: String,
        positive: String = "OK",
        negative: String = "Cancel",
        onConfirm: () -> Unit
    ) {
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(negative, null)
            .setPositiveButton(positive) { _, _ -> onConfirm() }
            .show()
    }

    fun input(
        context: Context,
        title: String,
        initial: String = "",
        hint: String = "",
        multiline: Boolean = false,
        onOk: (String) -> Unit
    ) {
        val input = EditText(context)
        input.setText(initial)
        input.hint = hint
        if (multiline) {
            input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            input.minLines = 3
        }
        val wrapper = FrameLayout(context)
        val pad = dp(context, 20f)
        wrapper.setPadding(pad, dp(context, 8f), pad, 0)
        wrapper.addView(input)
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("OK") { _, _ -> onOk(input.text.toString()) }
            .show()
    }

    fun pickColor(context: Context, current: Int, onPick: (Int) -> Unit) {
        val names = GROUP_COLOR_NAMES.toTypedArray()
        val checked = GROUP_COLORS.indexOf(current).coerceAtLeast(0)
        MaterialAlertDialogBuilder(context)
            .setTitle("Group colour")
            .setSingleChoiceItems(names, checked) { dialog, which ->
                onPick(GROUP_COLORS[which])
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun whenText(timestamp: Long): String {
        if (timestamp <= 0L) return "never"
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        return when {
            diff < 60_000L -> "just now"
            diff < 3_600_000L -> "${diff / 60_000L} min ago"
            diff < 86_400_000L -> "${diff / 3_600_000L} h ago"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L} d ago"
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun shortUrl(url: String): String {
        val cleaned = url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        return if (cleaned.length > 60) cleaned.substring(0, 57) + "…" else cleaned
    }

    fun hostOf(url: String): String = try {
        android.net.Uri.parse(url).host ?: ""
    } catch (t: Throwable) {
        ""
    }

    fun sectionTitle(context: Context, text: String): android.widget.TextView {
        val tv = android.widget.TextView(context)
        tv.text = text
        tv.setTextAppearance(R.style.TextAppearance_Omni_SectionTitle)
        tv.setPadding(dp(context, 20f), dp(context, 18f), dp(context, 20f), dp(context, 6f))
        return tv
    }

    fun divider(context: Context): View {
        val v = View(context)
        v.setBackgroundColor(ContextCompat.getColor(context, R.color.omni_divider))
        v.layoutParams = android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, 1f)
        )
        return v
    }
}
