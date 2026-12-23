package com.omni.browser.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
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
 * Tabs & groups, five columns wide.
 *
 * Root view: one card per group plus one card per tab that lives outside a group,
 * so a plain tab looks exactly like a tab and no group is forced on it. A group
 * card opens that group in the same five column grid, where its tabs can be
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
        list.layoutManager = GridLayoutManager(this, 5)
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
            toolbar.title = "TABS & GROUPS"
            toolbar.subtitle = TabsRepository.groups.size.toString() + " groups · " +
                TabsRepository.ungroupedTabs().size.toString() + " tabs outside groups"
            newTabButton.visibility = View.VISIBLE
        } else {
            val group = TabsRepository.group(insideGroupId)
            rows.add(Row(TYPE_ADD, group, null))
            TabsRepository.tabsIn(insideGroupId).forEach { tab -> rows.add(Row(TYPE_TAB, group, tab)) }
            toolbar.title = "📁 " + (group?.name ?: "Group").uppercase()
            toolbar.subtitle = TabsRepository.tabsIn(insideGroupId).size.toString() +
                " tabs · drag a tab to another cell"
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
                dragFrom = from
                dragTo = to
                // 6.0: inside a group the card really travels with the finger, so the
                // grid is re-ordered live instead of only being re-numbered on drop.
                val reorderingInsideGroup = from.type == TYPE_TAB && to.type == TYPE_TAB &&
                    insideGroupId.isNotEmpty() &&
                    from.group?.id == to.group?.id
                if (reorderingInsideGroup) {
                    val mutable = adapter.rows.toMutableList()
                    val moved = mutable.removeAt(fromPos)
                    mutable.add(toPos, moved)
                    adapter.rows = mutable
                    adapter.notifyItemMoved(fromPos, toPos)
                    return true
                }
                return false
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
                if (from.group?.id == to.group?.id && insideGroupId.isNotEmpty()) {
                    // 6.0: the adapter already holds the dragged order, so persist
                    // exactly that: each tab is placed at its new index in turn.
                    val desired = adapter.rows.filter { it.type == TYPE_TAB }
                        .mapNotNull { it.tab?.id }
                    desired.forEachIndexed { index, id ->
                        TabsRepository.moveTabInGroup(id, index)
                    }
                    val position = desired.indexOf(tab.id) + 1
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
            "Open group",
            "Add a tab here",
            "Add a tab outside any group",
            if (group.locked) "Unlock group" else "Lock group",
            "Rename group",
            "Close every tab in this group"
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
            "Move out of every group",
            "Close tab"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(tab.title.ifBlank { Ui.shortUrl(tab.url) })
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> openTab(tab)
                    1 -> {
                        tab.groupId = ""
                        TabsRepository.save()
                        ChangeBus.tabsChanged()
                        reload()
                        Ui.toast(this, "Tab is now outside every group")
                    }
                    else -> closeTab(tab)
                }
            }
            .setNeutralButton("Move to group…") { _, _ ->
                if (groups.isEmpty()) {
                    Ui.toast(this, "No groups yet")
                } else {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Move to group")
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

    // ----------------------------------------------------------------- views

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
            if (holder is AddHolder) {
                holder.tile.setOnClickListener { addTabFromTile(row.group?.id ?: "") }
            } else if (holder is GroupHolder) {
                val group = row.group ?: return
                holder.tile.background = Ui.roundedStroke(
                    ThemeManager.alpha(group.color, 18), group.color,
                    Ui.dp(this@TabsActivity, 1.5f).toFloat(),
                    Ui.dp(this@TabsActivity, 12f).toFloat()
                )
                holder.icon.text = "📁"
                holder.icon.textSize = 26f
                holder.icon.setTextColor(group.color)
                holder.title.text = group.name
                holder.title.typeface = ThemeManager.headingTypeface()
                val count = TabsRepository.tabsIn(group.id).size
                holder.count.text = "$count tab" + (if (count == 1) "" else "s")
                holder.tile.contentDescription = "Folder " + group.name + ", " + count + " tabs"
                holder.more.text = "⋮"
                holder.thumb.visibility = View.GONE
                // 6.0: a folder shows a mosaic of what is inside it, with a "+N"
                // badge when the group is bigger than four tiles.
                val members = TabsRepository.tabsIn(group.id)
                holder.mosaic.visibility = View.VISIBLE
                holder.mosaic.children.forEachIndexed { index, image ->
                    val tab = members.getOrNull(index)
                    if (tab == null) {
                        image.setImageDrawable(null)
                        image.setBackgroundColor(ThemeManager.alpha(group.color, 12))
                        image.visibility = View.INVISIBLE
                    } else {
                        image.visibility = View.VISIBLE
                        val thumb = Thumbnails.get(tab.id)
                        if (thumb != null) {
                            image.setImageBitmap(thumb)
                            image.scaleType = ImageView.ScaleType.CENTER_CROP
                            image.setBackgroundColor(Color.TRANSPARENT)
                        } else {
                            image.setImageDrawable(
                                Favicons.drawable(this@TabsActivity, tab.url, 18)
                            )
                            image.scaleType = ImageView.ScaleType.CENTER
                            image.setBackgroundColor(
                                ThemeManager.alpha(group.color, 16)
                            )
                        }
                    }
                }
                if (members.size > 4) {
                    holder.overflow.visibility = View.VISIBLE
                    holder.overflow.text = "+" + (members.size - 4)
                } else {
                    holder.overflow.visibility = View.GONE
                }
                holder.card.setOnClickListener {
                    insideGroupId = group.id
                    reload()
                }
                holder.more.setOnClickListener { showGroupMenu(group) }
            } else if (holder is TabHolder) {
                val tab = row.tab ?: return
                val title = when {
                    SearchEngine.isHomeUrl(tab.url) -> "New tab"
                    tab.title.isNotBlank() -> tab.title
                    else -> Avatars.hostLabel(tab.url)
                }
                holder.title.text = title
                holder.title.typeface = ThemeManager.headingTypeface()
                val active = tab.id == TabsRepository.activeTabId
                holder.tile.background = Ui.roundedStroke(
                    if (active) ThemeManager.alpha(ThemeManager.accentColor(), 16) else panel(),
                    if (active) ThemeManager.accentColor()
                    else ThemeManager.alpha(ThemeManager.accentColor(), 22),
                    Ui.dp(this@TabsActivity, if (active) 2f else 1f).toFloat(),
                    Ui.dp(this@TabsActivity, 12f).toFloat()
                )
                val thumb = Thumbnails.get(tab.id)
                holder.thumb.visibility = View.VISIBLE
                if (thumb != null) {
                    holder.thumb.setImageBitmap(thumb)
                    holder.thumb.scaleType = ImageView.ScaleType.CENTER_CROP
                } else {
                    holder.thumb.setImageDrawable(Avatars.of(this@TabsActivity, title, 34))
                    holder.thumb.scaleType = ImageView.ScaleType.CENTER
                }
                holder.icon.text = ""
                holder.icon.visibility = View.GONE
                holder.mosaic.visibility = View.GONE
                holder.overflow.visibility = View.GONE
                holder.tile.contentDescription = "Tab " + title
                holder.iconView.visibility = View.VISIBLE
                holder.iconView.setImageDrawable(Favicons.drawable(this@TabsActivity, tab.url, 12))
                holder.count.text = if (tab.groupId.isEmpty()) "no group" else ""
                holder.more.visibility = View.VISIBLE
                holder.more.text = "⋮"
                holder.more.setOnClickListener { showTabMenu(tab) }
                holder.card.setOnClickListener { openTab(tab) }
            }
        }
    }

    private inner class GroupHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val tile: View = card.findViewById(R.id.groupTile)
        val icon: TextView = card.findViewById(R.id.groupIcon)
        val title: TextView = card.findViewById(R.id.groupName)
        val count: TextView = card.findViewById(R.id.groupMeta)
        val more: TextView = card.findViewById(R.id.btnGroupMore)
        val thumb: ImageView = card.findViewById(R.id.tabPreview)
        val mosaic: MosaicView = (card.findViewWithTag("mosaic") as? MosaicView)
            ?: MosaicView(this@TabsActivity)
        val overflow: TextView = (card.findViewWithTag("overflow") as? TextView)
            ?: TextView(this@TabsActivity)
    }

    /** The four little previews inside a group card. */
    private inner class MosaicView(context: android.content.Context) : LinearLayout(context) {
        val children = ArrayList<ImageView>(4)

        init {
            orientation = VERTICAL
            tag = "mosaic"
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                for (i in 0 until 2) addView(tile(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                for (i in 0 until 2) addView(tile(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        private fun tile(context: android.content.Context): ImageView {
            val image = ImageView(context)
            image.scaleType = ImageView.ScaleType.CENTER_CROP
            image.setPadding(Ui.dp(context, 1f), Ui.dp(context, 1f), Ui.dp(context, 1f), Ui.dp(context, 1f))
            children.add(image)
            return image
        }
    }

    private inner class AddHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val tile: View = (card.findViewWithTag("addTile") as? View) ?: card
    }

    private inner class TabHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val tile: View = card.findViewById(R.id.tabCard)
        val thumb: ImageView = card.findViewById(R.id.tabPreview)
        val iconView: ImageView = card.findViewById(R.id.tabIcon)
        val icon: TextView = card.findViewById(R.id.groupIcon)
        val title: TextView = card.findViewById(R.id.tabTitle)
        val count: TextView = card.findViewById(R.id.groupMeta)
        val more: TextView = card.findViewById(R.id.btnGroupMore)
    }

    /**
     * 6.0: the first cell of the grid is a big "＋ Add new tab" tile, exactly like
     * the mock-up — tapping it opens a fresh tab in the folder you are looking at.
     */
    private fun addCard(): View {
        val card = FrameLayout(this)
        card.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            Ui.dp(this, 108f)
        ).apply {
            setMargins(
                Ui.dp(this@TabsActivity, 3f), Ui.dp(this@TabsActivity, 3f),
                Ui.dp(this@TabsActivity, 3f), Ui.dp(this@TabsActivity, 3f)
            )
        }
        val tile = LinearLayout(this)
        tile.orientation = LinearLayout.VERTICAL
        tile.gravity = Gravity.CENTER
        tile.tag = "addTile"
        tile.background = Ui.roundedStroke(
            ThemeManager.alpha(ThemeManager.accentColor(), 30),
            ThemeManager.accentColor(),
            Ui.dp(this, 1.5f).toFloat(),
            Ui.dp(this, 12f).toFloat()
        )
        val plus = TextView(this)
        plus.text = "＋"
        plus.textSize = 30f
        plus.gravity = Gravity.CENTER
        plus.setTextColor(ThemeManager.accentColor())
        tile.addView(plus)
        val label = TextView(this)
        label.text = "Add new tab"
        label.textSize = 9.5f
        label.gravity = Gravity.CENTER
        label.setTextColor(text())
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

    private fun groupCard(): View = cardShell(group = true)

    private fun tabCard(): View = cardShell(group = false)

    private fun cardShell(group: Boolean): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(
            Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f)
        )
        card.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            Ui.dp(this, 108f)
        ).apply {
            setMargins(
                Ui.dp(this@TabsActivity, 3f), Ui.dp(this@TabsActivity, 3f),
                Ui.dp(this@TabsActivity, 3f), Ui.dp(this@TabsActivity, 3f)
            )
        }

        val tile = LinearLayout(this)
        tile.id = if (group) R.id.groupTile else R.id.tabCard
        tile.orientation = LinearLayout.VERTICAL
        tile.gravity = Gravity.CENTER
        tile.setPadding(Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f))
        tile.background = Ui.roundedStroke(
            panel(), divider(), Ui.dp(this, 1f).toFloat(), Ui.dp(this, 12f).toFloat()
        )
        card.addView(
            tile,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        val top = FrameLayout(this)
        val thumb = ImageView(this)
        thumb.id = R.id.tabPreview
        thumb.scaleType = ImageView.ScaleType.CENTER_CROP
        top.addView(
            thumb,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        // 6.0: groups look like folders: a 2 × 2 mosaic of what is inside them
        if (group) {
            val mosaic = MosaicView(this)
            mosaic.visibility = View.GONE
            top.addView(
                mosaic,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            val overflow = TextView(this)
            overflow.tag = "overflow"
            overflow.textSize = 9.5f
            overflow.gravity = Gravity.CENTER
            overflow.setTextColor(Color.WHITE)
            overflow.setPadding(Ui.dp(this, 4f), 0, Ui.dp(this, 4f), 0)
            overflow.background = Ui.rounded(0xCC000000.toInt(), Ui.dp(this, 7f).toFloat())
            overflow.visibility = View.GONE
            top.addView(
                overflow,
                FrameLayout.LayoutParams(
                    Ui.dp(this, 24f),
                    Ui.dp(this, 14f),
                    Gravity.END or Gravity.BOTTOM
                ).apply {
                    marginEnd = Ui.dp(this@TabsActivity, 3f)
                    bottomMargin = Ui.dp(this@TabsActivity, 3f)
                }
            )
        }
        val icon = TextView(this)
        icon.id = R.id.groupIcon
        icon.textSize = 22f
        icon.gravity = Gravity.CENTER
        top.addView(
            icon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val favicon = ImageView(this)
        favicon.id = R.id.tabIcon
        favicon.visibility = View.GONE
        top.addView(
            favicon,
            FrameLayout.LayoutParams(Ui.dp(this, 14f), Ui.dp(this, 14f), Gravity.TOP or Gravity.START)
                .apply {
                    topMargin = Ui.dp(this@TabsActivity, 3f)
                    marginStart = Ui.dp(this@TabsActivity, 3f)
                }
        )
        val more = TextView(this)
        more.id = R.id.btnGroupMore
        more.text = "⋮"
        more.textSize = 12f
        more.gravity = Gravity.CENTER
        more.setTextColor(Color.WHITE)
        more.background = Ui.rounded(0x99000000.toInt(), Ui.dp(this, 8f).toFloat())
        top.addView(
            more,
            FrameLayout.LayoutParams(Ui.dp(this, 18f), Ui.dp(this, 18f), Gravity.TOP or Gravity.END)
                .apply {
                    topMargin = Ui.dp(this@TabsActivity, 3f)
                    marginEnd = Ui.dp(this@TabsActivity, 3f)
                }
        )
        tile.addView(
            top,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 58f)
            )
        )

        val title = TextView(this)
        title.id = R.id.tabTitle
        title.textSize = 9.5f
        title.maxLines = 2
        title.gravity = Gravity.CENTER
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(text())
        tile.addView(title)

        val count = TextView(this)
        count.id = R.id.groupMeta
        count.textSize = 8.5f
        count.gravity = Gravity.CENTER
        count.setTextColor(muted())
        tile.addView(count)

        if (group) {
            title.id = R.id.groupName
        }
        return card
    }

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
