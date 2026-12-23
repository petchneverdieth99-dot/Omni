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
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabGroup
import com.omni.browser.data.TabsRepository
import com.omni.browser.util.Favicons
import com.omni.browser.util.ThemeManager

/**
 * Chrome style tab strip in two rows.
 *
 *  - row one: the tab groups. Tapping a group jumps back to the tab that was
 *    visible in it, exactly like Chrome remembers the active tab per group.
 *  - row two: the tabs of the active group, each with its favicon and a ×.
 *
 * Long press (500 ms) starts a drag. Dragging a tab scrolls the row
 * automatically at the edges, so a tab can be carried as far as the finger goes
 * without lifting it, and dropping it saves the new order.
 */
class TabStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    var onSelectTab: ((String) -> Unit)? = null
    var onCloseTab: ((String) -> Unit)? = null
    var onSelectGroup: ((String) -> Unit)? = null
    var onToggleCollapse: ((String) -> Unit)? = null
    var onNewTab: (() -> Unit)? = null
    var onLongPressTab: ((String) -> Unit)? = null
    var onTabMoved: (() -> Unit)? = null
    var onGroupMoved: (() -> Unit)? = null

    private var night = false
    private val density = resources.displayMetrics.density

    /**
     * 7.4: the first row is groups on the left and the new-tab button pinned on the
     * right — opposite the groups, always in the same place, never scrolled away.
     */
    private val topRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private var newTab: View? = null

    private val groupScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFillViewport = false
    }
    private val groupRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6f), 0, dp(6f), 0)
    }
    private val tabScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFillViewport = false
    }
    private val tabRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6f), 0, dp(6f), 0)
    }

    private var dragTabId: String? = null
    private var dragChip: View? = null
    private var dropIndex = -1

    private var dragGroupId: String? = null
    private var dragGroupChip: View? = null
    private var groupDropIndex = -1

    init {
        orientation = VERTICAL
        val plus = newTabButton()
        newTab = plus
        // a long press on the pinned ＋ makes a new *group*: the group row keeps its
        // chips only, so there is exactly one ＋ on the top bar.
        plus.setOnLongClickListener {
            onToggleCollapse?.invoke("new-group")
            true
        }
        topRow.addView(
            groupScroll,
            LayoutParams(0, dp(34f), 1f)
        )
        topRow.addView(
            plus,
            LayoutParams(dp(36f), dp(30f)).apply {
                marginStart = dp(2f)
                marginEnd = dp(4f)
            }
        )
        addView(
            topRow,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(34f))
        )
        addView(
            tabScroll,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(34f))
        )
        groupScroll.addView(
            groupRow,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        tabScroll.addView(
            tabRow,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
    }

    private fun dp(value: Float): Int = (value * density + 0.5f).toInt()

    fun refresh() {
        // 5.0: updateChrome() calls refresh() on almost every page event; rebuilding
        // the rows mid-drag was what made tabs "get stuck" and undraggable.
        if (dragTabId != null || dragGroupId != null) return
        dragTabId = null
        dragChip = null
        dropIndex = -1
        dragGroupId = null
        dragGroupChip = null
        groupDropIndex = -1
        groupRow.removeAllViews()
        tabRow.removeAllViews()
        night = com.omni.browser.util.ThemeManager.isNight()
        // the pinned ＋ lives outside the scrolling rows, so it is re-styled here
        (newTab as? TextView)?.let { plus ->
            plus.setTextColor(accent())
            plus.background = GradientDrawable().apply {
                setColor(ThemeManager.elevated())
                setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 45))
                cornerRadius = dp(9f).toFloat()
            }
        }
        TabsRepository.load()
        val activeGroupId = TabsRepository.activeGroupId

        TabsRepository.groups.forEach { group ->
            groupRow.addView(groupChip(group, group.id == activeGroupId))
        }
        // the ungrouped tabs get their own pseudo group chip so they stay reachable
        val ungrouped = TabsRepository.ungroupedTabs()
        if (ungrouped.isNotEmpty()) {
            groupRow.addView(looseGroupChip(activeGroupId.isEmpty(), ungrouped.size))
        }

        TabsRepository.tabsIn(activeGroupId).forEach { tab ->
            tabRow.addView(tabChip(tab.id, tab.title, tab.url))
        }
        if (TabsRepository.tabsIn(activeGroupId).isEmpty()) {
            val empty = TextView(context)
            empty.text = "No tabs here yet"
            empty.textSize = 11f
            empty.setTextColor(mutedText())
            empty.setPadding(dp(10f), 0, dp(10f), 0)
            tabRow.addView(empty)
        }
    }

    // ----------------------------------------------------------- group chips

    private fun groupChip(group: TabGroup, active: Boolean): View {
        val chip = LinearLayout(context)
        chip.orientation = HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(9f), 0, dp(9f), 0)
        chip.tag = "group:" + group.id
        chip.background = if (active) {
            GradientDrawable().apply {
                setColor(neon(group.color, 26))
                setStroke(dp(1f).coerceAtLeast(1),
                    if (group.color == Color.WHITE || group.color == 0) accent() else group.color)
                cornerRadius = dp(9f).toFloat()
            }
        } else {
            GradientDrawable().apply {
                setColor(ThemeManager.elevated())
                setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 30))
                cornerRadius = dp(9f).toFloat()
            }
        }
        chip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(28f)).apply {
            marginEnd = dp(4f)
        }

        val dot = View(context)
        dot.background = rounded(group.color, dp(4f))
        chip.addView(dot, LayoutParams(dp(7f), dp(7f)).apply { marginEnd = dp(6f) })

        val name = TextView(context)
        name.text = group.name
        name.textSize = 11f
        name.maxLines = 1
        name.setTextColor(if (active) group.color else mutedText())
        name.setTypeface(ThemeManager.headingTypeface(), Typeface.BOLD)
        try {
            name.letterSpacing = 0.04f
        } catch (t: Throwable) {
            // cosmetic only
        }
        chip.addView(name)

        val count = TextView(context)
        count.text = " " + TabsRepository.tabsIn(group.id).size
        count.textSize = 10.5f
        count.setTextColor(if (active) group.color else mutedText())
        chip.addView(count)

        if (group.locked) {
            val lock = TextView(context)
            lock.text = " 🔒"
            lock.textSize = 9f
            chip.addView(lock)
        }

        chip.setOnClickListener { onSelectGroup?.invoke(group.id) }
        attachGroupDrag(chip, group.id)
        return chip
    }

    private fun looseGroupChip(active: Boolean, size: Int): View {
        val chip = LinearLayout(context)
        chip.orientation = HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(9f), 0, dp(9f), 0)
        chip.background = GradientDrawable().apply {
            setColor(if (active) neon(accent(), 26) else ThemeManager.elevated())
            setStroke(dp(1f).coerceAtLeast(1), neon(accent(), if (active) 100 else 30))
            cornerRadius = dp(9f).toFloat()
        }
        chip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(28f)).apply {
            marginEnd = dp(4f)
        }
        val name = TextView(context)
        name.text = "TABS"
        name.textSize = 10.5f
        name.typeface = ThemeManager.headingTypeface()
        name.setTextColor(if (active) accent() else mutedText())
        chip.addView(name)
        val count = TextView(context)
        count.text = " $size"
        count.textSize = 10.5f
        count.setTextColor(mutedText())
        chip.addView(count)
        chip.setOnClickListener { onSelectGroup?.invoke("") }
        return chip
    }

    private fun groupPlusButton(): View {
        val add = TextView(context)
        add.text = "＋"
        add.textSize = 13f
        add.gravity = Gravity.CENTER
        add.setTextColor(accent())
        add.background = GradientDrawable().apply {
            setColor(ThemeManager.elevated())
            setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 45))
            cornerRadius = dp(9f).toFloat()
        }
        add.layoutParams = LayoutParams(dp(28f), dp(28f))
        add.setOnClickListener { onToggleCollapse?.invoke("new-group") }
        return add
    }

    // ------------------------------------------------------------- tab chips

    @SuppressLint("ClickableViewAccessibility")
    private fun tabChip(tabId: String, title: String, url: String): View {
        val chip = LinearLayout(context)
        chip.orientation = HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(8f), 0, dp(2f), 0)
        chip.tag = "tab:$tabId"
        val active = tabId == TabsRepository.activeTabId
        val pinned = TabsRepository.tab(tabId)?.pinned == true
        chip.background = if (active) {
            GradientDrawable().apply {
                setColor(ThemeManager.elevated())
                setStroke(dp(1.5f).coerceAtLeast(1), accent())
                cornerRadius = dp(9f).toFloat()
            }
        } else {
            GradientDrawable().apply {
                setColor(ThemeManager.alpha(ThemeManager.text(), 6))
                setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 18))
                cornerRadius = dp(9f).toFloat()
            }
        }
        chip.layoutParams = LayoutParams(dp(152f), dp(28f)).apply { marginEnd = dp(4f) }

        val icon = ImageView(context)
        icon.setImageDrawable(Favicons.drawable(context, url, 13))
        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
        chip.addView(icon, LayoutParams(dp(13f), dp(13f)).apply { marginEnd = dp(6f) })

        // 7.0: a pinned tab wears a pin and loses its ✕, like Chrome's pin.
        if (pinned) {
            val pin = TextView(context)
            pin.text = "📌"
            pin.textSize = 8f
            pin.gravity = Gravity.CENTER
            chip.addView(pin, LayoutParams(dp(12f), dp(12f)).apply { marginEnd = dp(3f) })
        }

        val label = TextView(context)
        label.text = when {
            SearchEngine.isHomeUrl(url) -> "New tab"
            title.isNotBlank() -> title
            else -> url
        }
        label.textSize = 11f
        label.maxLines = 1
        label.ellipsize = android.text.TextUtils.TruncateAt.END
        label.setTextColor(if (active) ThemeManager.text() else mutedText())
        if (active) label.setTypeface(label.typeface, Typeface.BOLD)
        chip.addView(label, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        if (!pinned) {
            val close = TextView(context)
            close.text = "×"
            close.textSize = 15f
            close.gravity = Gravity.CENTER
            close.setTextColor(if (active) accent() else mutedText())
            close.setPadding(dp(6f), 0, dp(6f), 0)
            close.setOnClickListener { onCloseTab?.invoke(tabId) }
            chip.addView(close, LayoutParams(dp(24f), dp(24f)))
        } else {
            // padding so the pin sits where the ✕ used to
            chip.setPadding(dp(8f), 0, dp(10f), 0)
        }

        chip.setOnClickListener { onSelectTab?.invoke(tabId) }
        attachTabDrag(chip, tabId)
        return chip
    }

    // ------------------------------------------------------------- drag: tabs

    @SuppressLint("ClickableViewAccessibility")
    private fun attachTabDrag(chip: View, tabId: String) {
        chip.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var downAt = 0L
            private var dragging = false

            private fun reset(chip: View) {
                chip.alpha = 1f
                chip.scaleX = 1f
                chip.scaleY = 1f
                chip.translationX = 0f
                chip.elevation = 0f
                try {
                    (chip.parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(false)
                } catch (t: Throwable) {
                    // ignore
                }
            }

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
                    (chip.parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                } catch (t: Throwable) {
                    // ignore
                }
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
                        downAt = System.currentTimeMillis()
                        dragging = false
                        chip.postDelayed(startDrag, 420L)
                        // the gesture is ours now: without this the chip never sees
                        // the moves that follow and the long press timer is orphaned
                        return true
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
                            autoScroll(event.rawX)
                            updateDropIndex(event.rawX)
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        chip.removeCallbacks(startDrag)
                        if (dragging) {
                            dragging = false
                            dragTabId = null
                            dragChip = null
                            val target = if (dropIndex >= 0) dropIndex else tabIndex(tabId)
                            reset(chip)
                            TabsRepository.moveTabInGroup(tabId, target)
                            refresh()
                            onTabMoved?.invoke()
                        } else {
                            // a plain tap still selects the tab
                            val quick = System.currentTimeMillis() - downAt < 420L
                            val still = Math.abs(event.rawX - downX) <= dp(12f) &&
                                Math.abs(event.rawY - downY) <= dp(12f)
                            reset(chip)
                            if (quick && still) chip.performClick()
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        chip.removeCallbacks(startDrag)
                        if (dragging) {
                            dragging = false
                            dragTabId = null
                            dragChip = null
                        }
                        reset(chip)
                        return true
                    }
                }
                return false
            }
        })
    }

    /** The row keeps scrolling while the finger drags near either edge. */
    private fun autoScroll(rawX: Float) {
        val location = IntArray(2)
        tabScroll.getLocationOnScreen(location)
        val left = location[0].toFloat()
        val right = left + tabScroll.width
        val edge = dp(56f)
        val step = when {
            rawX < left + edge -> -((left + edge - rawX) / 2f)
            rawX > right - edge -> ((rawX - (right - edge)) / 2f)
            else -> 0f
        }
        if (step != 0f) tabScroll.scrollBy(step.toInt(), 0)
    }

    private fun tabChips(): List<View> {
        val result = ArrayList<View>()
        for (index in 0 until tabRow.childCount) {
            val child = tabRow.getChildAt(index)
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

    private fun updateDropIndex(rawX: Float) {
        val chips = tabChips()
        if (chips.isEmpty()) return
        val location = IntArray(2)
        var index = chips.size - 1
        for (i in chips.indices) {
            chips[i].getLocationOnScreen(location)
            val center = location[0] + chips[i].width / 2f
            if (rawX < center) {
                index = i
                break
            }
        }
        dropIndex = index
    }

    // ------------------------------------------------------------ drag: groups

    @SuppressLint("ClickableViewAccessibility")
    private fun attachGroupDrag(chip: View, groupId: String) {
        chip.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downAt = 0L
            private var dragging = false

            private fun reset(chip: View) {
                chip.alpha = 1f
                chip.scaleX = 1f
                chip.scaleY = 1f
                chip.translationX = 0f
                try {
                    (chip.parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(false)
                } catch (t: Throwable) {
                    // ignore
                }
            }

            private val startDrag = Runnable {
                dragging = true
                dragGroupId = groupId
                dragGroupChip = chip
                groupDropIndex = groupIndex(groupId)
                chip.alpha = 0.85f
                chip.scaleX = 1.08f
                chip.scaleY = 1.08f
                try {
                    (chip.parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                } catch (t: Throwable) {
                    // ignore
                }
                try {
                    chip.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                } catch (t: Throwable) {
                    // ignore
                }
            }

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downAt = System.currentTimeMillis()
                        dragging = false
                        chip.postDelayed(startDrag, 420L)
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!dragging) {
                            if (Math.abs(event.rawX - downX) > dp(12f)) chip.removeCallbacks(startDrag)
                        } else {
                            chip.translationX = event.rawX - downX
                            updateGroupDropIndex(event.rawX)
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        chip.removeCallbacks(startDrag)
                        if (dragging) {
                            dragging = false
                            dragGroupId = null
                            dragGroupChip = null
                            val target = if (groupDropIndex >= 0) groupDropIndex else groupIndex(groupId)
                            reset(chip)
                            TabsRepository.moveGroup(groupId, target)
                            refresh()
                            onGroupMoved?.invoke()
                        } else {
                            val quick = System.currentTimeMillis() - downAt < 420L
                            val still = Math.abs(event.rawX - downX) <= dp(12f)
                            reset(chip)
                            if (quick && still) chip.performClick()
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        chip.removeCallbacks(startDrag)
                        if (dragging) {
                            dragging = false
                            dragGroupId = null
                            dragGroupChip = null
                        }
                        reset(chip)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun groupChips(): List<View> {
        val result = ArrayList<View>()
        for (index in 0 until groupRow.childCount) {
            val child = groupRow.getChildAt(index)
            val tag = child.tag as? String ?: continue
            if (tag.startsWith("group:")) result.add(child)
        }
        return result
    }

    private fun groupIndex(groupId: String): Int {
        val chips = groupChips()
        for (index in chips.indices) {
            if (chips[index].tag == "group:$groupId") return index
        }
        return -1
    }

    private fun updateGroupDropIndex(rawX: Float) {
        val chips = groupChips()
        if (chips.isEmpty()) return
        val location = IntArray(2)
        var index = chips.size - 1
        for (i in chips.indices) {
            chips[i].getLocationOnScreen(location)
            val center = location[0] + chips[i].width / 2f
            if (rawX < center) {
                index = i
                break
            }
        }
        groupDropIndex = index
    }

    // ------------------------------------------------------------- decorations

    private fun newTabButton(): View {
        val add = TextView(context)
        add.text = "+"
        add.textSize = 17f
        add.gravity = Gravity.CENTER
        add.setTextColor(accent())
        add.background = GradientDrawable().apply {
            setColor(ThemeManager.elevated())
            setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 45))
            cornerRadius = dp(9f).toFloat()
        }
        add.layoutParams = LayoutParams(dp(36f), dp(30f))
        add.contentDescription = "New tab · hold for a new folder"
        add.setOnClickListener { onNewTab?.invoke() }
        return add
    }

    private fun mutedText(): Int = ThemeManager.muted()

    private fun accent(): Int = ThemeManager.accentColor()

    private fun neon(colour: Int, percent: Int): Int = ThemeManager.alpha(colour, percent)

    private fun rounded(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
