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
import android.view.animation.DecelerateInterpolator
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
import com.omni.browser.util.FolderDrawable
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Chrome style tab strip in two rows.
 *
 *  - row one: the tab groups, then the tabs that are in no group. Tapping a group
 *    jumps back to the tab that was visible in it, exactly like Chrome remembers the
 *    active tab per group. A tab outside every group is a tab here, not behind a
 *    pseudo group chip (9.0).
 *  - row two: the tabs of the active group, each with its favicon and a ×. When the
 *    reader is on a tab outside every group, the row says where those tabs are.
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

    // 14.0: a press that holds this long lifts a tab (any tab); a lifted tab dragged this far
    // out of the strip opens the tab menu instead of a reorder
    private val LIFT_DELAY_MS = 380L
    // 15.0: holding still this long opens the tab menu for any tab, the current one included.
    // The timer does not wait for a release, and any sideways movement cancels it.
    private val MENU_DELAY_MS = 650L
    private val OUT_OF_STRIP_DP = 44f

    private var dragTabId: String? = null
    private var dragChip: View? = null
    // 9.0: the row the dragged tab lives in (row one for a tab outside every group)
    private var dragRow: ViewGroup? = null
    private var dropIndex = -1
    // 8.0: a tab drag is a Chrome-style reorder: the neighbours slide aside as the tab
    // passes them, and the tab settles into its slot before the order is saved.
    private var dragOrigin = -1
    private var dropping = false
    private val slid = HashMap<View, Float>()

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

    /** 23.0: the tab that was on screen last time, so a new one is scrolled into view once. */
    private var lastActiveId: String? = null

    fun refresh() {
        // 5.0: updateChrome() calls refresh() on almost every page event; rebuilding
        // the rows mid-drag was what made tabs "get stuck" and undraggable.
        if (dragTabId != null || dragGroupId != null) return
        // 23.0: a rebuild must not jump the strips back to the start
        val keepTabX = tabScroll.scrollX
        val keepGroupX = groupScroll.scrollX
        val activeId = TabsRepository.activeTabId
        val followActive = activeId != lastActiveId
        lastActiveId = activeId
        dragTabId = null
        dragChip = null
        dragRow = null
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
            plus.background = Ui.newShape(0f).apply {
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
        // 9.0: a tab outside every group sits in the first row, after the groups, as a
        // tab of its own (it used to hide behind one pseudo group chip, in row two)
        TabsRepository.ungroupedTabs().forEach { tab ->
            groupRow.addView(tabChip(tab.id, tab.title, tab.url))
        }

        if (activeGroupId.isEmpty()) {
            // no group is open, so row two has nothing of its own to show
            tabRow.addView(hintText("Tabs outside a group are in the top row"))
        } else {
            val tabs = TabsRepository.tabsIn(activeGroupId)
            tabs.forEach { tab -> tabRow.addView(tabChip(tab.id, tab.title, tab.url)) }
            if (tabs.isEmpty()) tabRow.addView(hintText("No tabs here yet"))
        }

        // laid out after this pass: the active tab slides into view, otherwise the strips stay put
        post {
            if (followActive) {
                groupRow.findViewWithTag<View>("tab:$activeId")?.let { chip ->
                    groupScroll.smoothScrollTo((chip.left - dp(12f)).coerceAtLeast(0), 0)
                }
                tabRow.findViewWithTag<View>("tab:$activeId")?.let { chip ->
                    tabScroll.smoothScrollTo((chip.left - dp(12f)).coerceAtLeast(0), 0)
                }
                if (activeGroupId.isNotEmpty()) {
                    groupRow.findViewWithTag<View>("group:$activeGroupId")?.let { chip ->
                        groupScroll.smoothScrollTo((chip.left - dp(12f)).coerceAtLeast(0), 0)
                    }
                }
            } else {
                groupScroll.scrollTo(keepGroupX, 0)
                tabScroll.scrollTo(keepTabX, 0)
            }
        }
    }

    private fun hintText(message: String): View {
        val hint = TextView(context)
        hint.text = message
        hint.textSize = 11f
        hint.maxLines = 1
        hint.setTextColor(mutedText())
        hint.setPadding(dp(10f), 0, dp(10f), 0)
        return hint
    }

    // ----------------------------------------------------------- group chips

    private fun groupChip(group: TabGroup, active: Boolean): View {
        val chip = LinearLayout(context)
        chip.orientation = HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(10f), dp(3f), dp(9f), 0)
        chip.tag = "group:" + group.id
        // 14.0: a tab group is a folder of a file explorer: a tab on its top-left
        val tint = if (group.color == Color.WHITE || group.color == 0) accent() else group.color
        chip.background = FolderDrawable(
            fill = if (active) neon(tint, 30) else ThemeManager.elevated(),
            stroke = if (active) tint else neon(accent(), 45),
            strokePx = dp(1f).coerceAtLeast(1).toFloat(),
            density = density
        )
        chip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(28f)).apply {
            marginEnd = dp(4f)
        }

        val name = TextView(context)
        // 14.0: an unnamed group shows its tab count instead of a name
        name.text = TabsRepository.labelOf(group)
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

        if (group.name.isNotBlank()) {
            val count = TextView(context)
            count.text = " " + TabsRepository.tabsIn(group.id).size
            count.textSize = 10.5f
            count.setTextColor(if (active) group.color else mutedText())
            chip.addView(count)
        }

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

    private fun groupPlusButton(): View {
        val add = TextView(context)
        add.text = "＋"
        add.textSize = 13f
        add.gravity = Gravity.CENTER
        add.setTextColor(accent())
        add.background = Ui.newShape(0f).apply {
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
        // 14.0: a tab is a square: no rounded corners (the Cyberpunk cut corners are removed too)
        chip.background = if (active) {
            Ui.newShape(0f).apply {
                setColor(ThemeManager.elevated())
                setStroke(dp(1.5f).coerceAtLeast(1), accent())
            }
        } else {
            Ui.newShape(0f).apply {
                setColor(ThemeManager.alpha(ThemeManager.text(), 6))
                setStroke(dp(1f).coerceAtLeast(1), neon(accent(), 18))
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
            else -> Ui.hostOf(url).ifBlank { url }
        }
        chip.contentDescription = label.text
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
            close.contentDescription = "Close tab"
            close.setOnClickListener { onCloseTab?.invoke(tabId) }
            chip.addView(close, LayoutParams(dp(30f), dp(28f)))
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
            // lifted: the press held long enough to take the tab (any tab, not only the current one)
            private var lifted = false
            // travelled: the lifted tab was moved sideways, so it is a reorder, not a menu
            private var travelled = false
            // handedOff: the tab was dragged out of the strip, and the tab menu owns this touch
            private var handedOff = false
            private var startScroll = 0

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

            private val liftRunnable = Runnable {
                lifted = true
                travelled = false
                dragTabId = tabId
                dragChip = chip
                dragRow = chip.parent as? ViewGroup
                dragOrigin = tabIndex(tabId)
                dropIndex = dragOrigin
                startScroll = scrollOf(chip)?.scrollX ?: 0
                chip.alpha = 0.92f
                chip.scaleX = 1.03f
                chip.scaleY = 1.03f
                chip.elevation = dp(8f).toFloat()
                try {
                    // the row must not scroll away from a lifted tab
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

            // 15.0: the tab menu opens while the finger is still down, for any tab
            private var menuFired = false
            private val menuRunnable = Runnable {
                if (handedOff || menuFired) return@Runnable
                menuFired = true
                if (lifted) {
                    lifted = false
                    cancelDrag(chip)
                }
                try {
                    chip.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                } catch (t: Throwable) {
                    // haptics are optional
                }
                onLongPressTab?.invoke(tabId)
            }

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        // the last drop is still settling: wait for it, do not fight it
                        if (dropping) return true
                        downX = event.rawX
                        downY = event.rawY
                        downAt = System.currentTimeMillis()
                        lifted = false
                        travelled = false
                        handedOff = false
                        menuFired = false
                        // 16.0: the current tab only drags on hold; any other tab only opens its menu on hold
                        if (tabId == TabsRepository.activeTabId) {
                            chip.postDelayed(liftRunnable, LIFT_DELAY_MS)
                        } else {
                            chip.postDelayed(menuRunnable, MENU_DELAY_MS)
                        }
                        // the gesture is ours until it ends: the timer and the moves stay with us
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (handedOff) return true
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (!lifted) {
                            // moved before the lift: a scroll or a slip, not a drag
                            if (Math.abs(dx) > dp(10f) || Math.abs(dy) > dp(10f)) {
                                chip.removeCallbacks(liftRunnable)
                                chip.removeCallbacks(menuRunnable)
                            }
                            return true
                        }
                        if (Math.abs(dy) > dp(OUT_OF_STRIP_DP)) {
                            // dragged out of the strip: the touch is handed over and ends here.
                            // 17.0: the current tab only drags, so it never opens its menu this way.
                            handedOff = true
                            lifted = false
                            chip.removeCallbacks(menuRunnable)
                            menuFired = true
                            cancelDrag(chip)
                            if (tabId != TabsRepository.activeTabId) onLongPressTab?.invoke(tabId)
                            return true
                        }
                        if (Math.abs(dx) > dp(4f)) {
                            travelled = true
                            chip.removeCallbacks(menuRunnable)
                        }
                        // the finger's movement, plus whatever the row scrolled under it,
                        // so the tab stays exactly under the finger while the row auto-scrolls
                        chip.translationX = dx + ((scrollOf(chip)?.scrollX ?: 0) - startScroll)
                        autoScroll(chip, event.rawX)
                        updateDropIndex(chip)
                        slideNeighbours(chip)
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        chip.removeCallbacks(liftRunnable)
                        chip.removeCallbacks(menuRunnable)
                        when {
                            handedOff -> handedOff = false
                            lifted -> {
                                lifted = false
                                if (travelled) {
                                    settleDrop(chip, tabId)
                                } else {
                                    // held and let go in place: the menu has its own timer
                                    cancelDrag(chip)
                                }
                            }
                            dropping -> {
                                // the end of a drag that is still settling: not a tap
                            }
                            else -> {
                                // a plain tap still selects the tab
                                val quick = System.currentTimeMillis() - downAt < LIFT_DELAY_MS
                                val still = Math.abs(event.rawX - downX) <= dp(10f) &&
                                    Math.abs(event.rawY - downY) <= dp(10f)
                                reset(chip)
                                if (quick && still) chip.performClick()
                            }
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        chip.removeCallbacks(liftRunnable)
                        chip.removeCallbacks(menuRunnable)
                        if (lifted) {
                            lifted = false
                            cancelDrag(chip)
                        } else {
                            reset(chip)
                        }
                        handedOff = false
                        return true
                    }
                }
                return false
            }
        })
    }

    /** The horizontal scroll view that holds the chip's row. */
    private fun scrollOf(chip: View): HorizontalScrollView? =
        (chip.parent as? ViewGroup)?.parent as? HorizontalScrollView

    /** The row keeps scrolling while the finger drags near either edge. */
    private fun autoScroll(chip: View, rawX: Float) {
        val scroll = scrollOf(chip) ?: return
        val location = IntArray(2)
        scroll.getLocationOnScreen(location)
        val left = location[0].toFloat()
        val right = left + scroll.width
        val edge = dp(56f)
        val step = when {
            rawX < left + edge -> -((left + edge - rawX) / 2f)
            rawX > right - edge -> ((rawX - (right - edge)) / 2f)
            else -> 0f
        }
        if (step != 0f) scroll.scrollBy(step.toInt(), 0)
    }

    /** The tab chips of one row, in order. Group chips never take part in a tab drag. */
    private fun tabChipsIn(row: ViewGroup?): List<View> {
        if (row == null) return emptyList()
        val result = ArrayList<View>()
        for (index in 0 until row.childCount) {
            val child = row.getChildAt(index)
            val tag = child.tag as? String ?: continue
            if (tag.startsWith("tab:")) result.add(child)
        }
        return result
    }

    /** The tab chips of the row being dragged. */
    private fun tabChips(): List<View> = tabChipsIn(dragRow)

    private fun tabIndex(tabId: String): Int {
        val chips = tabChips()
        for (index in chips.indices) {
            if (chips[index].tag == "tab:$tabId") return index
        }
        return -1
    }

    /** The distance from one tab slot to the next (tab width plus its margin). */
    private fun slotPitch(chips: List<View>, dragged: View): Int {
        if (chips.size >= 2) return Math.abs(chips[1].left - chips[0].left)
        return dragged.width
    }

    /**
     * Where the dragged tab would land: the number of *other* tabs whose centre is
     * before the dragged tab's centre. Layout positions are used, not screen
     * positions, so the tabs that are already sliding do not feed back into it.
     */
    private fun updateDropIndex(dragged: View) {
        val chips = tabChips()
        if (chips.isEmpty()) return
        val draggedCentre = dragged.left + dragged.translationX + dragged.width / 2f
        var before = 0
        for (other in chips) {
            if (other === dragged) continue
            val centre = other.left + other.width / 2f
            if (centre < draggedCentre) before++
        }
        dropIndex = before
    }

    /** Neighbours slide one slot to make room for the dragged tab, like Chrome's tab strip. */
    private fun slideNeighbours(dragged: View) {
        val chips = tabChips()
        val origin = dragOrigin
        val target = dropIndex
        if (origin < 0 || target < 0) return
        val pitch = slotPitch(chips, dragged).toFloat()
        for (index in chips.indices) {
            val other = chips[index]
            if (other === dragged) continue
            val want = when {
                target > origin && index > origin && index <= target -> -pitch
                target < origin && index >= target && index < origin -> pitch
                else -> 0f
            }
            val current = slid[other] ?: 0f
            if (current != want) {
                slid[other] = want
                other.animate().cancel()
                other.animate().translationX(want).setDuration(160L).start()
            }
        }
    }

    /** The tab glides into the slot it will take, then the new order is saved. */
    private fun settleDrop(chip: View, tabId: String) {
        val chips = tabChips()
        val origin = dragOrigin
        val target = if (dropIndex >= 0) dropIndex else origin
        val destination = chips.getOrNull(target)?.left ?: chip.left
        val delta = (destination - chip.left).toFloat()
        dropping = true
        chip.animate().cancel()
        chip.animate()
            .translationX(delta)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                chip.elevation = 0f
                dropping = false
                dragTabId = null
                dragChip = null
                dragRow = null
                dragOrigin = -1
                dropIndex = -1
                slid.clear()
                if (target >= 0 && target != origin) {
                    TabsRepository.moveTabInGroup(tabId, target)
                }
                refresh()
                onTabMoved?.invoke()
            }
            .start()
    }

    /** Puts every tab back where it was, with the same glide. */
    private fun cancelDrag(chip: View) {
        dropping = true
        for ((other, _) in slid) {
            other.animate().cancel()
            other.animate().translationX(0f).setDuration(160L).start()
        }
        chip.animate().cancel()
        chip.animate()
            .translationX(0f)
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(160L)
            .withEndAction {
                chip.elevation = 0f
                dropping = false
                dragTabId = null
                dragChip = null
                dragRow = null
                dragOrigin = -1
                dropIndex = -1
                slid.clear()
                refresh()
            }
            .start()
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
        add.background = Ui.newShape(0f).apply {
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

    private fun rounded(color: Int, radius: Int): GradientDrawable = Ui.newShape(0f).apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
