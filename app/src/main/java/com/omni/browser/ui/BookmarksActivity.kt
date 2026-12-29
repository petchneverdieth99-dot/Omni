package com.omni.browser.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.view.ActionMode
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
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
import com.omni.browser.util.Thumbnails
import com.omni.browser.util.Ui
import java.text.DateFormat
import java.util.Date

/** What Copy or Cut took in the bookmark manager, kept until it is pasted. */
object BookmarkClipboard {

    enum class Mode { COPY, CUT }

    /** One thing in the clipboard: a folder path, or a bookmark id. */
    data class Item(val folder: String?, val bookmarkId: String?)

    var mode: Mode = Mode.COPY
        private set
    private val taken = ArrayList<Item>()

    fun put(newMode: Mode, items: List<Item>) {
        mode = newMode
        taken.clear()
        taken.addAll(items)
    }

    fun items(): List<Item> = taken.toList()

    fun isEmpty(): Boolean = taken.isEmpty()

    fun clear() {
        taken.clear()
    }
}

/**
 * The bookmark manager, built like a file manager (ZArchiver's model):
 *
 *  - a path bar: every folder above the current one is a tap target, back goes up one level;
 *  - a list or a grid, folders first, then bookmarks, sorted by the folder's sort mode;
 *  - a tap opens a folder or a bookmark; a long press selects, and while anything is selected
 *    an action bar carries Select all, Copy, Cut, Rename, Move to and Delete;
 *  - Copy and Cut fill an in-app clipboard that stays while you browse; a Paste bar appears in
 *    the folder you open, and Paste copies or moves what was taken there;
 *  - a folder that already exists in the destination asks: Replace, Keep both, or Skip;
 *  - Find filters the current folder and everything below it; the bottom bar holds New
 *    bookmark, New folder, Find, Sort and the list/grid switch.
 */
class BookmarksActivity : BaseActivity() {

    /** One line of the list: a folder (its path) or a bookmark. */
    private data class Row(val folder: String?, val bookmark: Bookmark?) {
        val key: String
            get() = bookmark?.let { "b:${it.id}" } ?: "f:${folder.orEmpty()}"
    }

    private class Holder(
        val root: LinearLayout,
        val glyph: TextView,
        val icon: ImageView,
        val title: TextView,
        val sub: TextView,
        val meta: TextView,
        val check: TextView,
        val menu: TextView,
        val preview: ImageView? = null
    ) : RecyclerView.ViewHolder(root)

    private lateinit var toolbar: MaterialToolbar
    private lateinit var pathBar: LinearLayout
    private lateinit var pathScroll: HorizontalScrollView
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private lateinit var pasteBar: LinearLayout
    private lateinit var pasteLabel: TextView
    private lateinit var viewButton: TextView
    private lateinit var adapter: ManagerAdapter
    private lateinit var dateFormat: DateFormat

    private var path = ""
    private var query = ""
    private var grid = false
    private var rows: List<Row> = emptyList()
    private var actionMode: ActionMode? = null
    private val selection = LinkedHashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BookmarksRepository.load()
        UiPrefs.load()
        grid = UiPrefs.gridView
        dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(ThemeManager.background())

