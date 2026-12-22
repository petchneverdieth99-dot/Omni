package com.omni.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabGroup
import com.omni.browser.data.TabsRepository
import com.omni.browser.util.Favicons

/**
 * Chrome style tab strip: group chips + the tabs of the active group + the
 * new-tab button on the right.
 *
 * Every tab chip shows the real site favicon, and a chip can be dragged left or
 * right: press and hold for ~500 ms, then move the finger. The drop position is
 * saved with [TabsRepository.moveTabInGroup] so the order survives a restart.
 */
class TabStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    var onSelectTab: ((String) -> Unit)? = null
    var onCloseTab: ((String) -> Unit)? = null
    var onSelectGroup: ((String) -> Unit)? = null
    var onToggleCollapse: ((String) -> Unit)? = null
    var onNewTab: (() -> Unit)? = null
    var onLongPressTab: ((String) -> Unit)? = null
    var onTabMoved: (() -> Unit)? = null

    private val collapsedGroups = HashSet<String>()
    private var night = false
    private val density = resources.displayMetrics.density
    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
    }

    private var dragTabId: String? = null
    private var dragChip: View? = null
    private var dropIndex = -1

    init {
        isHorizontalScrollBarEnabled = false
        isFillViewport = false
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    private fun dp(value: Float): Int = (value * density + 0.5f).toInt()

    fun refresh() {
        dragTabId = null
        dragChip = null
        dropIndex = -1
        row.removeAllViews()
        night = com.omni.browser.util.ThemeManager.isNight()
        TabsRepository.load()
        val activeGroupId = TabsRepository.activeGroupId
        TabsRepository.groups.forEach { group ->
            row.addView(groupChip(group, group.id == activeGroupId))
            if (group.id == activeGroupId && !collapsedGroups.contains(group.id)) {
                TabsRepository.tabsIn(group.id).forEach { tab ->
                    row.addView(tabChip(tab.id, tab.title, tab.url))
                }
            }
        }
        row.addView(newTabButton())
    }

    private fun groupChip(group: TabGroup, active: Boolean): View {
        val chip = LinearLayout(context)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(9f), 0, dp(9f), 0)
        chip.background = rounded(
            if (active) withAlpha(group.color, 60) else withAlpha(if (night) Color.WHITE else Color.BLACK, 22),
            dp(9f)
        )
        chip.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(30f)
        ).apply { marginEnd = dp(4f) }

        val dot = View(context)
        dot.background = rounded(group.color, dp(4f))
        chip.addView(dot, LinearLayout.LayoutParams(dp(7f), dp(7f)).apply { marginEnd = dp(6f) })

        val name = TextView(context)
        name.text = group.name
        name.textSize = 12f
        name.maxLines = 1
        name.setTextColor(if (active) group.color else mutedText())
        name.setTypeface(name.typeface, Typeface.BOLD)
        chip.addView(name)

        val count = TextView(context)
        val tabCount = TabsRepository.tabsIn(group.id).size
        count.text = " $tabCount"
        count.textSize = 11f
        count.setTextColor(if (active) group.color else mutedText())
        chip.addView(count)

        if (group.locked) {
            val lock = TextView(context)
            lock.text = " 🔒"
            lock.textSize = 10f
            chip.addView(lock)
        }

        chip.setOnClickListener {
            if (active) {
                if (collapsedGroups.contains(group.id)) collapsedGroups.remove(group.id)
                else collapsedGroups.add(group.id)
                refresh()
                onToggleCollapse?.invoke(group.id)
            } else {
                collapsedGroups.remove(group.id)
                refresh()
                onSelectGroup?.invoke(group.id)
            }
        }
        return chip
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun tabChip(tabId: String, title: String, url: String): View {
        val chip = LinearLayout(context)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(8f), 0, dp(2f), 0)
        chip.tag = "tab:$tabId"
        val active = tabId == TabsRepository.activeTabId
        chip.background = rounded(
            if (active) (if (night) 0xFF2C3442.toInt() else Color.WHITE)
            else withAlpha(if (night) Color.WHITE else Color.BLACK, 22),
            dp(9f)
        )
        chip.layoutParams = LinearLayout.LayoutParams(dp(152f), dp(30f)).apply { marginEnd = dp(4f) }

        val icon = ImageView(context)
        icon.setImageDrawable(Favicons.drawable(context, url, 14))
        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
        chip.addView(icon, LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginEnd = dp(6f) })

        val label = TextView(context)
        val text = when {
            SearchEngine.isHomeUrl(url) -> "New tab"
            title.isNotBlank() -> title
            else -> url
        }
        label.text = text
        label.textSize = 11.5f
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.setTextColor(if (active) (if (night) Color.WHITE else Color.BLACK) else mutedText())
        if (active) label.setTypeface(label.typeface, Typeface.BOLD)
        chip.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val close = TextView(context)
        close.text = "×"
        close.textSize = 16f
        close.gravity = Gravity.CENTER
        close.setTextColor(if (active) (if (night) Color.WHITE else Color.BLACK) else mutedText())
        close.setPadding(dp(6f), 0, dp(6f), 0)
        close.setOnClickListener { onCloseTab?.invoke(tabId) }
        chip.addView(close, LinearLayout.LayoutParams(dp(24f), dp(26f)))

        chip.setOnClickListener { onSelectTab?.invoke(tabId) }
        attachDrag(chip, tabId)
        return chip
    }

    // ------------------------------------------------------------ drag & drop

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(chip: View, tabId: String) {
        chip.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var dragging = false
            private val startDrag = Runnable {
                dragging = true
                dragTabId = tabId
                dragChip = chip
                dropIndex = tabIndex(tabId)
                chip.alpha = 0.85f
                chip.scaleX = 1.08f
                chip.scaleY = 1.08f
                chip.elevation = dp(8f).toFloat()
                try {
                    chip.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                } catch (t: Throwable) {
                    // haptics are optional
                }
            }

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        dragging = false
                        chip.postDelayed(startDrag, 500L)
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!dragging) {
                            if (Math.abs(event.rawX - downX) > dp(12f) ||
                                Math.abs(event.rawY - downY) > dp(12f)
                            ) {
                                chip.removeCallbacks(startDrag)
                            }
                        } else {
                            chip.translationX = event.rawX - downX
                            updateDropIndex(chip.translationX + chip.width / 2f + chip.left)
                            return true
                        }
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        chip.removeCallbacks(startDrag)
                        if (dragging) {
                            dragging = false
                            val target = if (dropIndex >= 0) dropIndex else tabIndex(tabId)
                            TabsRepository.moveTabInGroup(tabId, target)
                            refresh()
                            onTabMoved?.invoke()
                            return true
                        }
                    }
                }
                return false
            }
        })
    }

    private fun tabChips(): List<View> {
        val result = ArrayList<View>()
        for (index in 0 until row.childCount) {
            val child = row.getChildAt(index)
            val tag = child.tag as? String ?: continue
            if (tag.startsWith("tab:")) result.add(child)
        }
        return result
    }

    private fun tabIndex(tabId: String): Int {
        val chips = tabChips()
        for (index in chips.indices) {
            if (chips[index].tag == "tab:$tabId") return index
        }
        return -1
    }

    private fun updateDropIndex(x: Float) {
        val chips = tabChips()
        if (chips.isEmpty()) return
        var index = chips.size - 1
        for (i in chips.indices) {
            val center = chips[i].left + chips[i].width / 2f
            if (x < center) {
                index = i
                break
            }
        }
        dropIndex = index
    }

    private fun newTabButton(): View {
        val add = TextView(context)
        add.text = "+"
        add.textSize = 18f
        add.gravity = Gravity.CENTER
        add.setTextColor(mutedText())
        add.background = rounded(withAlpha(if (night) Color.WHITE else Color.BLACK, 22), dp(9f))
        add.layoutParams = LinearLayout.LayoutParams(dp(32f), dp(30f))
        add.setOnClickListener { onNewTab?.invoke() }
        return add
    }

    private fun mutedText(): Int = if (night) 0xFFC9CFDA.toInt() else 0xFF444A55.toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
