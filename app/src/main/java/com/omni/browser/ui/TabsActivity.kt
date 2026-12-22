package com.omni.browser.ui

import android.annotation.SuppressLint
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
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabGroup
import com.omni.browser.data.TabsRepository
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.Thumbnails
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Chrome style tab switcher.
 *
 * Groups and their tabs are drawn in a four column grid. Every tab card shows a
 * preview of the page, the site favicon in the top left corner and a × in the
 * top right. Press and hold a tab card to drag it: inside one group it reorders,
 * on top of a tab of another group it joins or forms a new group.
 */
class TabsActivity : BaseActivity() {

    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var adapter: SwitcherAdapter
    private var dragFrom: Row? = null
    private var dragTo: Row? = null

    private data class Row(
        val type: Int,
        val group: TabGroup,
        val tab: BrowserTab?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TabsRepository.load()
        BookmarksRepository.load()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(background())

        val toolbar = MaterialToolbar(this)
        toolbar.setTitle("Tabs & groups")
        root.addView(
            toolbar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 56f)
            )
        )
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val hint = TextView(this)
        hint.text = "Press and hold a tab, then drag it over another tab to reorder or to group"
        hint.textSize = 11.5f
        hint.setTextColor(muted())
        hint.setPadding(Ui.dp(this, 16f), Ui.dp(this, 6f), Ui.dp(this, 16f), Ui.dp(this, 6f))
        root.addView(hint)

        empty = TextView(this)
        empty.text = "No tabs yet.\nOpen a page and it will appear here."
        empty.gravity = Gravity.CENTER
        empty.textSize = 14f
        empty.setTextColor(muted())
        empty.visibility = View.GONE
        root.addView(
            empty,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        list = RecyclerView(this)
        list.layoutManager = GridLayoutManager(this, 4)
        list.setPadding(Ui.dp(this, 6f), 0, Ui.dp(this, 6f), Ui.dp(this, 12f))
        list.clipToPadding = false
        adapter = SwitcherAdapter()
        list.adapter = adapter
        (list.layoutManager as GridLayoutManager).spanSizeLookup = object :
            GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val row = adapter.rows.getOrNull(position) ?: return 1
                return if (row.type == TYPE_GROUP) 4 else 1
            }
        }
        root.addView(
            list,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.setPadding(
            Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 10f)
        )

        val newGroup = MaterialButton(this)
        newGroup.text = "New group"
        newGroup.setOnClickListener { createGroupDialog() }
        buttons.addView(
            newGroup,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Ui.dp(this@TabsActivity, 4f)
            }
        )

        val saved = MaterialButton(this)
        saved.text = "Saved groups"
        saved.setOnClickListener {
            startActivity(Intent(this, BookmarksActivity::class.java))
        }
        buttons.addView(
            saved,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@TabsActivity, 4f)
            }
        )
        root.addView(buttons)

        setContentView(root)
        attachDrag()

        if (TabsRepository.tabs.isEmpty()) {
            empty.visibility = View.VISIBLE
            list.visibility = View.GONE
        }
        reload()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    // ------------------------------------------------------------------ data

    private fun reload() {
        TabsRepository.load()
        val rows = ArrayList<Row>()
        TabsRepository.groups.forEach { group ->
            rows.add(Row(TYPE_GROUP, group, null))
            TabsRepository.tabsIn(group.id).forEach { tab -> rows.add(Row(TYPE_TAB, group, tab)) }
        }
        adapter.rows = rows
        adapter.notifyDataSetChanged()
        val isEmpty = TabsRepository.tabs.isEmpty()
        empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        list.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun indexInGroup(groupId: String, position: Int): Int {
        var index = 0
        for (i in 0 until position) {
            val row = adapter.rows.getOrNull(i) ?: continue
            if (row.type == TYPE_TAB && row.group.id == groupId) index++
        }
        return index
    }

    private fun attachDrag() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                val row = adapter.rows.getOrNull(viewHolder.bindingAdapterPosition) ?: return 0
                return if (row.type == TYPE_TAB) {
                    makeMovementFlags(
                        ItemTouchHelper.UP or ItemTouchHelper.DOWN or
                            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
                        0
                    )
                } else {
                    0
                }
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = adapter.rows.getOrNull(viewHolder.bindingAdapterPosition)
                    ?: return false
                val to = adapter.rows.getOrNull(target.bindingAdapterPosition) ?: return false
                if (from.type != TYPE_TAB || to.type != TYPE_TAB) return false
                if (from.tab?.id == to.tab?.id) return false
                dragFrom = from
                dragTo = to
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
    }

    /**
     * Applies a finished drag. Doing the change on drop (and not during the
     * drag) keeps the list consistent while the card is still moving.
     */
    private fun applyDrop() {
        val from = dragFrom
        val to = dragTo
        dragFrom = null
        dragTo = null
        if (from == null || to == null) return
        val tab = from.tab ?: return
        val targetTab = to.tab ?: return
        if (tab.id == targetTab.id) return
        if (from.group.id == to.group.id) {
            val targetIndex = adapter.rows
                .takeWhile { it != to }
                .count { it.type == TYPE_TAB && it.group.id == from.group.id }
            TabsRepository.moveTabInGroup(tab.id, targetIndex)
        } else {
            val targetCount = TabsRepository.tabsIn(to.group.id).size
            if (targetCount == 1) {
                val created = TabsRepository.createGroup(
                    from.group.name + " + " + to.group.name,
                    from.group.color
                )
                TabsRepository.moveTab(tab.id, created.id)
                TabsRepository.moveTab(targetTab.id, created.id)
                Ui.toast(this, "Created group \u201C" + created.name + "\u201D")
            } else {
                val error = TabsRepository.moveTab(tab.id, to.group.id)
                if (error != null) {
                    Ui.toast(this, error)
                } else {
                    Ui.toast(this, "Moved to \u201C" + to.group.name + "\u201D")
                }
            }
        }
        ChangeBus.tabsChanged()
        list.post { reload() }
    }

    // ---------------------------------------------------------------- actions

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
            com.omni.browser.data.ClosedTabsRepository.add(tab.url, tab.title, tab.groupId)
        }
        ChangeBus.tabsChanged()
        reload()
    }

    private fun openGroup(group: TabGroup) {
        if (TabsRepository.tabsIn(group.id).isEmpty()) {
            Ui.toast(this, "This group has no tabs yet")
            return
        }
        TabsRepository.selectGroup(group.id)
        ChangeBus.tabsChanged()
        finish()
    }

    private fun addTabTo(group: TabGroup) {
        val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        reload()
        finish()
    }

    private fun createGroupDialog() {
        Ui.input(this, "New tab group", "", "Group name") { name ->
            val group = TabsRepository.createGroup(name, Ui.GROUP_COLORS[0])
            val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
            TabsRepository.selectTab(tab.id)
            ChangeBus.tabsChanged()
            reload()
            finish()
        }
    }

    private fun showGroupMenu(group: TabGroup) {
        val options = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        options.add("Add a tab here")
        actions.add { addTabTo(group) }
        options.add("Open this group")
        actions.add { openGroup(group) }
        options.add(if (group.locked) "Unlock group" else "Lock group")
        actions.add {
            val error = TabsRepository.setGroupLocked(group.id, !group.locked)
            if (error != null) Ui.toast(this, error) else reload()
        }
        options.add("Rename group")
        actions.add {
            Ui.input(this, "Rename group", group.name, "Group name") { name ->
                val error = TabsRepository.renameGroup(group.id, name)
                if (error != null) Ui.toast(this, error) else reload()
            }
        }
        val others = TabsRepository.groups.filter { it.id != group.id }
        if (others.isNotEmpty()) {
            options.add("Merge into another group")
            actions.add {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Merge “${group.name}” into")
                    .setItems(others.map { it.name }.toTypedArray()) { _, which ->
                        val error = TabsRepository.mergeGroups(group.id, others[which].id)
                        if (error != null) Ui.toast(this, error)
                        ChangeBus.tabsChanged()
                        reload()
                    }
                    .show()
            }
        }
        options.add("Close every tab in this group")
        actions.add {
            Ui.confirm(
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
        MaterialAlertDialogBuilder(this)
            .setTitle(group.name)
            .setItems(options.toTypedArray()) { _, which -> actions[which].invoke() }
            .show()
    }

    // ----------------------------------------------------------------- views

    private inner class SwitcherAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        var rows: List<Row> = emptyList()

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = rows[position].type

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_GROUP) {
                GroupHolder(groupHeader())
            } else {
                TabHolder(tabCard())
            }
        }

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows.getOrNull(position) ?: return
            if (holder is GroupHolder) {
                val group = row.group
                holder.dot.background = Ui.rounded(group.color, Ui.dp(this@TabsActivity, 6f).toFloat())
                holder.name.text = group.name
                val count = TabsRepository.tabsIn(group.id).size
                holder.meta.text = "$count tab" + (if (count == 1) "" else "s") +
                    (if (group.locked) " · locked" else "") +
                    (if (group.incognito) " · incognito" else "")
                holder.root.setOnClickListener { openGroup(group) }
                holder.add.setOnClickListener { addTabTo(group) }
                holder.more.setOnClickListener { showGroupMenu(group) }
            } else if (holder is TabHolder) {
                val tab = row.tab ?: return
                val title = when {
                    SearchEngine.isHomeUrl(tab.url) -> "New tab"
                    tab.title.isNotBlank() -> tab.title
                    else -> Avatars.hostLabel(tab.url)
                }
                holder.title.text = title
                val active = tab.id == TabsRepository.activeTabId
                holder.card.background = Ui.roundedStroke(
                    if (active) Ui.withAlpha(ThemeManager.accentColor(), 40) else panel(),
                    if (active) ThemeManager.accentColor() else divider(),
                    Ui.dp(this@TabsActivity, if (active) 2f else 1f).toFloat(),
                    Ui.dp(this@TabsActivity, 12f).toFloat()
                )
                val thumb = Thumbnails.get(tab.id)
                if (thumb != null) {
                    holder.preview.setImageBitmap(thumb)
                    holder.preview.scaleType = ImageView.ScaleType.CENTER_CROP
                } else {
                    holder.preview.setImageDrawable(
                        Avatars.of(this@TabsActivity, title, 40)
                    )
                    holder.preview.scaleType = ImageView.ScaleType.CENTER
                }
                holder.icon.setImageDrawable(Favicons.drawable(this@TabsActivity, tab.url, 14))
                holder.card.setOnClickListener { openTab(tab) }
                holder.close.setOnClickListener { closeTab(tab) }
            }
        }
    }

    private inner class GroupHolder(val root: View) : RecyclerView.ViewHolder(root) {
        val dot: View = root.findViewById(R.id.groupDot)
        val name: TextView = root.findViewById(R.id.groupName)
        val meta: TextView = root.findViewById(R.id.groupMeta)
        val add: TextView = root.findViewById(R.id.groupAdd)
        val more: TextView = root.findViewById(R.id.btnGroupMore)
    }

    private inner class TabHolder(val card: View) : RecyclerView.ViewHolder(card) {
        val preview: ImageView = card.findViewById(R.id.tabPreview)
        val icon: ImageView = card.findViewById(R.id.tabIcon)
        val close: TextView = card.findViewById(R.id.tabClose)
        val title: TextView = card.findViewById(R.id.tabTitle)
    }

    private fun groupHeader(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(
            Ui.dp(this, 10f), Ui.dp(this, 14f), Ui.dp(this, 6f), Ui.dp(this, 6f)
        )
        val dot = View(this)
        dot.id = R.id.groupDot
        row.addView(dot, LinearLayout.LayoutParams(Ui.dp(this, 10f), Ui.dp(this, 10f)).apply {
            marginEnd = Ui.dp(this@TabsActivity, 8f)
        })
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val name = TextView(this)
        name.id = R.id.groupName
        name.textSize = 14f
        name.setTextColor(text())
        column.addView(name)
        val meta = TextView(this)
        meta.id = R.id.groupMeta
        meta.textSize = 11f
        meta.setTextColor(muted())
        column.addView(meta)
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val add = TextView(this)
        add.id = R.id.groupAdd
        add.text = "+"
        add.textSize = 18f
        add.gravity = Gravity.CENTER
        add.setTextColor(ThemeManager.accentColor())
        row.addView(add, LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)))
        val more = TextView(this)
        more.id = R.id.btnGroupMore
        more.text = "⋮"
        more.textSize = 17f
        more.gravity = Gravity.CENTER
        more.setTextColor(muted())
        row.addView(more, LinearLayout.LayoutParams(Ui.dp(this, 34f), Ui.dp(this, 34f)))
        return row
    }

    private fun tabCard(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.id = R.id.tabCard
        val params = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            RecyclerView.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(
            Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f)
        )
        card.layoutParams = params
        card.setPadding(
            Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 4f), Ui.dp(this, 6f)
        )

        val preview = FrameLayout(this)
        val image = ImageView(this)
        image.id = R.id.tabPreview
        image.scaleType = ImageView.ScaleType.CENTER_CROP
        image.setBackgroundColor(divider())
        preview.addView(
            image,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        val icon = ImageView(this)
        icon.id = R.id.tabIcon
        preview.addView(
            icon,
            FrameLayout.LayoutParams(Ui.dp(this, 16f), Ui.dp(this, 16f), Gravity.TOP or Gravity.START)
                .apply {
                    topMargin = Ui.dp(this@TabsActivity, 4f)
                    marginStart = Ui.dp(this@TabsActivity, 4f)
                }
        )
        val close = TextView(this)
        close.id = R.id.tabClose
        close.text = "×"
        close.textSize = 13f
        close.gravity = Gravity.CENTER
        close.setTextColor(Color.WHITE)
        close.background = Ui.rounded(0xAA000000.toInt(), Ui.dp(this, 10f).toFloat())
        preview.addView(
            close,
            FrameLayout.LayoutParams(Ui.dp(this, 20f), Ui.dp(this, 20f), Gravity.TOP or Gravity.END)
                .apply {
                    topMargin = Ui.dp(this@TabsActivity, 4f)
                    marginEnd = Ui.dp(this@TabsActivity, 4f)
                }
        )
        card.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 92f)
            ).apply {
                bottomMargin = Ui.dp(this@TabsActivity, 4f)
            }
        )

        val title = TextView(this)
        title.id = R.id.tabTitle
        title.textSize = 10.5f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(text())
        card.addView(title)

        card.elevation = Ui.dp(this, 1f).toFloat()
        return card
    }

    private fun background(): Int = if (ThemeManager.isNight()) 0xFF0E1116.toInt() else 0xFFF5F6FA.toInt()
    private fun panel(): Int = if (ThemeManager.isNight()) 0xFF1A1E26.toInt() else Color.WHITE
    private fun text(): Int = if (ThemeManager.isNight()) 0xFFE8EAEF.toInt() else 0xFF1B1D22.toInt()
    private fun muted(): Int = if (ThemeManager.isNight()) 0xFF9AA3B2.toInt() else 0xFF6B7280.toInt()
    private fun divider(): Int = if (ThemeManager.isNight()) 0xFF262B34.toInt() else 0xFFE6E8EE.toInt()

    private companion object {
        const val TYPE_GROUP = 0
        const val TYPE_TAB = 1
    }
}