        toolbar = MaterialToolbar(this)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        root.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))

        pathBar = LinearLayout(this)
        pathBar.orientation = LinearLayout.HORIZONTAL
        pathBar.gravity = Gravity.CENTER_VERTICAL
        pathScroll = HorizontalScrollView(this)
        pathScroll.isHorizontalScrollBarEnabled = false
        pathScroll.setBackgroundColor(ThemeManager.panel())
        pathScroll.setPadding(dp(6), dp(4), dp(6), dp(4))
        pathScroll.addView(pathBar)
        root.addView(
            pathScroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val body = FrameLayout(this)
        list = RecyclerView(this)
        list.clipToPadding = false
        list.setPadding(dp(6), dp(6), dp(6), dp(12))
        adapter = ManagerAdapter()
        list.adapter = adapter
        body.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        empty = TextView(this)
        empty.gravity = Gravity.CENTER
        empty.textSize = 13f
        empty.setTextColor(ThemeManager.muted())
        empty.setPadding(dp(24), dp(24), dp(24), dp(24))
        empty.visibility = View.GONE
        body.addView(
            empty,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        )
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        pasteBar = LinearLayout(this)
        pasteBar.orientation = LinearLayout.HORIZONTAL
        pasteBar.gravity = Gravity.CENTER_VERTICAL
        pasteBar.setBackgroundColor(ThemeManager.elevated())
        pasteBar.setPadding(dp(12), dp(4), dp(6), dp(4))
        pasteLabel = TextView(this)
        pasteLabel.textSize = 12f
        pasteLabel.setTextColor(ThemeManager.text())
        pasteBar.addView(pasteLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pasteBar.addView(actionButton("Paste") { pasteHere() })
        pasteBar.addView(actionButton("Cancel") {
            BookmarkClipboard.clear()
            refresh()
        })
        pasteBar.visibility = View.GONE
        root.addView(pasteBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(bottomBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
        applyLayoutManager()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onSupportNavigateUp(): Boolean {
        goBack()
        return true
    }

    /** Back: leaves the selection, then the search, then goes up one folder; at the top it closes. */
    private fun goBack() {
        when {
            actionMode != null -> endSelection()
            query.isNotEmpty() -> {
                query = ""
                refresh()
            }
            path.isNotEmpty() -> navigate(BookmarksRepository.parentOf(path))
            else -> finish()
        }
    }

    // ------------------------------------------------------------ navigation

    private fun navigate(target: String) {
        endSelection()
        query = ""
        path = target
        refresh()
        list.scrollToPosition(0)
    }

    // ------------------------------------------------------------------ data

    private fun refresh() {
        BookmarksRepository.load()
        // a folder that was deleted or moved away is left for its nearest parent that exists
        while (path.isNotEmpty() && !BookmarksRepository.folderExists(path)) {
            path = BookmarksRepository.parentOf(path)
        }
        rows = if (query.isNotEmpty()) searchRows() else folderRows()
        if (actionMode != null) {
            val keys = rows.map { it.key }.toHashSet()
            selection.retainAll(keys)
            if (selection.isEmpty()) endSelection()
        }
        adapter.notifyDataSetChanged()

        val folderCount = rows.count { it.bookmark == null }
        val bookmarkCount = rows.size - folderCount
        supportActionBar?.title = when {
            query.isNotEmpty() -> "Search"
            path.isEmpty() -> "Bookmarks"
            else -> BookmarksRepository.labelOf(path)
        }
        supportActionBar?.subtitle = if (query.isNotEmpty()) {
            "$folderCount folders · $bookmarkCount bookmarks found"
        } else {
            "$folderCount folders · $bookmarkCount bookmarks · " + UiPrefs.labelFor(UiPrefs.sortMode(path))
        }

        empty.text = when {
            query.isNotEmpty() -> "Nothing matches “$query”."
            else -> "This folder is empty.\nAdd a bookmark or a folder with the bar below."
        }
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE

        renderPath()
        renderPasteBar()
        viewButton.text = if (grid) "☰ List" else "▦ Grid"
        invalidateOptionsMenu()
        actionMode?.invalidate()
        actionMode?.title = "${selection.size} selected"
    }

    /** Children of the current folder: folders first, then bookmarks in the folder's order. */
    private fun folderRows(): List<Row> {
        val result = ArrayList<Row>()
        BookmarksRepository.childFolders(path).forEach { result.add(Row(it, null)) }
        BookmarksRepository.sortedIn(path).forEach { result.add(Row(null, it)) }
        return result
    }

    /** Find: matching folders and bookmarks in the current folder and every folder below it. */
    private fun searchRows(): List<Row> {
        val needle = query.lowercase()
        val prefix = if (path.isEmpty()) "" else "$path/"
        val result = ArrayList<Row>()
        BookmarksRepository.allFolders()
            .filter { folder ->
                (path.isEmpty() || folder.startsWith(prefix, true)) &&
                    BookmarksRepository.labelOf(folder).lowercase().contains(needle)
            }
            .forEach { result.add(Row(it, null)) }
        BookmarksRepository.bookmarksUnder(path)
            .filter { it.searchBlob().contains(needle) }
            .sortedBy { it.title.ifBlank { it.url }.lowercase() }
            .forEach { result.add(Row(null, it)) }
        return result
    }

    private fun exists(item: BookmarkClipboard.Item): Boolean {
        val folder = item.folder
        if (folder != null) return BookmarksRepository.folderExists(folder)
        val id = item.bookmarkId ?: return false
        return BookmarksRepository.bookmarks.any { it.id == id }
    }

    // ------------------------------------------------------------------ path

    private fun renderPath() {
        pathBar.removeAllViews()
        addCrumb("⌂ Bookmarks", "", current = path.isEmpty() && query.isEmpty())
        var built = ""
        path.split('/').forEach { segment ->
            built = if (built.isEmpty()) segment else "$built/$segment"
            addSeparator()
            addCrumb(segment, built, current = built == path && query.isEmpty())
        }
        if (query.isNotEmpty()) {
            addSeparator()
            val found = TextView(this)
            found.text = "Find “$query”"
            found.textSize = 13f
            found.setTypeface(Typeface.DEFAULT_BOLD)
            found.setTextColor(ThemeManager.text())
            found.setPadding(dp(6), dp(4), dp(6), dp(4))
            pathBar.addView(found)
        }
        pathScroll.post { pathScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    private fun addCrumb(label: String, target: String, current: Boolean) {
        val crumb = TextView(this)
        crumb.text = label
        crumb.textSize = 13f
        crumb.typeface = if (current) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        crumb.setTextColor(if (current) ThemeManager.text() else ThemeManager.accentColor())
        crumb.setPadding(dp(6), dp(4), dp(6), dp(4))
        crumb.setOnClickListener { navigate(target) }
        pathBar.addView(crumb)
    }

    private fun addSeparator() {
        val mark = TextView(this)
        mark.text = "›"
        mark.textSize = 14f
        mark.setTextColor(ThemeManager.muted())
        mark.setPadding(dp(2), 0, dp(2), 0)
        pathBar.addView(mark)
    }

    // ------------------------------------------------------------- clipboard

    private fun renderPasteBar() {
        val show = !BookmarkClipboard.isEmpty() && actionMode == null
        pasteBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            val count = BookmarkClipboard.items().size
            val verb = if (BookmarkClipboard.mode == BookmarkClipboard.Mode.COPY) "Copied" else "Cut"
            pasteLabel.text = "$verb $count ${if (count == 1) "item" else "items"} · paste into this folder"
        }
    }

    private fun pasteHere() {
        val items = BookmarkClipboard.items().filter { exists(it) }
        if (items.isEmpty()) {
            BookmarkClipboard.clear()
            refresh()
            Ui.toast(this, "Nothing left to paste")
            return
        }
        val copy = BookmarkClipboard.mode == BookmarkClipboard.Mode.COPY
        if (!copy) BookmarkClipboard.clear()
        transferItems(items, path, copy)
    }

    // ----------------------------------------------------------------- moves

    /** Copies or moves [items] into [target] (a folder path; "" is the top level). */
    private fun transferItems(items: List<BookmarkClipboard.Item>, target: String, copy: Boolean) {
        val ids = items.mapNotNull { it.bookmarkId }
        val folders = items.mapNotNull { it.folder }
        var done = 0
        if (ids.isNotEmpty()) {
            // bookmarks can only live in a folder: the top level means Speed dial
            done += if (copy) BookmarksRepository.copyMany(ids, target)
            else BookmarksRepository.moveMany(ids, target)
        }
        transferFolders(folders, 0, target, copy, done, 0) { moved, skipped ->
            ChangeBus.bookmarksChanged()
            refresh()
            val verb = if (copy) "Copied" else "Moved"
            val note = if (skipped > 0) " · $skipped skipped" else ""
            Ui.toast(this, "$verb $moved$note")
        }
    }

    /**
     * Moves or copies folders one after another, so each name clash can be answered before the
     * next folder is handled. [onDone] gets how many were transferred and how many were skipped.
     */
    private fun transferFolders(
        sources: List<String>,
        index: Int,
        target: String,
        copy: Boolean,
        done: Int,
        skipped: Int,
        onDone: (Int, Int) -> Unit
    ) {
        if (index >= sources.size) {
            onDone(done, skipped)
            return
        }
        val source = sources[index]
        val leaf = BookmarksRepository.labelOf(source)
        val destination = if (target.isEmpty()) leaf else "$target/$leaf"
        fun next(added: Boolean) {
            transferFolders(
                sources,
                index + 1,
                target,
                copy,
                done + if (added) 1 else 0,
                skipped + if (added) 0 else 1,
                onDone
            )
        }

        // never into itself, never into its own subtree, never over an ancestor of itself
        if (target == source || target.startsWith("$source/", true)) {
            next(false)
            return
        }
        if (!copy && destination.equals(source, true)) {
            next(false)
            return
        }
        if (destination.startsWith("$source/", true) || source.startsWith("$destination/", true)) {
            next(false)
            return
        }
        if (copy && destination.equals(source, true)) {
            next(BookmarksRepository.transferFolder(source, target, BookmarksRepository.uniqueFolderName(target, leaf), true))
            return
        }
        if (!BookmarksRepository.folderNameTaken(target, leaf)) {
            next(BookmarksRepository.transferFolder(source, target, leaf, copy))
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("“$leaf” is already here")
            .setMessage("This folder already has a folder with the same name. Replace it, keep both, or skip this one.")
            .setPositiveButton("Replace") { _, _ ->
                BookmarksRepository.deleteFolderTree(destination)
                next(BookmarksRepository.transferFolder(source, target, leaf, copy))
            }
            .setNeutralButton("Keep both") { _, _ ->
                val unique = BookmarksRepository.uniqueFolderName(target, leaf)
                next(BookmarksRepository.transferFolder(source, target, unique, copy))
            }
            .setNegativeButton("Skip") { _, _ -> next(false) }
            .setOnCancelListener { next(false) }
            .show()
    }

    private fun moveItems(items: List<BookmarkClipboard.Item>) {
        if (items.isEmpty()) return
        val hasFolders = items.any { it.folder != null }
        chooseFolder("Move ${items.size} ${if (items.size == 1) "item" else "items"} to", hasFolders) { target ->
            transferItems(items, target, copy = false)
        }
    }

    /** Asks for a folder. [topLevel] adds the top of the tree as a choice (folders can go there). */
    private fun chooseFolder(title: String, topLevel: Boolean, onPick: (String) -> Unit) {
        val folders = ArrayList<String>()
        if (topLevel) folders.add("")
        folders.addAll(BookmarksRepository.allFolders())
        val labels = folders.map { folder ->
            if (folder.isEmpty()) {
                "⌂ Top level"
            } else {
                val depth = folder.count { it == '/' }
                "   ".repeat(depth) + folder.substringAfterLast('/')
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which -> onPick(folders[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- delete

    private fun deleteItems(items: List<BookmarkClipboard.Item>) {
        if (items.isEmpty()) return
        val count = items.size
        Ui.confirm(
            this,
            "Delete $count ${if (count == 1) "item" else "items"}?",
            "Bookmarks, and the folders and bookmarks inside folders, are removed from this device.",
            "Delete"
        ) {
            val removed = BookmarksRepository.deleteMany(items.mapNotNull { it.bookmarkId })
            var folders = 0
            items.mapNotNull { it.folder }.forEach { folder ->
                if (BookmarksRepository.deleteFolderTree(folder)) folders++
            }
            ChangeBus.bookmarksChanged()
            refresh()
            Ui.toast(this, "Deleted ${removed + folders}")
        }
    }

    // ---------------------------------------------------------------- rename

    private fun renameItem(item: BookmarkClipboard.Item) {
        val bookmarkId = item.bookmarkId
        if (bookmarkId != null) {
            val bookmark = BookmarksRepository.bookmarks.firstOrNull { it.id == bookmarkId } ?: return
            Ui.input(this, "Rename bookmark", bookmark.title, "Title") { value ->
                if (BookmarksRepository.renameBookmark(bookmarkId, value)) {
                    ChangeBus.bookmarksChanged()
                    refresh()
                } else {
                    Ui.toast(this, "A bookmark needs a title")
                }
            }
            return
        }
        val folder = item.folder ?: return
        if (BookmarksRepository.isBuiltIn(folder)) {
            Ui.toast(this, "Built-in folders keep their names")
            return
        }
        Ui.input(this, "Rename folder", BookmarksRepository.labelOf(folder), "Folder name") { value ->
            renameFolder(folder, value)
        }
    }

    private fun renameFolder(folder: String, value: String) {
        val label = BookmarksRepository.labelOf(folder)
        val name = value.trim()
        if (name.isEmpty() || name == label) return
        if (!BookmarksRepository.renameFolderPath(folder, name)) {
            Ui.toast(this, "A folder with that name is already here")
            return
        }
        val parent = BookmarksRepository.parentOf(folder)
        val renamed = if (parent.isEmpty()) name else "$parent/$name"
        if (path == folder || path.startsWith("$folder/")) {
            path = renamed + path.substring(folder.length)
        }
        ChangeBus.bookmarksChanged()
        refresh()
    }

    // --------------------------------------------------------- creating items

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
                Ui.toast(this, "That folder already exists, or the name is not valid")
            } else {
                refresh()
                Ui.toast(this, "Folder created")
            }
        }
    }

    private fun findBookmarks() {
        Ui.input(this, "Find", query, "Title, address, nickname or folder") { value ->
            query = value.trim()
            refresh()
        }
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

    private fun toggleView() {
        grid = !grid
        UiPrefs.gridView = grid
        applyLayoutManager()
        refresh()
    }

    private fun applyLayoutManager() {
        list.layoutManager = if (grid) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        adapter.notifyDataSetChanged()
    }

    // ------------------------------------------------------------- selection

    private fun startSelection(key: String) {
        if (actionMode == null) {
            actionMode = startSupportActionMode(selectionCallback)
        }
        selection.add(key)
        refreshSelection()
    }

    private fun toggleSelection(key: String) {
        if (!selection.remove(key)) selection.add(key)
        if (selection.isEmpty()) endSelection() else refreshSelection()
    }

    private fun selectAll() {
        val keys = rows.map { it.key }
        if (keys.isEmpty()) {
            Ui.toast(this, "Nothing to select here")
            return
        }
        if (actionMode == null) {
            actionMode = startSupportActionMode(selectionCallback)
        }
        selection.clear()
        selection.addAll(keys)
        refreshSelection()
    }

    private fun refreshSelection() {
        actionMode?.title = "${selection.size} selected"
        actionMode?.invalidate()
        adapter.notifyDataSetChanged()
        renderPasteBar()
    }

    private fun endSelection() {
        val mode = actionMode
        actionMode = null
        selection.clear()
        mode?.finish()
        adapter.notifyDataSetChanged()
        renderPasteBar()
    }

    private fun selectedItems(): List<BookmarkClipboard.Item> = selection.mapNotNull { key ->
        when {
            key.startsWith("b:") -> BookmarkClipboard.Item(null, key.removePrefix("b:"))
            key.startsWith("f:") -> BookmarkClipboard.Item(key.removePrefix("f:"), null)
            else -> null
        }
    }

    private val selectionCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean {
            menu ?: return false
            menu.add(0, ACT_SELECT_ALL, 0, "Select all").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(0, ACT_COPY, 1, "Copy").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(0, ACT_CUT, 2, "Cut").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(0, ACT_RENAME, 3, "Rename").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(0, ACT_MOVE, 4, "Move to…").setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            menu.add(0, ACT_DELETE, 5, "Delete").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean {
            menu?.findItem(ACT_RENAME)?.isVisible = selection.size == 1
            return true
        }

        override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean {
            val id = item?.itemId ?: return false
            if (id == ACT_SELECT_ALL) {
                selectAll()
                return true
            }
            val items = selectedItems()
            endSelection()
            when (id) {
                ACT_COPY -> takeForClipboard(items, BookmarkClipboard.Mode.COPY)
                ACT_CUT -> takeForClipboard(items, BookmarkClipboard.Mode.CUT)
                ACT_RENAME -> items.singleOrNull()?.let { renameItem(it) }
                ACT_MOVE -> moveItems(items)
                ACT_DELETE -> deleteItems(items)
                else -> return false
            }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode?) {
            actionMode = null
            selection.clear()
            refresh()
        }
    }

    private fun takeForClipboard(items: List<BookmarkClipboard.Item>, mode: BookmarkClipboard.Mode) {
        if (items.isEmpty()) return
        BookmarkClipboard.put(mode, items)
        val verb = if (mode == BookmarkClipboard.Mode.COPY) "Copied" else "Cut"
        Ui.toast(this, "$verb ${items.size} · open a folder and tap Paste")
        refresh()
    }

    // ------------------------------------------------------------ item menus

    private fun showItemMenu(row: Row) {
        val bookmark = row.bookmark
        val item = if (bookmark != null) {
            BookmarkClipboard.Item(null, bookmark.id)
        } else {
            BookmarkClipboard.Item(row.folder, null)
        }
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        fun add(label: String, action: () -> Unit) {
            labels.add(label)
            actions.add(action)
        }
        if (bookmark != null) {
            add("Open") { openUrl(bookmark.url) }
        } else {
            add("Open") { navigate(row.folder.orEmpty()) }
        }
        add("Select") { startSelection(row.key) }
        if (bookmark != null) {
            add("Edit") {
                Panels.editBookmark(this, bookmark, bookmark.url) {
                    ChangeBus.bookmarksChanged()
                    refresh()
                }
            }
        }
        add("Rename") { renameItem(item) }
        add("Copy") { takeForClipboard(listOf(item), BookmarkClipboard.Mode.COPY) }
        add("Cut") { takeForClipboard(listOf(item), BookmarkClipboard.Mode.CUT) }
        add("Move to…") { moveItems(listOf(item)) }
        if (bookmark != null) {
            add("Copy link") { copyLink(bookmark.url) }
            if (query.isEmpty() && UiPrefs.sortMode(path) == UiPrefs.SORT_MANUAL) {
                add("Move up") { moveBookmark(bookmark.id, -1) }
                add("Move down") { moveBookmark(bookmark.id, 1) }
            }
        }
        add("Delete") { deleteItems(listOf(item)) }

        val title = bookmark?.let { b -> b.title.ifBlank { Ui.shortUrl(b.url) } }
            ?: BookmarksRepository.labelOf(row.folder.orEmpty())
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Manual order: moves a bookmark one place up or down in its folder. */
    private fun moveBookmark(id: String, step: Int) {
        val ids = BookmarksRepository.sortedIn(path).map { it.id }.toMutableList()
        val index = ids.indexOf(id)
        val target = index + step
        if (index < 0 || target < 0 || target >= ids.size) return
        java.util.Collections.swap(ids, index, target)
        BookmarksRepository.reorderFolder(path, ids)
        ChangeBus.bookmarksChanged()
        refresh()
    }

    private fun copyLink(url: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("link", url))
        Ui.toast(this, "Link copied")
    }

    private fun openUrl(url: String) {
        if (url.isBlank()) return
        val intent = Intent(this, MainActivity::class.java)
        intent.data = Uri.parse(url)
        startActivity(intent)
    }

    // ----------------------------------------------------------------- menus

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menu ?: return false
        menu.clear()
        menu.add(0, MENU_NEW_BOOKMARK, 0, "New bookmark")
        menu.add(0, MENU_NEW_FOLDER, 1, "New folder")
        menu.add(0, MENU_FIND, 2, "Find")
        menu.add(0, MENU_SORT, 3, "Sort")
        menu.add(0, MENU_VIEW, 4, if (grid) "List view" else "Grid view")
        menu.add(0, MENU_SELECT_ALL, 5, "Select all")
        menu.add(0, MENU_PASTE, 6, "Paste here").isVisible = !BookmarkClipboard.isEmpty()
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_NEW_BOOKMARK -> addBookmark()
            MENU_NEW_FOLDER -> addFolder()
            MENU_FIND -> findBookmarks()
            MENU_SORT -> showSort()
            MENU_VIEW -> toggleView()
            MENU_SELECT_ALL -> selectAll()
            MENU_PASTE -> pasteHere()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun bottomBar(): View {
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(ThemeManager.panel())
        bar.setPadding(dp(4), dp(2), dp(4), dp(2))
        val weight = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        bar.addView(actionButton("＋ Bookmark") { addBookmark() }, weight)
        bar.addView(actionButton("📁 Folder") { addFolder() }, weight)
        bar.addView(actionButton("⌕ Find") { findBookmarks() }, weight)
        bar.addView(actionButton("⇅ Sort") { showSort() }, weight)
        viewButton = actionButton("▦ Grid") { toggleView() }
        bar.addView(viewButton, weight)
        return bar
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView {
        val button = TextView(this)
        button.text = label
        button.textSize = 11f
        button.gravity = Gravity.CENTER
        button.setPadding(dp(4), dp(9), dp(4), dp(9))
        button.setTextColor(ThemeManager.accentColor())
        button.setOnClickListener { onClick() }
        return button
    }

    // ------------------------------------------------------------------ list

    private inner class ManagerAdapter : RecyclerView.Adapter<Holder>() {

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = if (grid) TYPE_GRID else TYPE_LIST

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            if (viewType == TYPE_GRID) gridHolder() else listHolder()

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = rows.getOrNull(position) ?: return
            bind(holder, row)
        }
    }

    private fun bind(holder: Holder, row: Row) {
        val selected = selection.contains(row.key)
        val isGrid = grid
        val bookmark = row.bookmark
        if (bookmark == null) {
            val folder = row.folder.orEmpty()
            holder.glyph.visibility = View.VISIBLE
            holder.glyph.text = "📁"
            holder.icon.visibility = View.GONE
            holder.preview?.visibility = View.GONE
            holder.title.text = BookmarksRepository.labelOf(folder)
            val kids = BookmarksRepository.childFolders(folder).size
            val items = BookmarksRepository.countIn(folder)
            holder.sub.text = when {
                query.isNotEmpty() -> folder
                isGrid -> "$items items · $kids folders"
                else -> "$items items · $kids folders"
            }
            holder.meta.text = ""
        } else {
            // 30.3: the title and the URL are always shown; the site logo sits beside them and
            // the grid card shows a saved picture of the page when there is one
            val shot = if (isGrid) Thumbnails.forUrl(this, bookmark.url) else null
            holder.glyph.visibility = View.GONE
            holder.icon.visibility = View.VISIBLE
            holder.title.text = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
            holder.sub.text = when {
                query.isNotEmpty() -> bookmark.folder
                else -> Ui.shortUrl(bookmark.url)
            }
            holder.meta.text = if (isGrid || bookmark.createdAt <= 0L) "" else dateFormat.format(Date(bookmark.createdAt))
            if (isGrid) {
                val preview = holder.preview
                if (shot != null && preview != null) {
                    preview.setImageBitmap(shot)
                    preview.visibility = View.VISIBLE
                    // a small logo in the corner of the picture
                    holder.icon.setImageDrawable(Favicons.drawable(this, bookmark.url, 22))
                    holder.icon.background = Ui.rounded(ThemeManager.panel(), dp(8).toFloat())
                    holder.icon.setPadding(dp(4), dp(4), dp(4), dp(4))
                    holder.icon.layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.START or Gravity.BOTTOM)
                        .apply { setMargins(dp(8), 0, 0, dp(8)) }
                } else {
                    // no picture yet: the logo is shown large on a tinted tile
                    preview?.setImageDrawable(null)
                    preview?.visibility = View.GONE
                    holder.icon.setImageDrawable(Favicons.drawable(this, bookmark.url, 40))
                    holder.icon.background = null
                    holder.icon.setPadding(0, 0, 0, 0)
                    holder.icon.layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
                }
            } else {
                holder.preview?.visibility = View.GONE
                holder.icon.background = null
                holder.icon.setPadding(0, 0, 0, 0)
                holder.icon.setImageDrawable(Favicons.drawable(this, bookmark.url, 26))
                holder.icon.layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)
            }
        }

        val accent = ThemeManager.accentColor()
        holder.check.visibility = if (isGrid && actionMode != null) View.VISIBLE else View.GONE
        holder.check.text = if (selected) "✓" else ""
        holder.menu.visibility = if (actionMode != null) View.GONE else View.VISIBLE
        if (isGrid) {
            holder.root.background = Ui.roundedStroke(
                if (selected) Ui.withAlpha(accent, 36) else ThemeManager.panel(),
                if (selected) accent else ThemeManager.outline(),
                dp(if (selected) 2 else 1).toFloat(),
                dp(12).toFloat()
            )
        } else {
            holder.root.background = if (selected) {
                Ui.roundedStroke(Ui.withAlpha(accent, 36), accent, dp(1).toFloat(), dp(10).toFloat())
            } else {
                null
            }
        }
        holder.root.setOnClickListener {
            when {
                actionMode != null -> toggleSelection(row.key)
                bookmark == null -> navigate(row.folder.orEmpty())
                else -> openUrl(bookmark.url)
            }
        }
        holder.root.setOnLongClickListener {
            startSelection(row.key)
            true
        }
        holder.menu.setOnClickListener { showItemMenu(row) }
    }

    private fun listHolder(): Holder {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(8), dp(8), dp(2), dp(8))
        row.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(2), dp(1), dp(2), dp(1)) }

        val media = FrameLayout(this)
        val glyph = TextView(this)
        glyph.text = "📁"
        glyph.textSize = 22f
        glyph.gravity = Gravity.CENTER
        media.addView(glyph, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val icon = ImageView(this)
        icon.visibility = View.GONE
        media.addView(icon, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        row.addView(media, LinearLayout.LayoutParams(dp(36), dp(36)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val title = TextView(this)
        title.textSize = 14f
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(ThemeManager.text())
        texts.addView(title)
        val sub = TextView(this)
        sub.textSize = 11f
        sub.maxLines = 1
        sub.ellipsize = android.text.TextUtils.TruncateAt.END
        sub.setTextColor(ThemeManager.muted())
        texts.addView(sub)
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) }
        )

        val meta = TextView(this)
        meta.textSize = 11f
        meta.maxLines = 1
        meta.setTextColor(ThemeManager.muted())
        meta.setPadding(dp(6), 0, dp(6), 0)
        row.addView(meta)

        // the check badge is a grid-only mark; the list shows selection as a tint
        val check = TextView(this)
        check.visibility = View.GONE

        val menu = TextView(this)
        menu.text = "⋮"
        menu.textSize = 18f
        menu.gravity = Gravity.CENTER
        menu.setTextColor(ThemeManager.muted())
        menu.setPadding(dp(10), dp(4), dp(10), dp(4))
        row.addView(menu)
        return Holder(row, glyph, icon, title, sub, meta, check, menu)
    }

    /**
     * 30.3: a bookmark or folder card for the 2-column grid. The top is a picture of the page
     * (or a tinted tile with the site logo when none is saved yet), then the title, then the URL.
     */
    private fun gridHolder(): Holder {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.clipToOutline = true
        card.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }

        val media = FrameLayout(this)
        media.setBackgroundColor(Ui.withAlpha(ThemeManager.accentColor(), 26))
        val preview = ImageView(this)
        preview.scaleType = ImageView.ScaleType.CENTER_CROP
        preview.visibility = View.GONE
        media.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val glyph = TextView(this)
        glyph.text = "📁"
        glyph.textSize = 34f
        glyph.gravity = Gravity.CENTER
        media.addView(glyph, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val icon = ImageView(this)
        icon.visibility = View.GONE
        media.addView(icon, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))

        val check = TextView(this)
        check.textSize = 11f
        check.gravity = Gravity.CENTER
        check.setTextColor(android.graphics.Color.WHITE)
        check.background = Ui.rounded(ThemeManager.accentColor(), dp(10).toFloat())
        check.visibility = View.GONE
        media.addView(check, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.END or Gravity.TOP).apply {
            setMargins(0, dp(6), dp(6), 0)
        })
        card.addView(media, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(104)))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(10), dp(8), dp(4), dp(10))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val title = TextView(this)
        title.textSize = 13f
        title.maxLines = 2
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setTextColor(ThemeManager.text())
        texts.addView(title)
        val sub = TextView(this)
        sub.textSize = 11f
        sub.maxLines = 1
        sub.ellipsize = android.text.TextUtils.TruncateAt.END
        sub.setTextColor(ThemeManager.muted())
        texts.addView(sub)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val meta = TextView(this)
        meta.visibility = View.GONE

        val menu = TextView(this)
        menu.text = "⋮"
        menu.textSize = 16f
        menu.gravity = Gravity.CENTER
        menu.setTextColor(ThemeManager.muted())
        menu.setPadding(dp(6), 0, dp(6), 0)
        row.addView(menu, LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return Holder(card, glyph, icon, title, sub, meta, check, menu, preview)
    }

    private fun dp(value: Int): Int = Ui.dp(this, value.toFloat())

    companion object {
        private const val TYPE_LIST = 0
        private const val TYPE_GRID = 1

        private const val MENU_NEW_BOOKMARK = 1
        private const val MENU_NEW_FOLDER = 2
        private const val MENU_FIND = 3
        private const val MENU_SORT = 4
        private const val MENU_VIEW = 5
        private const val MENU_SELECT_ALL = 6
        private const val MENU_PASTE = 7

        private const val ACT_SELECT_ALL = 101
        private const val ACT_COPY = 102
        private const val ACT_CUT = 103
        private const val ACT_RENAME = 104
        private const val ACT_MOVE = 105
        private const val ACT_DELETE = 106
    }
}
