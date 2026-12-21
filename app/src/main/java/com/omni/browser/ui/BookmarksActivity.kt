package com.omni.browser.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.MainActivity
import com.omni.browser.R
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.GroupSnapshot
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.TabsRepository
import com.omni.browser.databinding.ActivityBookmarksBinding
import com.omni.browser.databinding.ItemBookmarkBinding
import com.omni.browser.databinding.ItemSectionBinding
import com.omni.browser.databinding.ItemSnapshotBinding
import com.omni.browser.data.Store
import com.omni.browser.util.Ui

class BookmarksActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBookmarksBinding
    private lateinit var adapter: BookmarksAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivityBookmarksBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        BookmarksRepository.load()
        TabsRepository.load()

        adapter = BookmarksAdapter(
            onBookmarkClick = { bookmark -> openUrl(bookmark.url) },
            onBookmarkMore = { bookmark, anchor -> showBookmarkMenu(bookmark, anchor) },
            onRestoreSnapshot = { snapshot -> restoreSnapshot(snapshot) },
            onDeleteSnapshot = { snapshot -> confirmDeleteSnapshot(snapshot) }
        )
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.hint.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.bookmarks, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_add_bookmark -> {
                addCurrentPage()
                return true
            }
            R.id.action_save_group -> {
                saveCurrentGroup()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun reload() {
        val rows = ArrayList<Row>()
        if (BookmarksRepository.bookmarks.isNotEmpty()) {
            rows.add(Row.Header("Bookmarks (${BookmarksRepository.bookmarks.size})"))
            BookmarksRepository.bookmarks.sortedByDescending { it.createdAt }.forEach {
                rows.add(Row.BookmarkRow(it))
            }
        }
        if (BookmarksRepository.snapshots.isNotEmpty()) {
            rows.add(Row.Header("Saved tab groups (${BookmarksRepository.snapshots.size})"))
            BookmarksRepository.snapshots.sortedByDescending { it.createdAt }.forEach {
                rows.add(Row.SnapshotRow(it))
            }
        }
        adapter.submit(rows)
        val isEmpty = rows.isEmpty()
        binding.empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.list.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    private fun addCurrentPage() {
        val tab = TabsRepository.activeTab()
        if (tab == null || tab.url.isBlank() || tab.url == SearchEngine.START_PAGE) {
            Ui.toast(this, "Open a page in the browser first")
            return
        }
        val bookmark = BookmarksRepository.add(tab.url, tab.title)
        if (bookmark == null) {
            Ui.toast(this, "Could not save this page")
        } else {
            ChangeBus.bookmarksChanged()
            Ui.toast(this, "Bookmarked")
            reload()
        }
    }

    private fun saveCurrentGroup() {
        val group = TabsRepository.activeGroup()
        if (group == null) {
            Ui.toast(this, "No active tab group")
            return
        }
        val snapshot = BookmarksRepository.bookmarkGroup(group.id)
        if (snapshot == null) {
            Ui.toast(this, "The current group has no tabs to save")
        } else {
            ChangeBus.bookmarksChanged()
            Ui.toast(this, "Saved group “${snapshot.name}” with ${snapshot.items.size} tabs")
            reload()
        }
    }

    private fun openUrl(url: String) {
        if (url.isBlank()) return
        val intent = Intent(this, MainActivity::class.java)
        intent.data = Uri.parse(url)
        startActivity(intent)
    }

    private fun showBookmarkMenu(bookmark: Bookmark, anchor: View) {
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        popup.menu.add("Open").setOnMenuItemClickListener {
            openUrl(bookmark.url)
            true
        }
        popup.menu.add("Edit").setOnMenuItemClickListener {
            editBookmark(bookmark)
            true
        }
        popup.menu.add("Delete").setOnMenuItemClickListener {
            BookmarksRepository.delete(bookmark.id)
            ChangeBus.bookmarksChanged()
            reload()
            true
        }
        popup.show()
    }

    private fun editBookmark(bookmark: Bookmark) {
        Ui.input(this, "Edit bookmark title", bookmark.title, "Title") { title ->
            if (title.isNotBlank()) {
                BookmarksRepository.update(bookmark.id, bookmark.url, title)
                ChangeBus.bookmarksChanged()
                reload()
            }
        }
    }

    private fun restoreSnapshot(snapshot: GroupSnapshot) {
        val error = BookmarksRepository.restoreSnapshot(snapshot.id)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        Ui.toast(this, "Restored “${snapshot.name}” with ${snapshot.items.size} tabs")
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun confirmDeleteSnapshot(snapshot: GroupSnapshot) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete saved group?")
            .setMessage("“${snapshot.name}” with ${snapshot.items.size} tabs will be removed from saved groups. Open tabs are not affected.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                BookmarksRepository.deleteSnapshot(snapshot.id)
                ChangeBus.bookmarksChanged()
                reload()
            }
            .show()
    }

    // ------------------------------------------------------------------ rows

    private sealed class Row {
        data class Header(val title: String) : Row()
        data class BookmarkRow(val bookmark: Bookmark) : Row()
        data class SnapshotRow(val snapshot: GroupSnapshot) : Row()
    }

    private class BookmarksAdapter(
        private val onBookmarkClick: (Bookmark) -> Unit,
        private val onBookmarkMore: (Bookmark, View) -> Unit,
        private val onRestoreSnapshot: (GroupSnapshot) -> Unit,
        private val onDeleteSnapshot: (GroupSnapshot) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val rows = ArrayList<Row>()

        fun submit(newRows: List<Row>) {
            rows.clear()
            rows.addAll(newRows)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is Row.Header -> TYPE_HEADER
            is Row.BookmarkRow -> TYPE_BOOKMARK
            is Row.SnapshotRow -> TYPE_SNAPSHOT
        }

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_HEADER -> HeaderHolder(ItemSectionBinding.inflate(inflater, parent, false))
                TYPE_SNAPSHOT -> SnapshotHolder(ItemSnapshotBinding.inflate(inflater, parent, false))
                else -> BookmarkHolder(ItemBookmarkBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Header -> (holder as HeaderHolder).bind(row.title)
                is Row.BookmarkRow -> (holder as BookmarkHolder).bind(row.bookmark)
                is Row.SnapshotRow -> (holder as SnapshotHolder).bind(row.snapshot)
            }
        }

        private inner class HeaderHolder(private val binding: ItemSectionBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(title: String) {
                binding.sectionTitle.text = title
            }
        }

        private inner class BookmarkHolder(private val binding: ItemBookmarkBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(bookmark: Bookmark) {
                binding.bookmarkTitle.text = bookmark.title
                binding.bookmarkUrl.text = Ui.shortUrl(bookmark.url)
                binding.bookmarkRow.setOnClickListener { onBookmarkClick(bookmark) }
                binding.bookmarkMore.setOnClickListener { onBookmarkMore(bookmark, binding.bookmarkMore) }
                binding.bookmarkRow.setOnLongClickListener {
                    onBookmarkMore(bookmark, binding.bookmarkMore)
                    true
                }
            }
        }

        private inner class SnapshotHolder(private val binding: ItemSnapshotBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(snapshot: GroupSnapshot) {
                binding.snapshotColor.backgroundTintList = ColorStateList.valueOf(snapshot.color)
                binding.snapshotName.text = snapshot.name
                val meta = StringBuilder()
                meta.append(snapshot.items.size)
                meta.append(if (snapshot.items.size == 1) " tab" else " tabs")
                meta.append(" · saved ").append(Ui.whenText(snapshot.createdAt))
                binding.snapshotMeta.text = meta.toString()
                binding.btnRestore.setOnClickListener { onRestoreSnapshot(snapshot) }
                binding.btnDeleteSnapshot.setOnClickListener { onDeleteSnapshot(snapshot) }
            }
        }

        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_BOOKMARK = 1
            private const val TYPE_SNAPSHOT = 2
        }
    }
}
