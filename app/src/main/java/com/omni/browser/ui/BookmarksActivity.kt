package com.omni.browser.ui

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.BaseActivity
import com.omni.browser.MainActivity
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.UiPrefs
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui

/**
 * Bookmark manager built like a file explorer: a four column grid of folders and
 * bookmarks, real folder nesting (paths such as "Work/Design"), sorting, bulk
 * selection with move and delete, and folder tiles drawn with a folder glyph.
 */
class BookmarksActivity : BaseActivity() {

    private lateinit var toolbar: MaterialToolbar
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var adapter: ManagerAdapter
    private lateinit var selectionBar: LinearLayout
    private lateinit var selectionLabel: TextView

    private var path: String = ""
    private var dragFrom: Row? = null
    private var dragTo: Row? = null
    private val selection = LinkedHashSet<String>()
    private var selecting = false

    private data class Row(val folder: String?, val bookmark: Bookmark?)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BookmarksRepository.load()
        UiPrefs.load()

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

        root.addView(actionRow(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        empty = TextView(this)
        empty.text = "This folder is empty.\nAdd a bookmark or a folder with the buttons above."
        empty.gravity = Gravity.CENTER
        empty.textSize = 13f
        empty.setTextColor(muted())
        empty.setPadding(Ui.dp(this, 24f), Ui.dp(this, 24f), Ui.dp(this, 24f), Ui.dp(this, 24f))
        empty.visibility = View.GONE
        root.addView(empty, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        list = RecyclerView(this)
        list.layoutManager = GridLayoutManager(this, 4)
        list.setPadding(Ui.dp(this, 6f), Ui.dp(this, 6f), Ui.dp(this, 6f), Ui.dp(this, 12f))
        list.clipToPadding = false
        adapter = ManagerAdapter()
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        selectionBar = LinearLayout(this)
        selectionBar.orientation = LinearLayout.HORIZONTAL
        selectionBar.gravity = Gravity.CENTER_VERTICAL
        selectionBar.setBackgroundColor(panel())
        selectionBar.setPadding(Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f))
        selectionBar.visibility = View.GONE

        selectionLabel = TextView(this)
        selectionLabel.textSize = 12f
        selectionLabel.setTextColor(text())
        selectionBar.addView(
            selectionLabel,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val moveButton = MaterialButton(this)
        moveButton.text = "Move"
        moveButton.setOnClickListener { moveSelection() }
        selectionBar.addView(moveButton)

        val deleteButton = MaterialButton(this)
        deleteButton.text = "Delete"
        deleteButton.setOnClickListener { deleteSelection() }
        selectionBar.addView(deleteButton)

        val cancelButton = MaterialButton(this)
        cancelButton.text = "Cancel"
        cancelButton.setOnClickListener { clearSelection() }
        selectionBar.addView(cancelButton)

        root.addView(selectionBar)
        setContentView(root)
        attachDrag()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selecting) {
                    clearSelection()
                    return
                }
                if (path.isNotEmpty()) {
                    path = BookmarksRepository.parentOf(path)
                    refresh()
                    return
                }
                finish()
            }
        })

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onSupportNavigateUp(): Boolean {
        if (selecting) {
            clearSelection()
            return true
        }
        if (path.isNotEmpty()) {
            path = BookmarksRepository.parentOf(path)
            refresh()
            return true
        }
        finish()
        return true
    }

    /**
     * Drag and drop: a bookmark dropped on a folder moves into it, a folder
     * dropped on another folder becomes its child, and a bookmark dropped on a
     * bookmark sets the manual order of the current folder.
     */
    private fun attachDrag() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int = makeMovementFlags(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or
                    ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
                0
            )

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = adapter.rows.getOrNull(viewHolder.bindingAdapterPosition) ?: return false
                val to = adapter.rows.getOrNull(target.bindingAdapterPosition) ?: return false
                if (from.folder == null && from.bookmark == null) return false
                if (to.folder == null && to.bookmark == null) return false
                if (from == to) return false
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
                applyDrag()
            }
        })
        helper.attachToRecyclerView(list)
    }

    private fun applyDrag() {
        val from = dragFrom
        val to = dragTo
        dragFrom = null
        dragTo = null
        if (from == null || to == null) return
        var changed = false
        if (from.bookmark != null && to.folder != null) {
            changed = BookmarksRepository.moveToFolder(from.bookmark.id, to.folder)
            Ui.toast(this, "Moved into “${BookmarksRepository.labelOf(to.folder)}”")
        } else if (from.folder != null && to.folder != null && from.folder != to.folder) {
            changed = BookmarksRepository.moveFolder(from.folder, to.folder)
            if (changed) Ui.toast(this, "“${BookmarksRepository.labelOf(from.folder)}” is now inside “${BookmarksRepository.labelOf(to.folder)}”")
        } else if (from.bookmark != null && to.bookmark != null) {
            val order = adapter.rows.mapNotNull { it.bookmark?.id }.toMutableList()
            val fromIndex = order.indexOf(from.bookmark.id)
            val toIndex = order.indexOf(to.bookmark.id)
            if (fromIndex >= 0 && toIndex >= 0) {
                order.add(toIndex, order.removeAt(fromIndex))
                BookmarksRepository.reorderFolder(path, order)
                changed = true
            }
        }
        if (changed) {
            ChangeBus.bookmarksChanged()
            list.post { refresh() }
        }
    }

    // ------------------------------------------------------------------ data

    private fun refresh() {
        BookmarksRepository.load()
        val folders = BookmarksRepository.childFolders(path)
        val bookmarks = BookmarksRepository.sortedIn(path)
        val rows = ArrayList<Row>()
        folders.forEach { folder -> rows.add(Row(folder, null)) }
        bookmarks.forEach { bookmark -> rows.add(Row(null, bookmark)) }
        adapter.rows = rows
        adapter.notifyDataSetChanged()
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
        toolbar.title = if (path.isEmpty()) "Bookmarks" else BookmarksRepository.labelOf(path)
        toolbar.subtitle = if (path.isEmpty()) {
            "${folders.size} folders · ${bookmarks.size} bookmarks · " + UiPrefs.labelFor(UiPrefs.sortMode(path))
        } else {
            "$path · ${bookmarks.size} bookmarks"
        }
        updateSelectionBar()
    }

    private fun updateSelectionBar() {
        if (selecting) {
            selectionBar.visibility = View.VISIBLE
            selectionLabel.text = if (selection.isEmpty()) {
                "Tap items to select"
            } else {
                "${selection.size} selected"
            }
        } else {
            selectionBar.visibility = View.GONE
        }
        adapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selecting = false
        selection.clear()
        updateSelectionBar()
    }

    private fun toggleSelection(bookmark: Bookmark) {
        selecting = true
        if (!selection.remove(bookmark.id)) selection.add(bookmark.id)
        updateSelectionBar()
    }

    private fun deleteSelection() {
        if (selection.isEmpty()) return
        val count = selection.size
        Ui.confirm(
            this,
            "Delete $count bookmarks?",
            "They are removed from this device.",
            "Delete"
        ) {
            BookmarksRepository.deleteMany(selection)
            ChangeBus.bookmarksChanged()
            clearSelection()
            refresh()
            Ui.toast(this, "Deleted $count bookmarks")
        }
    }

    private fun moveSelection() {
        if (selection.isEmpty()) return
        chooseFolder("Move ${selection.size} bookmarks to") { target ->
            val moved = BookmarksRepository.moveMany(selection, target)
            ChangeBus.bookmarksChanged()
            clearSelection()
            refresh()
            Ui.toast(this, "Moved $moved bookmarks")
        }
    }

    private fun chooseFolder(title: String, onPick: (String) -> Unit) {
        val folders = BookmarksRepository.allFolders()
        val labels = folders.map { folder ->
            val depth = folder.count { it == '/' }
            "   ".repeat(depth) + folder.substringAfterLast('/')
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which -> onPick(folders[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // --------------------------------------------------------------- actions

    private fun openUrl(url: String) {
        if (url.isBlank()) return
        val intent = Intent(this, MainActivity::class.java)
        intent.data = Uri.parse(url)
        startActivity(intent)
    }

    private fun addBookmark() {
        val folder = path.ifEmpty { BookmarksRepository.FOLDER_SPEED_DIAL }
        Panels.editBookmark(this, null, "", folder) {
            ChangeBus.bookmarksChanged()
            refresh()
        }
    }

    private fun addFolder() {
        Ui.input(this, "New folder", "", "Folder name") { name ->
            val created = BookmarksRepository.createFolder(path, name)
            if (created == null) {
                Ui.toast(this, "That folder already exists")
            } else {
                refresh()
                Ui.toast(this, "Folder created")
            }
        }
    }

    private fun selectAll() {
        selecting = true
        selection.clear()
        adapter.rows.forEach { row -> row.bookmark?.let { selection.add(it.id) } }
        if (selection.isEmpty()) {
            Ui.toast(this, "No bookmarks in this folder")
            selecting = false
        }
        updateSelectionBar()
    }

    private fun showSort() {
        val modes = UiPrefs.SORT_LABELS
        MaterialAlertDialogBuilder(this)
            .setTitle("Sort this folder")
            .setItems(modes.map { it.second }.toTypedArray()) { _, which ->
                UiPrefs.setSortMode(path, modes[which].first)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFolderMenu(folder: String) {
        val label = BookmarksRepository.labelOf(folder)
        val options = arrayListOf(
            "Open",
            "New folder inside",
            "Add a bookmark here",
            "Rename",
            "Move to another folder",
            "Delete folder"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(label)
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        path = folder
                        refresh()
                    }
                    1 -> Ui.input(this, "New folder in “$label”", "", "Folder name") { name ->
                        val created = BookmarksRepository.createFolder(folder, name)
                        if (created == null) Ui.toast(this, "That folder already exists") else refresh()
                    }
                    2 -> Panels.editBookmark(this, null, "", folder) {
                        ChangeBus.bookmarksChanged()
                        refresh()
                    }
                    3 -> Ui.input(this, "Rename folder", label, "Folder name") { name ->
                        if (BookmarksRepository.renameFolderPath(folder, name)) {
                            if (path.startsWith(folder)) path = BookmarksRepository.parentOf(folder)
                            refresh()
                        } else {
                            Ui.toast(this, "Could not rename that folder")
                        }
                    }
                    4 -> chooseFolder("Move “$label” into") { parent ->
                        if (BookmarksRepository.moveFolder(folder, parent)) {
                            refresh()
                            Ui.toast(this, "Folder moved")
                        } else {
                            Ui.toast(this, "Could not move that folder")
                        }
                    }
                    else -> Ui.confirm(
                        this,
                        "Delete “$label”?",
                        "The folder and everything inside it is deleted.",
                        "Delete"
                    ) {
                        BookmarksRepository.deleteFolderTree(folder)
                        ChangeBus.bookmarksChanged()
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun showBookmarkMenu(bookmark: Bookmark) {
        val options = arrayOf("Open", "Edit", "Move to folder…", "Copy link", "Select", "Delete")
        MaterialAlertDialogBuilder(this)
            .setTitle(bookmark.title.ifBlank { Ui.shortUrl(bookmark.url) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openUrl(bookmark.url)
                    1 -> Panels.editBookmark(this, bookmark, bookmark.url) {
                        ChangeBus.bookmarksChanged()
                        refresh()
                    }
                    2 -> chooseFolder("Move to") { target ->
                        BookmarksRepository.moveToFolder(bookmark.id, target)
                        ChangeBus.bookmarksChanged()
                        refresh()
                    }
                    3 -> {
                        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText("link", bookmark.url)
                        )
                        Ui.toast(this, "Link copied")
                    }
                    4 -> toggleSelection(bookmark)
                    else -> {
                        BookmarksRepository.delete(bookmark.id)
                        ChangeBus.bookmarksChanged()
                        refresh()
                    }
                }
            }
            .show()
    }

    // ----------------------------------------------------------------- views

    private fun actionRow(): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(Ui.dp(this, 8f), 0, Ui.dp(this, 8f), Ui.dp(this, 4f))
        row.addView(
            actionButton("＋ Bookmark") { addBookmark() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            actionButton("📁 Folder") { addFolder() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            actionButton("⇅ Sort") { showSort() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            actionButton("✓ Select") { selectAll() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return row
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView {
        val button = TextView(this)
        button.text = label
        button.textSize = 11f
        button.gravity = Gravity.CENTER
        button.setPadding(Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f))
        button.setTextColor(ThemeManager.accentColor())
        button.setOnClickListener { onClick() }
        return button
    }

    private inner class ManagerAdapter : RecyclerView.Adapter<CardHolder>() {

        var rows: List<Row> = emptyList()

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder = cardShell()

        override fun onBindViewHolder(holder: CardHolder, position: Int) {
            val row = rows.getOrNull(position) ?: return
            val folder = row.folder
            val bookmark = row.bookmark
            holder.check.visibility = View.GONE
            holder.overflow.visibility = if (selecting) View.GONE else View.VISIBLE
            if (folder != null) {
                holder.glyph.visibility = View.VISIBLE
                holder.glyph.text = "📁"
                holder.icon.visibility = View.GONE
                holder.title.text = BookmarksRepository.labelOf(folder)
                val kids = BookmarksRepository.childFolders(folder).size
                val items = BookmarksRepository.countIn(folder)
                holder.sub.text = "$items · $kids"
                holder.card.background = Ui.roundedStroke(
                    panel(), divider(), Ui.dp(this@BookmarksActivity, 1f).toFloat(),
                    Ui.dp(this@BookmarksActivity, 12f).toFloat()
                )
                holder.card.setOnClickListener {
                    path = folder
                    refresh()
                }
                holder.overflow.setOnClickListener { showFolderMenu(folder) }
            } else if (bookmark != null) {
                holder.glyph.visibility = View.GONE
                holder.icon.visibility = View.VISIBLE
                holder.icon.setImageDrawable(
                    Favicons.drawable(this@BookmarksActivity, bookmark.url, 26)
                )
                holder.title.text = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
                holder.sub.text = if (bookmark.nickname.isNotBlank()) bookmark.nickname
                else Ui.shortUrl(bookmark.url)
                val selected = selection.contains(bookmark.id)
                holder.check.visibility = if (selecting) View.VISIBLE else View.GONE
                holder.check.text = if (selected) "✓" else " "
                holder.card.background = Ui.roundedStroke(
                    if (selected) Ui.withAlpha(ThemeManager.accentColor(), 36) else panel(),
                    if (selected) ThemeManager.accentColor() else divider(),
                    Ui.dp(this@BookmarksActivity, if (selected) 2f else 1f).toFloat(),
                    Ui.dp(this@BookmarksActivity, 12f).toFloat()
                )
                holder.card.setOnClickListener {
                    if (selecting) toggleSelection(bookmark) else openUrl(bookmark.url)
                }
                holder.overflow.setOnClickListener { showBookmarkMenu(bookmark) }
            }
        }
    }

    private inner class CardHolder(
        val card: LinearLayout,
        val glyph: TextView,
        val icon: ImageView,
        val title: TextView,
        val sub: TextView,
        val check: TextView,
        val overflow: TextView
    ) : RecyclerView.ViewHolder(card)

    private fun cardShell(): CardHolder {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setPadding(Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f))
        card.background = Ui.roundedStroke(
            panel(), divider(), Ui.dp(this, 1f).toFloat(), Ui.dp(this, 12f).toFloat()
        )
        card.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            Ui.dp(this, 112f)
        ).apply {
            setMargins(
                Ui.dp(this@BookmarksActivity, 4f), Ui.dp(this@BookmarksActivity, 4f),
                Ui.dp(this@BookmarksActivity, 4f), Ui.dp(this@BookmarksActivity, 4f)
            )
        }

        val media = LinearLayout(this)
        media.orientation = LinearLayout.VERTICAL
        media.gravity = Gravity.CENTER
        val glyph = TextView(this)
        glyph.text = "📁"
        glyph.textSize = 26f
        media.addView(glyph)
        val icon = ImageView(this)
        icon.visibility = View.GONE
        media.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 30f), Ui.dp(this, 30f)))
        card.addView(
            media,
            LinearLayout.LayoutParams(Ui.dp(this, 40f), Ui.dp(this, 40f)).apply {
                bottomMargin = Ui.dp(this@BookmarksActivity, 4f)
            }
        )

        val title = TextView(this)
        title.textSize = 10.5f
        title.maxLines = 2
        title.gravity = Gravity.CENTER_HORIZONTAL
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(text())
        card.addView(title)

        val sub = TextView(this)
        sub.textSize = 9.5f
        sub.maxLines = 1
        sub.gravity = Gravity.CENTER_HORIZONTAL
        sub.setTextColor(muted())
        card.addView(sub)

        val check = TextView(this)
        check.textSize = 11f
        check.gravity = Gravity.CENTER
        check.setTextColor(Color.WHITE)
        check.background = Ui.rounded(ThemeManager.accentColor(), Ui.dp(this, 9f).toFloat())
        check.visibility = View.GONE
        card.addView(
            check,
            LinearLayout.LayoutParams(Ui.dp(this, 18f), Ui.dp(this, 18f)).apply {
                topMargin = Ui.dp(this@BookmarksActivity, 2f)
            }
        )
        val overflow = TextView(this)
        overflow.text = "⋮"
        overflow.textSize = 13f
        overflow.gravity = Gravity.END
        overflow.setTextColor(muted())
        overflow.setPadding(Ui.dp(this, 4f), 0, Ui.dp(this, 4f), 0)
        card.addView(
            overflow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 14f)
            )
        )
        return CardHolder(card, glyph, icon, title, sub, check, overflow)
    }

    private fun background(): Int = if (ThemeManager.isNight()) 0xFF0E1116.toInt() else 0xFFF5F6FA.toInt()
    private fun panel(): Int = if (ThemeManager.isNight()) 0xFF1A1E26.toInt() else Color.WHITE
    private fun text(): Int = if (ThemeManager.isNight()) 0xFFE8EAEF.toInt() else 0xFF1B1D22.toInt()
    private fun muted(): Int = if (ThemeManager.isNight()) 0xFF9AA3B2.toInt() else 0xFF6B7280.toInt()
    private fun divider(): Int = if (ThemeManager.isNight()) 0xFF262B34.toInt() else 0xFFE6E8EE.toInt()
}
