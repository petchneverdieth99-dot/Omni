package com.omni.browser.ui

import android.view.MenuItem
import android.view.Menu
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.omni.browser.BaseActivity
import com.omni.browser.R
import com.omni.browser.data.BrowserTab
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.ClosedTabsRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabGroup
import com.omni.browser.data.TabsRepository
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.Thumbnails
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Tabs & groups, four columns wide (Chrome's card style).
 *
 * Root view: one card per group plus one card per tab that lives outside a group,
 * so a plain tab looks exactly like a tab and no group is forced on it. A group
 * card opens that group in the same four column grid, where its tabs can be
 * rearranged by dragging.
 *
 * Drag and drop: a tab dropped on a group card joins it, a tab dropped on another
 * loose tab creates a new group with both, a group dropped on a group merges them.
 */
// 14.0: a switcher card is a square (height = width)
private const val PHONE_RATIO = 1.0f

/** 16.0: the switcher grid is two cards across (tabs and groups alike). */
private const val SWITCHER_COLUMNS = 2

class TabsActivity : BaseActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var adapter: SwitcherAdapter

    private var insideGroupId = ""

    private var dragFrom: Row? = null
    private var dragTo: Row? = null
    private var dragHelper: ItemTouchHelper? = null

    private data class Row(
        val type: Int,
        val group: TabGroup?,
        val tab: BrowserTab?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TabsRepository.load()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(background())

        toolbar = MaterialToolbar(this)
        root.addView(
            toolbar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56f))
        )
        setSupportActionBar(toolbar)
        // 15.0: no X in the top bar; the ⋮ on the right is the only control there
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        // 16.0: the ⋮ is at the left of the top bar and holds New tab and New tab group
        toolbar.navigationIcon = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_more_vert)
            ?.mutate()
            ?.also { it.setTint(ThemeManager.text()) }
        toolbar.setNavigationContentDescription("New tab or tab group")
        toolbar.setNavigationOnClickListener { showSwitcherMenu() }

        empty = TextView(this)
        empty.text = "No tabs yet.\nOpen a page and it will appear here."
        empty.gravity = Gravity.CENTER
        empty.textSize = 13f
        empty.setTextColor(muted())
        empty.visibility = View.GONE
        root.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        list = RecyclerView(this)
        list.layoutManager = GridLayoutManager(this, switcherColumns())
        list.setPadding(Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 12f))
        list.clipToPadding = false
        adapter = SwitcherAdapter()
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        attachDrag()
        reload()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSupportNavigateUp(): Boolean {
        if (insideGroupId.isNotEmpty()) {
            insideGroupId = ""
            reload()
            return true
        }
        finish()
        return true
    }

    // ------------------------------------------------------------------ data

    private fun reload() {
        TabsRepository.load()
        // 38.0: one pass over the tabs per reload. Each folder card and each count reads from this map,
        // instead of scanning the whole tab list again.
        val byGroup = TabsRepository.tabs.groupBy { it.groupId }
        adapter.membersByGroup = byGroup
        val loose = byGroup[""].orEmpty()
        val rows = ArrayList<Row>()
        if (insideGroupId.isEmpty()) {
            TabsRepository.groups.forEach { group -> rows.add(Row(TYPE_GROUP, group, null)) }
            loose.forEach { tab -> rows.add(Row(TYPE_TAB, null, tab)) }
            // a file explorer: folders first, then the files that live outside one
            toolbar.title = "TABS & GROUPS"
            toolbar.subtitle = TabsRepository.groups.size.toString() + " folders · " +
                loose.size.toString() + " tabs outside folders"
        } else {
            val group = TabsRepository.group(insideGroupId)
            val inside = byGroup[insideGroupId].orEmpty()
            inside.forEach { tab -> rows.add(Row(TYPE_TAB, group, tab)) }
            toolbar.title = "📁 " + (group?.let { TabsRepository.labelOf(it) } ?: "Group").uppercase()
            toolbar.subtitle = inside.size.toString() +
                " tabs in this folder · drag a tab to another cell"
        }
        adapter.rows = rows
        adapter.notifyDataSetChanged()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        invalidateOptionsMenu()
    }

    /** 16.0: a drag only combines things after it has hovered still over the target this long. */
    private val fuseHoverMs = 1500L
    private val dwellTickMs = 100L

    // the row that has been hovered long enough to combine with, and the hover in progress
    private var fuseTarget: Row? = null
    private var hoverKey: String? = null
    private var hoverSince = 0L
    private var dragReordered = false
    private var dwellHolder: RecyclerView.ViewHolder? = null

    private val dwellTick = object : Runnable {
        override fun run() {
            val holder = dwellHolder ?: return
            updateHover(holder)
            list.postDelayed(this, dwellTickMs)
        }
    }

    private fun attachDrag() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                return makeMovementFlags(
                    ItemTouchHelper.UP or ItemTouchHelper.DOWN or
                        ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
                    0
                )
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                val from = adapter.rows.getOrNull(fromPos) ?: return false
                val to = adapter.rows.getOrNull(toPos) ?: return false
                if (from === to || fromPos == toPos) return false
                if (from.type == TYPE_ADD || to.type == TYPE_ADD) return false
                // passing over a card reorders it; only a still hover combines (see canDropOver)
                dragReordered = true
                val mutable = adapter.rows.toMutableList()
                val moved = mutable.removeAt(fromPos)
                mutable.add(toPos, moved)
                adapter.rows = mutable
                adapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun canDropOver(
                recyclerView: RecyclerView,
                current: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = adapter.rows.getOrNull(current.bindingAdapterPosition)
                val to = adapter.rows.getOrNull(target.bindingAdapterPosition)
                // 16.0: centred over a card it would combine with, the dragged card waits there
                // (it does not swap places); hovering the hover time combines them.
                if (from != null && to != null && fusesWith(from, to) &&
                    centreInside(current.itemView, target.itemView)
                ) {
                    return false
                }
                return super.canDropOver(recyclerView, current, target)
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun isLongPressDragEnabled(): Boolean = true

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    dragFrom = adapter.rows.getOrNull(viewHolder.bindingAdapterPosition)
                    dragTo = null
                    dragReordered = false
                    fuseTarget = null
                    hoverKey = null
                    dwellHolder = viewHolder
                    list.removeCallbacks(dwellTick)
                    list.postDelayed(dwellTick, dwellTickMs)
                }
            }

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                list.removeCallbacks(dwellTick)
                dwellHolder = null
                applyDrop()
            }
        })
        helper.attachToRecyclerView(list)
        dragHelper = helper
    }

    /** 16.0: true when the centre of [dragged] is inside [target] (both in list coordinates). */
    private fun centreInside(dragged: View, target: View): Boolean {
        val cx = dragged.left + dragged.translationX + dragged.width / 2f
        val cy = dragged.top + dragged.translationY + dragged.height / 2f
        return cx >= target.left && cx <= target.right && cy >= target.top && cy <= target.bottom
    }

    /** 16.0: which row the dragged card's centre rests on, and for how long. */
    private fun updateHover(holder: RecyclerView.ViewHolder) {
        val from = dragFrom ?: return
        val view = holder.itemView
        var under: Row? = null
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i)
            if (child === view) continue
            if (centreInside(view, child)) {
                under = adapter.rows.getOrNull(list.getChildViewHolder(child).bindingAdapterPosition)
                break
            }
        }
        val key = under?.let { rowKey(it) }
        if (under == null || key == null || !fusesWith(from, under)) {
            hoverKey = null
            fuseTarget = null
            return
        }
        if (key != hoverKey) {
            hoverKey = key
            hoverSince = System.currentTimeMillis()
            fuseTarget = null
            return
        }
        if (fuseTarget == null && System.currentTimeMillis() - hoverSince >= fuseHoverMs) {
            fuseTarget = under
            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun rowKey(row: Row): String? = when (row.type) {
        TYPE_GROUP -> row.group?.let { "g:" + it.id }
        TYPE_TAB -> row.tab?.let { "t:" + it.id }
        else -> null
    }

    /**
     * 16.0: the drags that combine things: a folder onto a folder, a tab onto a folder, a tab onto a
     * tab that is loose or in another folder. Anything else only reorders.
     */
    private fun fusesWith(from: Row, to: Row): Boolean = when (from.type) {
        TYPE_GROUP -> to.type == TYPE_GROUP && from.group?.id != to.group?.id
        TYPE_TAB -> when (to.type) {
            TYPE_GROUP -> to.group?.id != from.group?.id
            TYPE_TAB -> to.tab?.id != from.tab?.id && (from.group == null || to.group?.id != from.group.id)
            else -> false
        }
        else -> false
    }

    private fun applyDrop() {
        val from = dragFrom
        val reordered = dragReordered
        val fuse = fuseTarget
        dragFrom = null
        dragTo = null
        dragReordered = false
        fuseTarget = null
        hoverKey = null
        if (from == null) return

        if (fuse != null && fusesWith(from, fuse)) {
            combine(from, fuse)
        } else if (reordered) {
            writeReorder(from)
        }
        ChangeBus.tabsChanged()
        list.post { reload() }
    }

    /** 16.0: the order a drag left behind is written: folders among folders, tabs within their folder. */
    private fun writeReorder(from: Row) {
        if (from.type == TYPE_GROUP) {
            val group = from.group ?: return
            val index = adapter.rows.filter { it.type == TYPE_GROUP }
                .indexOfFirst { it.group?.id == group.id }
            if (index >= 0) TabsRepository.moveGroup(group.id, index)
            return
        }
        if (from.type == TYPE_TAB) {
            val groupId = from.group?.id ?: ""
            val desired = adapter.rows
                .filter { it.type == TYPE_TAB && (it.group?.id ?: "") == groupId }
                .mapNotNull { it.tab?.id }
            if (desired.size < 2) return
            val movedOk = if (groupId.isEmpty()) {
                TabsRepository.reorderLooseTabs(desired)
            } else {
                TabsRepository.reorderGroup(groupId, desired)
            }
            val position = desired.indexOf(from.tab?.id ?: "") + 1
            if (movedOk) {
                Ui.toast(
                    this,
                    "Moved to position " + position + " in “" +
                        (from.group?.let { TabsRepository.labelOf(it) } ?: "this list") + "”"
                )
            }
        }
    }

    /** 16.0: the combine a hover asked for. */
    private fun combine(from: Row, to: Row) {
        val tab = from.tab
        val targetTab = to.tab
        val targetGroup = to.group
        when {
            // folder onto folder: merge
            from.type == TYPE_GROUP && to.type == TYPE_GROUP && from.group != null && targetGroup != null -> {
                val error = TabsRepository.mergeGroups(from.group.id, targetGroup.id)
                if (error != null) Ui.toast(this, error)
                else Ui.toast(this, "Merged into “${TabsRepository.labelOf(targetGroup)}”")
            }
            // tab onto folder: join it
            tab != null && to.type == TYPE_GROUP && targetGroup != null -> {
                if (tab.groupId != targetGroup.id) {
                    val error = TabsRepository.moveTab(tab.id, targetGroup.id)
                    if (error != null) Ui.toast(this, error)
                    else Ui.toast(this, "Moved to “${TabsRepository.labelOf(targetGroup)}”")
                }
            }
            // tab onto another tab (loose, or in another folder): a new folder with both
            tab != null && targetTab != null -> {
                GroupPanel.show(
                    this,
                    "New tab group",
                    "",
                    Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size],
                    "Create"
                ) { name, color ->
                    val created = TabsRepository.createGroup(name, color)
                    TabsRepository.moveTab(tab.id, created.id)
                    TabsRepository.moveTab(targetTab.id, created.id)
                    TabsRepository.selectTab(tab.id)
                    ChangeBus.tabsChanged()
                    reload()
                    Ui.toast(this, "Created folder “${TabsRepository.labelOf(created)}”")
                }
            }
        }
    }

    // --------------------------------------------------------------- actions

    /** The "＋ Add new tab" tile: a fresh start-page tab in the current folder. */
    private fun addTabFromTile(groupId: String) {
        val target = when {
            groupId.isNotEmpty() -> groupId
            else -> TabsRepository.activeGroupId.ifBlank {
                TabsRepository.ensureDefaultGroup().id
            }
        }
        val tab = TabsRepository.addTab(target, SearchEngine.START_PAGE, "New tab")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        Ui.toast(this, "New tab opened")
        finish()
    }

    private fun openTab(tab: BrowserTab) {
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        finish()
    }

    private fun closeTab(tab: BrowserTab) {
        // 38.0: note where the tab sat, so Undo can put it back in the same place
        val url = tab.url
        val title = tab.title
        val groupId = tab.groupId
        val pinned = tab.pinned
        val siblings = TabsRepository.tabsIn(groupId)
        val afterId = siblings.getOrNull(siblings.indexOfFirst { it.id == tab.id } - 1)?.id ?: ""
        val incognito = TabsRepository.group(groupId)?.incognito == true
        val error = TabsRepository.closeTab(tab.id)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        Thumbnails.drop(tab.id)
        // 38.0: a private tab is never written to the recently-closed list
        val recorded = url.startsWith("http") && !incognito
        if (recorded) {
            ClosedTabsRepository.add(url, title, groupId)
        }
        ChangeBus.tabsChanged()
        reload()
        showUndoClose(url, title, groupId, afterId, pinned, recorded)
    }

    /**
     * 38.0: a closed tab can be brought back for 5 seconds. It returns to its folder, right after the tab
     * it followed, and keeps its pin. Its picture is not kept, so it comes back without one. If the folder
     * is gone, the tab lands in the default folder. A private tab comes back too, but it was never saved.
     */
    private fun showUndoClose(
        url: String,
        title: String,
        groupId: String,
        afterId: String,
        pinned: Boolean,
        recorded: Boolean
    ) {
        val snack = Snackbar.make(list, "Tab closed", 5000)
        snack.setAction("Undo") {
            TabsRepository.putBack(groupId, afterId, url, title, pinned)
            if (recorded) {
                ClosedTabsRepository.entries.firstOrNull { it.url == url && it.groupId == groupId }
                    ?.let { ClosedTabsRepository.remove(it.id) }
            }
            ChangeBus.tabsChanged()
            reload()
        }
        snack.show()
    }

    private fun showSwitcherMenu() {
        val menu = android.widget.PopupMenu(this, toolbar, Gravity.START)
        menu.menu.add(0, 1, 0, "New tab")
        menu.menu.add(0, 2, 1, "New tab group")
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> addLooseTab()
                2 -> createGroupDialog()
            }
            true
        }
        menu.show()
    }

    /** 17.0: inside a folder the top bar's right side has "Exit group": back to the tab switcher. */
    private val menuExitGroup = 1

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, menuExitGroup, 0, "Exit group").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(menuExitGroup)?.isVisible = insideGroupId.isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == menuExitGroup) {
            insideGroupId = ""
            reload()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun addLooseTab() {
        val tab = TabsRepository.addUngroupedTab(SearchEngine.START_PAGE, "New tab")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        finish()
    }

    private fun addTabTo(group: TabGroup) {
        val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        finish()
    }

    /** 14.0: a new group is named and coloured in the panel; an empty name shows the tab count. */
    private fun createGroupDialog() {
        GroupPanel.show(
            this,
            "New tab group",
            "",
            Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size],
            "Create"
        ) { name, color ->
            val group = TabsRepository.createGroup(name, color)
            TabsRepository.selectGroup(group.id)
            ChangeBus.tabsChanged()
            reload()
            Ui.toast(this, "Group “${TabsRepository.labelOf(group)}” created")
        }
    }

    /**
     * 7.4: the folder's ⋮ is the four actions that belong to a folder.
     *
     *   1. add a tab to it, 2. change its colour, 3. change its name, 4. lock it.
     *
     * The rest of the folder's actions (open it, close everything inside, move its
     * tabs out) stay on a long-press of the card, so the menu itself is exactly the
     * four things asked for and nothing else.
     */
    private fun showGroupMenu(group: TabGroup) {
        val options = arrayListOf(
            "＋   Add new tab",
            "🎨   Change folder color",
            "✎   Change folder name",
            if (group.locked) "🔓   Unlock folder" else "🔒   Lock folder",
            "✕   Close folder"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("📁  " + TabsRepository.labelOf(group))
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> addTabTo(group)
                    1 -> Ui.pickColor(this, group.color) { color ->
                        val error = TabsRepository.setGroupColor(group.id, color)
                        if (error != null) {
                            Ui.toast(this, error)
                        } else {
                            ChangeBus.tabsChanged()
                            reload()
                            Ui.toast(this, "“" + group.name + "” is now " + Ui.colorName(color))
                        }
                    }
                    2 -> Ui.input(this, "Change folder name", group.name, "Folder name") { name ->
                        if (name.isBlank()) {
                            Ui.toast(this, "A folder needs a name")
                        } else {
                            val error = TabsRepository.renameGroup(group.id, name)
                            if (error != null) Ui.toast(this, error) else {
                                ChangeBus.tabsChanged()
                                reload()
                            }
                        }
                    }
                    3 -> {
                        val error = TabsRepository.setGroupLocked(group.id, !group.locked)
                        if (error != null) {
                            Ui.toast(this, error)
                        } else {
                            ChangeBus.tabsChanged()
                            reload()
                            Ui.toast(
                                this,
                                if (!group.locked) "“" + group.name + "” is locked"
                                else "“" + group.name + "” is unlocked"
                            )
                        }
                    }
                    else -> closeFolder(group)
                }
            }
            .setNeutralButton("More…") { _, _ -> showGroupMenuFull(group) }
            .show()
    }

    /** Everything a folder can do — long-press a folder card to reach it. */
    private fun showGroupMenuFull(group: TabGroup) {
        val options = arrayListOf(
            "Open folder",
            "Add a tab here",
            "Add a tab outside any folder",
            if (group.locked) "Unlock folder" else "Lock folder",
            "Rename folder",
            "Change folder color",
            "Close every tab in this folder",
            "Close folder"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(TabsRepository.labelOf(group))
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        insideGroupId = group.id
                        reload()
                    }
                    1 -> addTabTo(group)
                    2 -> addLooseTab()
                    3 -> {
                        val error = TabsRepository.setGroupLocked(group.id, !group.locked)
                        if (error != null) Ui.toast(this, error) else reload()
                    }
                    4 -> Ui.input(this, "Rename group", group.name, "Group name") { name ->
                        val error = TabsRepository.renameGroup(group.id, name)
                        if (error != null) Ui.toast(this, error) else reload()
                    }
                    5 -> Ui.pickColor(this, group.color) { color ->
                        val error = TabsRepository.setGroupColor(group.id, color)
                        if (error != null) Ui.toast(this, error) else reload()
                    }
                    7 -> closeFolder(group)
                    else -> Ui.confirm(
                        this,
                        "Close “" + group.name + "”?",
                        "Every tab in this group will be closed.",
                        "Close"
                    ) {
                        val error = TabsRepository.closeAllInGroup(group.id)
                        if (error != null) Ui.toast(this, error)
                        ChangeBus.tabsChanged()
                        reload()
                    }
                }
            }
            .show()
    }

    /** 30.6: closes the whole tab group. Its tabs leave the switcher and go to Recently closed. */
    private fun closeFolder(group: TabGroup) {
        if (group.locked) {
            Ui.toast(this, "Unlock “${TabsRepository.labelOf(group)}” first")
            return
        }
        val name = TabsRepository.labelOf(group)
        val count = TabsRepository.tabsIn(group.id).size
        Ui.confirm(
            this,
            "Close folder “$name”?",
            "Its $count tab(s) will be closed. Pinned tabs in it close too.",
            "Close folder"
        ) {
            val tabs = TabsRepository.tabsIn(group.id)
            val error = TabsRepository.deleteGroup(group.id)
            if (error != null) {
                Ui.toast(this, error)
            } else {
                tabs.forEach { ClosedTabsRepository.add(it.url, it.title, group.id) }
                if (insideGroupId == group.id) insideGroupId = ""
                ChangeBus.tabsChanged()
                reload()
                Ui.toast(this, "Folder “$name” closed")
            }
        }
    }

    private fun showTabMenu(tab: BrowserTab) {
        val groups = TabsRepository.groups
        val options = arrayListOf(
            "Open",
            if (tab.pinned) "Unpin tab" else "Pin tab",
            "Move earlier",
            "Move later",
            "Move out of every folder",
            "Close tab"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(tab.title.ifBlank { Ui.shortUrl(tab.url) })
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> openTab(tab)
                    1 -> {
                        val willPin = !tab.pinned
                        TabsRepository.setPinned(tab.id, willPin)
                        ChangeBus.tabsChanged()
                        reload()
                        Ui.toast(
                            this,
                            if (willPin) "Pinned — keeps running in the background" else "Unpinned"
                        )
                    }
                    2 -> moveTabStep(tab, -1)
                    3 -> moveTabStep(tab, 1)
                    4 -> {
                        // 38.0: goes through the repository, which refuses while the folder is locked
                        val error = TabsRepository.moveTabOutOfGroup(tab.id)
                        ChangeBus.tabsChanged()
                        reload()
                        Ui.toast(this, error ?: "Tab is now outside every folder")
                    }
                    else -> closeTab(tab)
                }
            }
            .setNeutralButton("Move to folder…") { _, _ ->
                if (groups.isEmpty()) {
                    Ui.toast(this, "No folders yet")
                } else {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Move to folder")
                        .setItems(groups.map { it.name }.toTypedArray()) { _, index ->
                            val error = TabsRepository.moveTab(tab.id, groups[index].id)
                            if (error != null) Ui.toast(this, error)
                            ChangeBus.tabsChanged()
                            reload()
                        }
                        .show()
                }
            }
            .show()
    }

    /**
     * 7.2: dragging is the fast way to move a tab; this is the certain way.
     *
     * The tab's whole folder is re-ordered in one write, so the tab strip and this
     * grid always agree afterwards.
     */
    private fun moveTabStep(tab: BrowserTab, delta: Int) {
        val siblings = TabsRepository.tabsIn(tab.groupId)
        val index = siblings.indexOfFirst { it.id == tab.id }
        val target = index + delta
        if (index < 0 || target < 0 || target >= siblings.size) {
            Ui.toast(this, if (delta < 0) "Already first in this folder" else "Already last in this folder")
            return
        }
        val ids = siblings.map { it.id }.toMutableList()
        ids.removeAt(index)
        ids.add(target, tab.id)
        val ok = if (tab.groupId.isEmpty()) {
            TabsRepository.reorderLooseTabs(ids)
        } else {
            TabsRepository.reorderGroup(tab.groupId, ids)
        }
        ChangeBus.tabsChanged()
        reload()
        if (ok) Ui.toast(this, "Moved to position " + (target + 1))
    }

    // ----------------------------------------------------------------- views

    // ------------------------------------------------------------------- cards
    //
    // Chrome's tab switcher is the reference: a rounded card with the screenshot on
    // top, a footer strip with favicon + title underneath, a small ✕ over the
    // picture, and folder cards that show the group colour, the group name and a
    // mosaic of what is inside. 6.1 puts four of those in a row instead of five.

    /**
     * 9.0: four columns on every screen. A card is a quarter of the row, so a tab or a
     * group is half the size of the 8.0 card (two columns) in both directions.
     */
    private fun switcherColumns(): Int = SWITCHER_COLUMNS

    private fun cardHeight(): Int {
        val usable = resources.displayMetrics.widthPixels - Ui.dp(this, 8f)
        val slot = usable / switcherColumns()
        val cardWidth = slot - Ui.dp(this, 4f)
        return (cardWidth * PHONE_RATIO).toInt()
    }
    // 24.0: softer, rounded cards (the Chrome-style card, with its corners softened for a phone)
    private fun tabTopRadius(): Float = Ui.dp(this, 16f).toFloat()
    private fun tabBottomRadius(): Float = Ui.dp(this, 16f).toFloat()
    private fun folderRadius(): Float = Ui.dp(this, 16f).toFloat()

    private fun cardSlot(card: View, height: Int) {
        card.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            height
        ).apply {
            setMargins(
                Ui.dp(this@TabsActivity, 2f), Ui.dp(this@TabsActivity, 2f),
                Ui.dp(this@TabsActivity, 2f), Ui.dp(this@TabsActivity, 2f)
            )
        }
    }

    /**
     * 7.1: the shell both cards share. It carries every view the holders look up,
     * so a tab card and a folder card can never desynchronise.
     *
     * A tab card is the Chrome tab shape: rounded at the top, nearly square at the
     * bottom — a vertical rectangle. A folder card is a folder: a colour flap at
     * the top-left and a body with the contents inside.
     */
    private fun cardShell(folder: Boolean): View {
        val card = FrameLayout(this)
        cardSlot(card, cardHeight())

        val frame = FrameLayout(this)
        frame.tag = "frame"
        frame.background = if (folder) {
            Ui.shaped(
                panel(), divider(), Ui.dp(this, 1f).toFloat(),
                folderRadius(), folderRadius(), folderRadius(), folderRadius()
            )
        } else {
            Ui.shaped(
                panel(), ThemeManager.alpha(ThemeManager.accentColor(), 22),
                Ui.dp(this, 1f).toFloat(),
                tabTopRadius(), tabTopRadius(), tabBottomRadius(), tabBottomRadius()
            )
        }
        frame.clipToOutline = true
        card.addView(
            frame,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        frame.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // the accent: a hairline on a tab, the folder flap on a folder
        val accent = View(this)
        accent.tag = "accent"
        if (folder) {
            val flapRow = LinearLayout(this)
            flapRow.orientation = LinearLayout.HORIZONTAL
            flapRow.setPadding(0, 0, 0, 0)
            accent.background = Ui.shaped(
                ThemeManager.alpha(ThemeManager.accentColor(), 120), 0, 0f,
                folderRadius(), folderRadius(), 0f, 0f
            )
            flapRow.addView(
                accent,
                LinearLayout.LayoutParams(0, Ui.dp(this, 13f), 0.46f)
            )
            column.addView(
                flapRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 13f))
            )
        } else {
            accent.background = Ui.rounded(ThemeManager.alpha(ThemeManager.accentColor(), 40), 0f)
            column.addView(
                accent,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 2f))
            )
        }

        // the tab bar: dot · favicon · title · ✕  (Chrome's own tab, one card wide)
        val topBar = LinearLayout(this)
        topBar.tag = "topbar"
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setPadding(
            Ui.dp(this, 8f), Ui.dp(this, 2f), Ui.dp(this, 3f), Ui.dp(this, 2f)
        )
        column.addView(
            topBar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 46f))
        )

        val dot = View(this)
        dot.tag = "dot"
        topBar.addView(
            dot,
            LinearLayout.LayoutParams(Ui.dp(this, 6f), Ui.dp(this, 6f)).apply {
                marginEnd = Ui.dp(this@TabsActivity, 4f)
            }
        )

        val favicon = ImageView(this)
        favicon.id = R.id.tabIcon
        topBar.addView(
            favicon,
            LinearLayout.LayoutParams(Ui.dp(this, 16f), Ui.dp(this, 16f)).apply {
                marginEnd = Ui.dp(this@TabsActivity, 6f)
            }
        )

        val title = TextView(this)
        title.id = if (folder) R.id.groupName else R.id.tabTitle
        title.textSize = if (folder) 15f else 12.5f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(text())
        title.typeface = ThemeManager.headingTypeface()
        topBar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val meta = TextView(this)
        meta.id = R.id.groupMeta
        meta.textSize = if (folder) 12f else 10f
        meta.maxLines = 1
        meta.ellipsize = android.text.TextUtils.TruncateAt.END
        meta.setTextColor(muted())
        meta.setPadding(Ui.dp(this, 3f), 0, Ui.dp(this, 2f), 0)
        topBar.addView(meta)

        val handle = TextView(this)
        handle.id = R.id.tabHandle
        handle.text = "⠿"
        handle.textSize = 14f
        handle.gravity = Gravity.CENTER
        handle.setTextColor(muted())
        handle.setPadding(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0)
        handle.contentDescription = "Drag to move this tab"
        handle.visibility = View.GONE
        topBar.addView(handle, LinearLayout.LayoutParams(Ui.dp(this, 34f), LinearLayout.LayoutParams.MATCH_PARENT))

        val close = TextView(this)
        close.tag = "close"
        close.text = "✕"
        close.textSize = 9f
        close.gravity = Gravity.CENTER
        close.setTextColor(muted())
        close.setPadding(Ui.dp(this, 3f), 0, Ui.dp(this, 2f), 0)
        close.visibility = View.GONE
        topBar.addView(close)

        // body: the page preview (a tab) or the mosaic (a folder)
        val previewArea = FrameLayout(this)
        column.addView(
            previewArea,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val preview = ImageView(this)
        preview.id = R.id.tabPreview
        preview.scaleType = ImageView.ScaleType.CENTER_CROP
        preview.visibility = if (folder) View.GONE else View.VISIBLE
        previewArea.addView(
            preview,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val icon = TextView(this)
        icon.id = R.id.groupIcon
        icon.textSize = 26f
        icon.gravity = Gravity.CENTER
        icon.visibility = View.GONE
        previewArea.addView(
            icon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val mosaic = MosaicView(this)
        mosaic.visibility = View.GONE
        previewArea.addView(
            mosaic,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val overflow = TextView(this)
        overflow.tag = "overflow"
        overflow.textSize = 8.5f
        overflow.gravity = Gravity.CENTER
        overflow.setTextColor(Color.WHITE)
        overflow.setPadding(Ui.dp(this, 3f), 0, Ui.dp(this, 3f), 0)
        overflow.background = Ui.rounded(0xCC000000.toInt(), Ui.dp(this, 6f).toFloat())
        overflow.visibility = View.GONE
        previewArea.addView(
            overflow,
            FrameLayout.LayoutParams(
                Ui.dp(this, 24f), Ui.dp(this, 13f),
                Gravity.END or Gravity.BOTTOM
            ).apply {
                marginEnd = Ui.dp(this@TabsActivity, 3f)
                bottomMargin = Ui.dp(this@TabsActivity, 3f)
            }
        )

        // 30.6: the folder's ⋮ sits at the left of the card's own top bar
        val more = TextView(this)
        more.id = R.id.btnGroupMore
        more.text = "⋮"
        more.textSize = 16f
        more.gravity = Gravity.CENTER
        more.setTextColor(Color.WHITE)
        more.setPadding(Ui.dp(this, 4f), 0, Ui.dp(this, 3f), 0)
        more.contentDescription = "Folder options"
        more.visibility = View.GONE
        topBar.addView(
            more,
            0,
            LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)).apply {
                marginEnd = Ui.dp(this@TabsActivity, 2f)
            }
        )

        frame.id = if (folder) R.id.groupTile else R.id.tabCard
        return card
    }

    private inner class SwitcherAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        var rows: List<Row> = emptyList()

        /** 38.0: the tabs of each folder, built once per reload (see reload()). */
        var membersByGroup: Map<String, List<BrowserTab>> = emptyMap()

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = rows[position].type

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return when (viewType) {
                TYPE_GROUP -> GroupHolder(groupCard())
                TYPE_ADD -> AddHolder(addCard())
                else -> TabHolder(tabCard())
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows.getOrNull(position) ?: return
            when (holder) {
                is AddHolder -> holder.tile.setOnClickListener {
                    addTabFromTile(row.group?.id ?: "")
                }

                is GroupHolder -> bindGroup(holder, row.group ?: return)

                is TabHolder -> bindTab(holder, row.tab ?: return)
            }
        }

        private fun bindGroup(holder: GroupHolder, group: TabGroup) {
            holder.card.setOnClickListener {
                insideGroupId = group.id
                reload()
            }
            holder.title.text = TabsRepository.labelOf(group)
            holder.title.setTypeface(ThemeManager.headingTypeface(), android.graphics.Typeface.BOLD)
            holder.title.setTextColor(Color.WHITE)
            holder.dot.visibility = View.GONE
            val members = membersByGroup[group.id].orEmpty()
            // Chrome paints the bar of a group card with the group colour
            holder.bar.background = Ui.shaped(
                ThemeManager.alpha(group.color, 225), 0, 0f,
                folderRadius(), folderRadius(), 0f, 0f
            )
            holder.count.text = members.size.toString()
            holder.count.setTextColor(Color.WHITE)

            // the flap is the folder's tab: the group colour, rounded at the top
            holder.accent.background = Ui.rounded(group.color, 0f)

            holder.frame.background = Ui.shaped(
                panel(), ThemeManager.alpha(group.color, 150),
                Ui.dp(this@TabsActivity, 1f).toFloat(),
                folderRadius(), folderRadius(), folderRadius(), folderRadius()
            )

            holder.preview.visibility = View.GONE
            holder.preview.setImageDrawable(null)
            holder.favicon.visibility = View.GONE
            if (members.isEmpty()) {
                holder.mosaic.visibility = View.GONE
                holder.icon.visibility = View.VISIBLE
                holder.icon.text = "📁"
                holder.icon.setTextColor(ThemeManager.alpha(group.color, 200))
                holder.overflow.visibility = View.GONE
                holder.close.visibility = View.GONE
                holder.more.visibility = View.VISIBLE
                holder.more.setOnClickListener { showGroupMenu(group) }
                holder.card.setOnLongClickListener {
                    showGroupMenuFull(group)
                    true
                }
                holder.frame.contentDescription = "Empty folder " + TabsRepository.labelOf(group)
                return
            }
            holder.mosaic.visibility = View.VISIBLE
            holder.icon.visibility = View.GONE

            holder.mosaic.children.forEachIndexed { index, image ->
                val tab = members.getOrNull(index)
                if (tab == null) {
                    image.setImageDrawable(null)
                    image.setBackgroundColor(ThemeManager.alpha(group.color, 10))
                    image.visibility = View.INVISIBLE
                } else {
                    image.visibility = View.VISIBLE
                    val thumb = Thumbnails.get(tab.id)
                    if (thumb != null) {
                        image.setImageBitmap(thumb)
                        image.scaleType = ImageView.ScaleType.CENTER_CROP
                        image.setBackgroundColor(Color.TRANSPARENT)
                    } else {
                        image.setImageDrawable(Favicons.drawable(this@TabsActivity, tab.url, 16))
                        image.scaleType = ImageView.ScaleType.CENTER
                        image.setBackgroundColor(ThemeManager.alpha(group.color, 14))
                    }
                }
            }
            if (members.size > 4) {
                holder.overflow.visibility = View.VISIBLE
                holder.overflow.text = "+" + (members.size - 4)
            } else {
                holder.overflow.visibility = View.GONE
            }
            holder.close.visibility = View.GONE
            holder.more.visibility = View.VISIBLE
            holder.more.setOnClickListener { showGroupMenu(group) }
            holder.card.setOnLongClickListener {
                showGroupMenuFull(group)
                true
            }
            holder.frame.contentDescription = "Folder " + TabsRepository.labelOf(group) + ", " + members.size + " tabs"
        }

        private fun bindTab(holder: TabHolder, tab: BrowserTab) {
            val title = when {
                SearchEngine.isHomeUrl(tab.url) -> "New tab"
                tab.title.isNotBlank() -> tab.title
                else -> Avatars.hostLabel(tab.url)
            }
            val active = tab.id == TabsRepository.activeTabId
            // the Chrome tab shape: rounded top, squared bottom, accent outline when
            // this is the tab you are reading
            holder.frame.background = Ui.shaped(
                if (active) ThemeManager.alpha(ThemeManager.accentColor(), 18) else panel(),
                if (active) ThemeManager.accentColor()
                else ThemeManager.alpha(ThemeManager.accentColor(), 24),
                Ui.dp(this@TabsActivity, if (active) 1.5f else 1f).toFloat(),
                tabTopRadius(), tabTopRadius(), tabBottomRadius(), tabBottomRadius()
            )
            holder.accent.setBackgroundColor(
                if (active) ThemeManager.accentColor()
                else ThemeManager.alpha(ThemeManager.accentColor(), 30)
            )
            holder.bar.background = null
            holder.dot.visibility = View.VISIBLE
            holder.title.text = if (tab.pinned) "📌 " + title else title
            holder.title.setTypeface(ThemeManager.headingTypeface(), if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            holder.title.setTextColor(if (active) ThemeManager.text() else text())
            holder.dot.background = Ui.rounded(
                if (tab.pinned) ThemeManager.accentColor()
                else ThemeManager.alpha(ThemeManager.accentColor(), 90),
                Ui.dp(this@TabsActivity, 3f).toFloat()
            )
            // Chrome's card carries the favicon, the title and the ✕ — no path line
            holder.count.text = ""
            holder.count.visibility = View.GONE
            // 17.0: no ✕ on a tab card; a tab is closed from its menu
            holder.close.visibility = View.GONE
            holder.close.setOnClickListener { closeTab(tab) }
            // 7.2: the ⠿ is the drag handle — hold it and the card travels with the
            // finger, inside a folder or among the loose tabs, and the new order is
            // written on drop. (Long-pressing the card itself does the same.)
            holder.handle.visibility = if (tab.pinned) View.GONE else View.VISIBLE
            holder.handle.setOnClickListener { showTabMenu(tab) }

            holder.icon.visibility = View.GONE
            holder.preview.visibility = View.VISIBLE
            holder.favicon.visibility = View.VISIBLE
            holder.favicon.setImageDrawable(Favicons.drawable(this@TabsActivity, tab.url, 10))
            val thumb = Thumbnails.get(tab.id)
            if (thumb != null) {
                holder.preview.setImageBitmap(thumb)
                holder.preview.scaleType = ImageView.ScaleType.CENTER_CROP
                holder.preview.background = null
            } else {
                holder.preview.setImageDrawable(
                    Favicons.drawable(this@TabsActivity, tab.url, 26)
                )
                holder.preview.scaleType = ImageView.ScaleType.CENTER
                holder.preview.setBackgroundColor(ThemeManager.elevated())
            }
            // 7.4: no ⋮ floating in front of the card any more. The ⠿ in the tab bar
            // is the menu (tap) *and* the drag handle (long-press the card to move
            // it), and the ✕ closes it — the bar never covers the picture.
            holder.more.visibility = View.GONE
            holder.more.setOnClickListener(null)
            holder.frame.contentDescription = "Tab " + title
            holder.card.setOnClickListener { openTab(tab) }
        }
    }

    // ------------------------------------------------------------- card holders

    private inner class GroupHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val bar: View = card.findViewWithTag("topbar")
        val frame: FrameLayout = card.findViewWithTag("frame")
        val accent: View = card.findViewWithTag("accent")
        val preview: ImageView = card.findViewById(R.id.tabPreview)
        val icon: TextView = card.findViewById(R.id.groupIcon)
        val title: TextView = card.findViewById(R.id.groupName)
        val count: TextView = card.findViewById(R.id.groupMeta)
        val dot: View = card.findViewWithTag("dot")
        val favicon: ImageView = card.findViewById(R.id.tabIcon)
        val more: TextView = card.findViewById(R.id.btnGroupMore)
        val close: TextView = card.findViewWithTag("close")
        val mosaic: MosaicView = card.findViewWithTag("mosaic") as MosaicView
        val overflow: TextView = card.findViewWithTag("overflow") as TextView
    }

    private inner class TabHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val bar: View = card.findViewWithTag("topbar")
        val handle: TextView = card.findViewById(R.id.tabHandle)
        val frame: FrameLayout = card.findViewWithTag("frame")
        val accent: View = card.findViewWithTag("accent")
        val preview: ImageView = card.findViewById(R.id.tabPreview)
        val icon: TextView = card.findViewById(R.id.groupIcon)
        val title: TextView = card.findViewById(R.id.tabTitle)
        val count: TextView = card.findViewById(R.id.groupMeta)
        val dot: View = card.findViewWithTag("dot")
        val favicon: ImageView = card.findViewById(R.id.tabIcon)
        val more: TextView = card.findViewById(R.id.btnGroupMore)
        val close: TextView = card.findViewWithTag("close")
    }

    private inner class AddHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val tile: View = card.findViewWithTag("addTile") ?: card
    }

    /** The four little previews inside a folder card. */
    private inner class MosaicView(context: android.content.Context) : LinearLayout(context) {
        val children = ArrayList<ImageView>(4)

        init {
            orientation = VERTICAL
            tag = "mosaic"
            for (row in 0 until 2) {
                val line = LinearLayout(context)
                line.orientation = LinearLayout.HORIZONTAL
                for (cell in 0 until 2) {
                    val image = ImageView(context)
                    image.scaleType = ImageView.ScaleType.CENTER_CROP
                    image.setPadding(
                        Ui.dp(context, 0.5f), Ui.dp(context, 0.5f),
                        Ui.dp(context, 0.5f), Ui.dp(context, 0.5f)
                    )
                    children.add(image)
                    line.addView(
                        image,
                        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    )
                }
                addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            }
        }
    }

    /**
     * The first cell of the grid: "＋ New tab", drawn as a blank file in the
     * explorer, with the tab shape so it sits in the row like a file does.
     */
    private fun addCard(): View {
        val card = FrameLayout(this)
        cardSlot(card, cardHeight())

        val tile = LinearLayout(this)
        tile.orientation = LinearLayout.VERTICAL
        tile.gravity = Gravity.CENTER
        tile.tag = "addTile"
        tile.background = Ui.shaped(
            ThemeManager.alpha(ThemeManager.accentColor(), 22),
            ThemeManager.alpha(ThemeManager.accentColor(), 110),
            Ui.dp(this, 1f).toFloat(),
            tabTopRadius(), tabTopRadius(), tabBottomRadius(), tabBottomRadius()
        )
        val plus = TextView(this)
        plus.text = "＋"
        plus.textSize = 26f
        plus.gravity = Gravity.CENTER
        plus.setTextColor(ThemeManager.accentColor())
        tile.addView(plus)
        val label = TextView(this)
        label.text = "New tab"
        label.textSize = 9f
        label.gravity = Gravity.CENTER
        label.setTextColor(muted())
        tile.addView(label)
        card.addView(
            tile,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        return card
    }

    private fun groupCard(): View = cardShell(folder = true)

    private fun tabCard(): View = cardShell(folder = false)

    private fun background(): Int = ThemeManager.background()
    private fun panel(): Int = ThemeManager.panel()
    private fun text(): Int = ThemeManager.text()
    private fun muted(): Int = ThemeManager.muted()
    private fun divider(): Int = ThemeManager.outline()

    private companion object {
        const val TYPE_GROUP = 0
        const val TYPE_TAB = 1

        /** 6.0: the big "＋ Add new tab" tile that opens the grid, like in the mock-up. */
        const val TYPE_ADD = 2
    }
}
