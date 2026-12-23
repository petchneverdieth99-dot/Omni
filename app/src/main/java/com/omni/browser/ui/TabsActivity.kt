package com.omni.browser.ui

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
class TabsActivity : BaseActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var newTabButton: MaterialButton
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
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { onSupportNavigateUp() }

        empty = TextView(this)
        empty.text = "No tabs yet.\nOpen a page and it will appear here."
        empty.gravity = Gravity.CENTER
        empty.textSize = 13f
        empty.setTextColor(muted())
        empty.visibility = View.GONE
        root.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        list = RecyclerView(this)
        list.layoutManager = GridLayoutManager(this, 4)
        list.setPadding(Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 12f))
        list.clipToPadding = false
        adapter = SwitcherAdapter()
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 10f))

        newTabButton = MaterialButton(this)
        newTabButton.text = "＋ Tab (no group)"
        newTabButton.setOnClickListener { addLooseTab() }
        buttons.addView(
            newTabButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@TabsActivity, 4f)
            }
        )

        val newGroup = MaterialButton(this)
        newGroup.text = "＋ Group"
        newGroup.setOnClickListener { createGroupDialog() }
        buttons.addView(
            newGroup,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@TabsActivity, 4f)
            }
        )
        root.addView(buttons)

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
        val rows = ArrayList<Row>()
        if (insideGroupId.isEmpty()) {
            rows.add(Row(TYPE_ADD, null, null))
            TabsRepository.groups.forEach { group -> rows.add(Row(TYPE_GROUP, group, null)) }
            TabsRepository.ungroupedTabs().forEach { tab -> rows.add(Row(TYPE_TAB, null, tab)) }
            // a file explorer: folders first, then the files that live outside one
            toolbar.title = "TABS & GROUPS"
            toolbar.subtitle = TabsRepository.groups.size.toString() + " folders · " +
                TabsRepository.ungroupedTabs().size.toString() + " tabs outside folders"
            newTabButton.visibility = View.VISIBLE
        } else {
            val group = TabsRepository.group(insideGroupId)
            rows.add(Row(TYPE_ADD, group, null))
            TabsRepository.tabsIn(insideGroupId).forEach { tab -> rows.add(Row(TYPE_TAB, group, tab)) }
            toolbar.title = "📁 " + (group?.name ?: "Group").uppercase()
            toolbar.subtitle = TabsRepository.tabsIn(insideGroupId).size.toString() +
                " tabs in this folder · drag a tab to another cell"
            newTabButton.visibility = View.GONE
        }
        adapter.rows = rows
        adapter.notifyDataSetChanged()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun attachDrag() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                // the "add" tile is a button, not something you drag
                if (adapter.rows.getOrNull(viewHolder.bindingAdapterPosition)?.type == TYPE_ADD) {
                    return makeMovementFlags(0, 0)
                }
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
                // 7.2: a card really travels with the finger inside a folder (and in
                // the row of "no folder" tabs at the root), so the grid is re-ordered
                // live and the drop only has to persist it.
                val sameFolder = from.type == TYPE_TAB && to.type == TYPE_TAB &&
                    (from.group?.id ?: "") == (to.group?.id ?: "")
                if (!sameFolder) return false
                dragFrom = from
                dragTo = to
                val mutable = adapter.rows.toMutableList()
                val moved = mutable.removeAt(fromPos)
                mutable.add(toPos, moved)
                adapter.rows = mutable
                adapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun isLongPressDragEnabled(): Boolean = true

            override fun clearView(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                applyDrop()
            }
        })
        helper.attachToRecyclerView(list)
        dragHelper = helper
    }

    private fun applyDrop() {
        val from = dragFrom
        val to = dragTo
        dragFrom = null
        dragTo = null
        if (from == null || to == null) return

        val tab = from.tab
        val targetTab = to.tab
        val targetGroup = to.group

        when {
            // tab dropped on a group card: join that group
            tab != null && targetGroup != null -> {
                val error = TabsRepository.moveTab(tab.id, targetGroup.id)
                if (error != null) Ui.toast(this, error)
                else Ui.toast(this, "Moved to “${targetGroup.name}”")
            }
            // tab dropped on a loose tab: create a group with both
            tab != null && targetTab != null && tab.id != targetTab.id -> {
                if ((from.group?.id ?: "") == (to.group?.id ?: "")) {
                    // 7.2: the adapter already holds the dragged order; hand the whole
                    // order over in a single write so a half-applied drag is impossible
                    val desired = adapter.rows.filter { it.type == TYPE_TAB }
                        .mapNotNull { it.tab?.id }
                    val groupId = from.group?.id ?: ""
                    val movedOk = if (groupId.isEmpty()) {
                        TabsRepository.reorderLooseTabs(desired)
                    } else {
                        TabsRepository.reorderGroup(groupId, desired)
                    }
                    ChangeBus.tabsChanged()
                    list.post { reload() }
                    val position = desired.indexOf(tab.id) + 1
                    if (!movedOk) {
                        return
                    }
                    Ui.toast(
                        this,
                        "Moved to position " + position + " in “" +
                            (from.group?.name ?: "this group") + "”"
                    )
                } else {
                    val created = TabsRepository.createGroup(
                        Avatars.hostLabel(tab.url).ifBlank { "Group" } + " + " +
                            Avatars.hostLabel(targetTab.url).ifBlank { "tab" },
                        Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size]
                    )
                    TabsRepository.moveTab(tab.id, created.id)
                    TabsRepository.moveTab(targetTab.id, created.id)
                    TabsRepository.selectTab(tab.id)
                    Ui.toast(this, "Created group “${created.name}”")
                }
            }
            // group dropped on a group: merge
            from.group != null && targetGroup != null && from.group.id != targetGroup.id -> {
                val error = TabsRepository.mergeGroups(from.group.id, targetGroup.id)
                if (error != null) Ui.toast(this, error)
                else Ui.toast(this, "Merged into “${targetGroup.name}”")
            }
        }
        ChangeBus.tabsChanged()
        list.post { reload() }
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
        val error = TabsRepository.closeTab(tab.id)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        Thumbnails.drop(tab.id)
        if (tab.url.startsWith("http")) {
            ClosedTabsRepository.add(tab.url, tab.title, tab.groupId)
        }
        ChangeBus.tabsChanged()
        reload()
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

    private fun createGroupDialog() {
        Ui.input(this, "New tab group", "", "Group name") { name ->
            val group = TabsRepository.createGroup(
                name,
                Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size]
            )
            TabsRepository.selectGroup(group.id)
            ChangeBus.tabsChanged()
            reload()
            Ui.toast(this, "Group “${group.name}” created")
        }
    }

    private fun showGroupMenu(group: TabGroup) {
        val options = arrayListOf(
            "Open folder",
            "Add a tab here",
            "Add a tab outside any folder",
            if (group.locked) "Unlock folder" else "Lock folder",
            "Rename folder",
            "Close every tab in this folder"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(group.name)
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
                    else -> Ui.confirm(
                        this,
                        "Close “${group.name}”?",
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

    private fun showTabMenu(tab: BrowserTab) {
        val groups = TabsRepository.groups
        val options = arrayListOf(
            "Open",
            if (tab.pinned) "Unpin this tab" else "Pin this tab",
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
                        tab.groupId = ""
                        TabsRepository.save()
                        ChangeBus.tabsChanged()
                        reload()
                        Ui.toast(this, "Tab is now outside every folder")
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

    private fun cardHeight(): Int = Ui.dp(this, 158f)
    private fun tabTopRadius(): Float = Ui.dp(this, 9f).toFloat()
    private fun tabBottomRadius(): Float = Ui.dp(this, 2.5f).toFloat()
    private fun folderRadius(): Float = Ui.dp(this, 8f).toFloat()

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
        topBar.orientation = LinearLayout.HORIZONTAL
        topBar.gravity = Gravity.CENTER_VERTICAL
        topBar.setPadding(
            Ui.dp(this, 5f), Ui.dp(this, 2f), Ui.dp(this, 3f), Ui.dp(this, 2f)
        )
        column.addView(
            topBar,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 25f))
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
            LinearLayout.LayoutParams(Ui.dp(this, 12f), Ui.dp(this, 12f)).apply {
                marginEnd = Ui.dp(this@TabsActivity, 3f)
            }
        )

        val title = TextView(this)
        title.id = if (folder) R.id.groupName else R.id.tabTitle
        title.textSize = 9.5f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(text())
        topBar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val handle = TextView(this)
        handle.id = R.id.tabHandle
        handle.text = "⠿"
        handle.textSize = 10f
        handle.gravity = Gravity.CENTER
        handle.setTextColor(muted())
        handle.setPadding(Ui.dp(this, 2f), 0, Ui.dp(this, 2f), 0)
        handle.contentDescription = "Drag to move this tab"
        handle.visibility = View.GONE
        topBar.addView(handle)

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

        // the folder's ⋮ over the picture
        val more = TextView(this)
        more.id = R.id.btnGroupMore
        more.text = "⋮"
        more.textSize = 11f
        more.gravity = Gravity.CENTER
        more.setTextColor(Color.WHITE)
        more.background = Ui.rounded(0xB3000000.toInt(), Ui.dp(this, 9f).toFloat())
        more.visibility = View.GONE
        previewArea.addView(
            more,
            FrameLayout.LayoutParams(
                Ui.dp(this, 18f), Ui.dp(this, 18f),
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = Ui.dp(this@TabsActivity, 3f)
                marginEnd = Ui.dp(this@TabsActivity, 3f)
            }
        )

        // footer: the folder a tab lives in, or the contents of a folder
        val footer = LinearLayout(this)
        footer.orientation = LinearLayout.HORIZONTAL
        footer.gravity = Gravity.CENTER_VERTICAL
        footer.setPadding(
            Ui.dp(this, 5f), 0, Ui.dp(this, 5f), Ui.dp(this, 2f)
        )
        column.addView(
            footer,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 17f))
        )

        val meta = TextView(this)
        meta.id = R.id.groupMeta
        meta.textSize = 8f
        meta.maxLines = 1
        meta.ellipsize = android.text.TextUtils.TruncateAt.END
        meta.setTextColor(muted())
        footer.addView(meta, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        frame.id = if (folder) R.id.groupTile else R.id.tabCard
        return card
    }

    private inner class SwitcherAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        var rows: List<Row> = emptyList()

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
            holder.title.text = group.name
            holder.title.setTypeface(ThemeManager.headingTypeface(), android.graphics.Typeface.BOLD)
            holder.title.setTextColor(text())
            holder.dot.background = Ui.rounded(group.color, Ui.dp(this@TabsActivity, 3f).toFloat())
            val members = TabsRepository.tabsIn(group.id)
            holder.count.text = if (members.size == 1) "1 tab" else members.size.toString() + " tabs"
            holder.count.setTextColor(group.color)

            // the flap is the folder's tab: the group colour, rounded at the top
            holder.accent.background = Ui.shaped(
                ThemeManager.alpha(group.color, 150), 0, 0f,
                folderRadius(), folderRadius(), 0f, 0f
            )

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
                holder.frame.contentDescription = "Empty folder " + group.name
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
            holder.frame.contentDescription = "Folder " + group.name + ", " + members.size + " tabs"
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
                else ThemeManager.alpha(ThemeManager.accentColor(), 45)
            )
            holder.title.text = if (tab.pinned) "📌 " + title else title
            holder.title.setTypeface(ThemeManager.headingTypeface())
            holder.title.setTextColor(if (active) ThemeManager.text() else text())
            holder.dot.background = Ui.rounded(
                if (tab.pinned) ThemeManager.accentColor()
                else ThemeManager.alpha(ThemeManager.accentColor(), 90),
                Ui.dp(this@TabsActivity, 3f).toFloat()
            )
            // the path line, like a file explorer shows where a file lives
            val folder = TabsRepository.group(tab.groupId)
            holder.count.text = when {
                tab.pinned -> "📌 pinned"
                folder != null -> "📁 " + folder.name
                else -> "📄 no folder"
            }
            holder.count.setTextColor(if (active) ThemeManager.accentColor() else muted())
            holder.close.visibility = if (tab.pinned) View.GONE else View.VISIBLE
            holder.close.setOnClickListener { closeTab(tab) }
            // 7.2: the ⠿ is the drag handle — hold it and the card travels with the
            // finger, inside a folder or among the loose tabs, and the new order is
            // written on drop. (Long-pressing the card itself does the same.)
            holder.handle.visibility = if (tab.pinned) View.GONE else View.VISIBLE
            holder.handle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    dragHelper?.startDrag(holder)
                    true
                } else {
                    false
                }
            }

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
            // the ⋮ over the preview is the tab's menu; the ✕ in the tab bar closes it.
            // (A long-press on the card belongs to the drag helper, not to a dialog.)
            holder.more.visibility = View.VISIBLE
            holder.more.setOnClickListener { showTabMenu(tab) }
            holder.frame.contentDescription = "Tab " + title
            holder.card.setOnClickListener { openTab(tab) }
        }
    }

    // ------------------------------------------------------------- card holders

    private inner class GroupHolder(val card: View) : RecyclerView.ViewHolder(card) {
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
