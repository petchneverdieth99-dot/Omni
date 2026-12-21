package com.omni.browser.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.R
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.BrowserTab
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.TabGroup
import com.omni.browser.data.TabsRepository
import com.omni.browser.databinding.ActivityTabsBinding
import com.omni.browser.databinding.ItemBrowserTabBinding
import com.omni.browser.databinding.ItemTabGroupBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui

class TabsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTabsBinding
    private lateinit var adapter: TabsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivityTabsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        TabsRepository.load()
        BookmarksRepository.load()

        adapter = TabsAdapter(
            onTabClick = { tab -> openTab(tab) },
            onTabClose = { tab -> closeTab(tab) },
            onTabLongClick = { tab -> moveTabDialog(tab) },
            onLockToggle = { group -> toggleLock(group) },
            onGroupMore = { group, anchor -> showGroupMenu(group, anchor) },
            onGroupClick = { group -> openGroup(group) },
            onTabAdd = { group -> addTabTo(group) }
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter

        binding.btnNewGroup.setOnClickListener { createGroupDialog() }
        binding.btnSavedGroups.setOnClickListener {
            startActivity(android.content.Intent(this, BookmarksActivity::class.java))
        }
        binding.empty.setOnClickListener { createGroupDialog() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun reload() {
        adapter.submit(buildRows())
        val isEmpty = TabsRepository.tabs.isEmpty()
        binding.empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.list.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun buildRows(): List<Row> {
        val rows = ArrayList<Row>()
        TabsRepository.groups.forEach { group ->
            rows.add(Row.Header(group, TabsRepository.tabsIn(group.id).size))
            TabsRepository.tabsIn(group.id).forEach { tab -> rows.add(Row.TabRow(tab, group)) }
        }
        return rows
    }

    private fun openTab(tab: BrowserTab) {
        TabsRepository.selectTab(tab.id)
        finish()
    }

    private fun openGroup(group: TabGroup) {
        val tabs = TabsRepository.tabsIn(group.id)
        if (tabs.isEmpty()) {
            Ui.toast(this, "This group has no tabs yet")
            return
        }
        TabsRepository.selectGroup(group.id)
        finish()
    }

    private fun addTabTo(group: TabGroup) {
        val tab = TabsRepository.addTab(group.id, com.omni.browser.data.SearchEngine.START_PAGE, "New tab")
        TabsRepository.selectTab(tab.id)
        reload()
        finish()
    }

    private fun closeTab(tab: BrowserTab) {
        val error = TabsRepository.closeTab(tab.id)
        if (error != null) {
            Ui.toast(this, error)
        } else {
            reload()
        }
    }

    private fun toggleLock(group: TabGroup) {
        val error = TabsRepository.setGroupLocked(group.id, !group.locked)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        reload()
        Ui.toast(
            this,
            if (group.locked) {
                "“${group.name}” locked. Its tabs cannot be closed or moved.\nA lock is a guard against accidents, not encryption."
            } else {
                "“${group.name}” unlocked."
            }
        )
    }

    private fun moveTabDialog(tab: BrowserTab) {
        val targets = TabsRepository.groups.filter { it.id != tab.groupId }
        if (targets.isEmpty()) {
            Ui.toast(this, "Create a second group first")
            return
        }
        val names = targets.map { "${it.name}${if (it.locked) " (locked)" else ""}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Move tab to group")
            .setItems(names) { _, which ->
                val error = TabsRepository.moveTab(tab.id, targets[which].id)
                if (error != null) Ui.toast(this, error) else {
                    reload()
                    Ui.toast(this, "Moved to “${targets[which].name}”")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createGroupDialog() {
        Ui.input(this, "New tab group", "", "Group name") { name ->
            if (name.isBlank()) {
                Ui.toast(this, "Please give the group a name")
                return@input
            }
            Ui.pickColor(this, Ui.GROUP_COLORS[0]) { color ->
                val group = TabsRepository.createGroup(name, color)
                TabsRepository.addTab(group.id, com.omni.browser.data.SearchEngine.START_PAGE, "New tab")
                ChangeBus.rulesChanged()
                reload()
            }
        }
    }

    private fun showGroupMenu(group: TabGroup, anchor: View) {
        val options = arrayListOf<String>()
        options.add(if (group.locked) "Unlock group" else "Lock group")
        options.add("Rename group")
        options.add("Change colour")
        options.add("Add tab to this group")
        options.add("Bookmark this group")
        options.add("Close all tabs in group")
        options.add("Delete group")

        MaterialAlertDialogBuilder(this)
            .setTitle(group.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> toggleLock(group)
                    1 -> renameGroup(group)
                    2 -> Ui.pickColor(this, group.color) { color ->
                        val error = TabsRepository.setGroupColor(group.id, color)
                        if (error != null) Ui.toast(this, error) else reload()
                    }
                    3 -> addTabTo(group)
                    4 -> bookmarkGroup(group)
                    5 -> {
                        val error = TabsRepository.closeAllInGroup(group.id)
                        if (error != null) Ui.toast(this, error) else reload()
                    }
                    6 -> confirmDeleteGroup(group)
                }
            }
            .show()
    }

    private fun renameGroup(group: TabGroup) {
        Ui.input(this, "Rename group", group.name, "Group name") { name ->
            val error = TabsRepository.renameGroup(group.id, name)
            if (error != null) Ui.toast(this, error) else reload()
        }
    }

    private fun bookmarkGroup(group: TabGroup) {
        if (group.locked) {
            Ui.toast(this, "Locked groups can still be bookmarked")
        }
        val snapshot = BookmarksRepository.bookmarkGroup(group.id)
        if (snapshot == null) {
            Ui.toast(this, "This group has no tabs to save")
        } else {
            ChangeBus.bookmarksChanged()
            Ui.toast(this, "Group saved. Restore it from Bookmarks → Saved groups.")
        }
    }

    private fun confirmDeleteGroup(group: TabGroup) {
        if (group.locked) {
            Ui.toast(this, "Group is locked — unlock it before deleting")
            return
        }
        Ui.confirm(
            this,
            "Delete “${group.name}”?",
            "All ${TabsRepository.tabsIn(group.id).size} tabs in this group will be closed. Bookmarks are not affected.",
            "Delete"
        ) {
            val error = TabsRepository.deleteGroup(group.id)
            if (error != null) Ui.toast(this, error) else reload()
        }
    }

    // ------------------------------------------------------------------ rows

    private sealed class Row {
        data class Header(val group: TabGroup, val tabCount: Int) : Row()
        data class TabRow(val tab: BrowserTab, val group: TabGroup) : Row()
    }

    private class TabsAdapter(
        private val onTabClick: (BrowserTab) -> Unit,
        private val onTabClose: (BrowserTab) -> Unit,
        private val onTabLongClick: (BrowserTab) -> Unit,
        private val onLockToggle: (TabGroup) -> Unit,
        private val onGroupMore: (TabGroup, View) -> Unit,
        private val onGroupClick: (TabGroup) -> Unit,
        private val onTabAdd: (TabGroup) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Row>()

        fun submit(newRows: List<Row>) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int =
            if (rows[position] is Row.Header) TYPE_HEADER else TYPE_TAB

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_HEADER) {
                HeaderHolder(ItemTabGroupBinding.inflate(inflater, parent, false))
            } else {
                TabHolder(ItemBrowserTabBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> (holder as HeaderHolder).bind(row)
                is Row.TabRow -> (holder as TabHolder).bind(row)
            }
        }

        private inner class HeaderHolder(private val binding: ItemTabGroupBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(row: Row.Header) {
                val group = row.group
                binding.groupColor.backgroundTintList = ColorStateList.valueOf(group.color)
                binding.groupName.text = group.name
                val meta = StringBuilder()
                meta.append(row.tabCount).append(if (row.tabCount == 1) " tab" else " tabs")
                meta.append(" · ").append(Ui.colorName(group.color))
                if (group.locked) meta.append(" · locked")
                binding.groupMeta.text = meta.toString()
                binding.btnLock.setImageResource(if (group.locked) R.drawable.ic_lock else R.drawable.ic_lock_open)
                binding.btnLock.contentDescription = if (group.locked) "Unlock group" else "Lock group"
                binding.btnLock.setOnClickListener { onLockToggle(group) }
                binding.groupRoot.setOnClickListener { onGroupClick(group) }
                binding.btnGroupMore.setOnClickListener { onGroupMore(group, binding.btnGroupMore) }
                binding.groupName.setOnLongClickListener {
                    onTabAdd(group)
                    true
                }
            }
        }

        private inner class TabHolder(private val binding: ItemBrowserTabBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(row: Row.TabRow) {
                val tab = row.tab
                binding.tabDot.backgroundTintList = ColorStateList.valueOf(row.group.color)
                val title = tab.title.ifBlank { tab.url.ifBlank { "New tab" } }
                binding.tabTitle.text = title
                binding.tabUrl.text = if (tab.url == com.omni.browser.data.SearchEngine.START_PAGE) {
                    "Start page"
                } else {
                    Ui.shortUrl(tab.url)
                }
                binding.btnCloseTab.setOnClickListener { onTabClose(tab) }
                binding.tabRow.setOnClickListener { onTabClick(tab) }
                binding.tabRow.setOnLongClickListener {
                    onTabLongClick(tab)
                    true
                }
            }
        }

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_TAB = 1
        }
    }
}
