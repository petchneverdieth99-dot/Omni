package com.omni.browser.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * 14.0: the panel that names a new tab group and picks its colour.
 *
 * An empty name is allowed: the group then shows its tab count, and the count updates as
 * tabs are added or removed. [onDone] gets the trimmed name (possibly empty) and the colour.
 */
object GroupPanel {

    fun show(
        activity: Activity,
        title: String,
        initialName: String,
        initialColor: Int,
        action: String,
        onDone: (name: String, color: Int) -> Unit
    ) {
        val pad = Ui.dp(activity, 20f)
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(pad, Ui.dp(activity, 8f), pad, 0)

        val name = EditText(activity)
        name.setText(initialName)
        name.hint = "Group name (optional)"
        name.isSingleLine = true
        name.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        name.setTextColor(ThemeManager.text())
        name.setHintTextColor(ThemeManager.muted())
        column.addView(name)

        val note = TextView(activity)
        note.text = "Leave the name empty and the group shows its tab count."
        note.textSize = 11f
        note.setTextColor(ThemeManager.muted())
        note.setPadding(0, Ui.dp(activity, 6f), 0, Ui.dp(activity, 12f))
        column.addView(note)

        val label = TextView(activity)
        label.text = "Colour"
        label.textSize = 12f
        label.setTextColor(ThemeManager.muted())
        column.addView(label)

        var chosen = initialColor
        val swatches = LinearLayout(activity)
        swatches.orientation = LinearLayout.HORIZONTAL
        swatches.gravity = Gravity.CENTER_VERTICAL
        val dots = ArrayList<View>()
        fun paint() {
            dots.forEachIndexed { index, dot ->
                dot.background = swatch(Ui.GROUP_COLORS[index], Ui.GROUP_COLORS[index] == chosen, activity)
            }
        }
        Ui.GROUP_COLORS.forEach { color ->
            val dot = View(activity)
            val size = Ui.dp(activity, 30f)
            val margin = Ui.dp(activity, 5f)
            dot.setOnClickListener {
                chosen = color
                paint()
            }
            swatches.addView(dot, LinearLayout.LayoutParams(size, size).apply {
                setMargins(margin, margin, margin, margin)
            })
            dots.add(dot)
        }
        paint()
        val scroll = HorizontalScrollView(activity)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.addView(swatches)
        column.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(activity, 6f) })

        val wrapper = FrameLayout(activity)
        wrapper.addView(column)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(action) { _, _ -> onDone(name.text.toString().trim(), chosen) }
            .show()
        // the keyboard opens only on the user's own tap in the name field, never on open
        dialog.window?.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        )
    }

    private fun swatch(color: Int, selected: Boolean, activity: Activity): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (selected) {
                setStroke(Ui.dp(activity, 3f), ThemeManager.text())
            }
        }
}
