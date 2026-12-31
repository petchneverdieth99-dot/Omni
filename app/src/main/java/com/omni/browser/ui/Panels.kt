package com.omni.browser.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.browser.PageZoom
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ClosedTabsRepository
import com.omni.browser.data.DownloadsRepository
import com.omni.browser.data.HistoryRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.SignInRepository
import com.omni.browser.data.SiteAppsRepository
import com.omni.browser.data.Store
import com.omni.browser.util.Avatars
import com.omni.browser.util.QrUtil
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.OfflineTranslation
import com.omni.browser.util.Translator
import com.omni.browser.util.Ui
import org.json.JSONArray
import org.json.JSONTokener
import java.io.File

/** All the sidebar panels and quick-action sheets used by the browser. */
object Panels {

    private class Sheet(val dialog: BottomSheetDialog, val content: LinearLayout)

    // ---------------------------------------------------------------- shared

    private fun isNight(): Boolean = ThemeManager.isNight()
    private fun onColor(): Int = ThemeManager.text()
    private fun mutedColor(): Int = ThemeManager.muted()
    private fun panelColor(): Int = ThemeManager.panel()
    private fun chipColor(): Int = ThemeManager.elevated()
    private fun dp(activity: Activity, value: Int): Int = Ui.dp(activity, value.toFloat())

    private fun createSheet(
        activity: Activity,
        title: String,
        subtitle: String,
        searchHint: String? = null,
        onSearch: ((String) -> Unit)? = null,
        menuItems: List<Pair<String, () -> Unit>>? = null
    ): Sheet {
        val dialog = BottomSheetDialog(activity)
        val root = LinearLayout(activity)
        root.orientation = LinearLayout.VERTICAL
        // 7.4: every panel is a card — round corners on all four sides.
        Ui.roundPanel(root, activity, 22f, 22f, panelColor())

        val header = LinearLayout(activity)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 6), dp(activity, 4))

        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL
        val titleView = Ui.label(activity, title.uppercase(), 15f, ThemeManager.accentColor(), bold = true)
        titleView.typeface = ThemeManager.headingTypeface()
        try {
            titleView.letterSpacing = 0.08f
        } catch (t: Throwable) {
            // cosmetic only
        }
        column.addView(titleView)
        if (subtitle.isNotBlank()) {
            column.addView(Ui.label(activity, subtitle, 11f, mutedColor()))
        }
        header.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // 30.2: the ⋮ menu sits on the header, just left of the ✕
        menuItems?.let { items ->
            val more = TextView(activity)
            more.text = "⋮"
            more.textSize = 18f
            more.gravity = Gravity.CENTER
            more.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 6))
            more.setTextColor(mutedColor())
            more.contentDescription = "More"
            more.setOnClickListener {
                val popup = android.widget.PopupMenu(activity, more)
                items.forEachIndexed { index, item -> popup.menu.add(0, index, index, item.first) }
                popup.setOnMenuItemClickListener { menuItem ->
                    items.getOrNull(menuItem.itemId)?.second?.invoke()
                    true
                }
                popup.show()
            }
            header.addView(more)
        }

        val close = TextView(activity)
        close.text = "✕"
        close.textSize = 15f
        close.gravity = Gravity.CENTER
        close.setPadding(dp(activity, 8), dp(activity, 6), dp(activity, 8), dp(activity, 6))
        close.setTextColor(mutedColor())
        close.setOnClickListener { dialog.dismiss() }
        header.addView(close)
        root.addView(header)

        // 12.0: the short neon rule under the title, the marker of the Cyberpunk 2077 windows
        if (ThemeManager.cyberpunk()) {
            val rule = View(activity)
            rule.setBackgroundColor(ThemeManager.accentColor())
            root.addView(rule, LinearLayout.LayoutParams(dp(activity, 56), dp(activity, 3)).apply {
                marginStart = dp(activity, 16)
                bottomMargin = dp(activity, 6)
            })
        }

        if (searchHint != null) {
            val searchField = EditText(activity)
            searchField.hint = searchHint
            searchField.textSize = 13f
            searchField.setSingleLine(true)
            searchField.background = Ui.rounded(chipColor(), dp(activity, 18).toFloat())
            searchField.setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
            searchField.setTextColor(onColor())
            searchField.setHintTextColor(mutedColor())
            searchField.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    onSearch?.invoke(s?.toString() ?: "")
                }
                override fun afterTextChanged(s: Editable?) {}
            })
            root.addView(
                searchField,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    leftMargin = dp(activity, 16)
                    rightMargin = dp(activity, 16)
                    topMargin = dp(activity, 4)
                    bottomMargin = dp(activity, 4)
                }
            )
        }

        val scroll = ScrollView(activity)
        scroll.isFillViewport = true
        val content = LinearLayout(activity)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 18))
        scroll.addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        dialog.setContentView(root)
        dialog.behavior.peekHeight = (activity.resources.displayMetrics.heightPixels * 0.78f).toInt()
        return Sheet(dialog, content)
    }

    private fun item(
        activity: Activity,
        title: String,
        subtitle: String,
        leading: Bitmap? = null,
        trailing: String? = null,
        onClick: (() -> Unit)? = null,
        onLongClick: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(activity, 6), dp(activity, 9), dp(activity, 6), dp(activity, 9))
        row.isClickable = onClick != null
        if (onClick != null || onLongClick != null) {
            row.background = Ui.roundedStroke(
                chipColor(), ThemeManager.alpha(ThemeManager.accentColor(), 18),
                dp(activity, 1).toFloat(), dp(activity, 12).toFloat()
            )
        }

        if (leading != null) {
            val image = ImageView(activity)
            image.setImageBitmap(leading)
            row.addView(image, LinearLayout.LayoutParams(dp(activity, 30), dp(activity, 30)).apply {
                marginEnd = dp(activity, 10)
            })
        }

        val texts = LinearLayout(activity)
        texts.orientation = LinearLayout.VERTICAL
        val titleView = Ui.label(activity, title.ifBlank { "(untitled)" }, 13.5f, onColor())
        titleView.maxLines = 1
        titleView.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(titleView)
        if (subtitle.isNotBlank()) {
            val subtitleView = Ui.label(activity, subtitle, 11f, mutedColor())
            subtitleView.maxLines = 2
            subtitleView.ellipsize = android.text.TextUtils.TruncateAt.END
            texts.addView(subtitleView)
        }
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (trailing != null) {
            val trail = TextView(activity)
            trail.text = trailing
            trail.textSize = 11.5f
            trail.setTextColor(ThemeManager.accentColor())
            trail.setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 4), dp(activity, 4))
            if (onLongClick != null) {
                trail.setOnClickListener { onLongClick.invoke() }
            }
            row.addView(trail)
        }

        if (onClick != null) row.setOnClickListener { onClick.invoke() }
        if (onLongClick != null) {
            row.setOnLongClickListener {
                onLongClick.invoke()
                true
            }
        }
        row.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(activity, 4) }
        return row
    }

    private fun button(activity: Activity, label: String, onClick: () -> Unit): View {
        val button = TextView(activity)
        button.text = label
        button.textSize = 12f
        button.gravity = Gravity.CENTER
        button.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8))
        button.setTextColor(ThemeManager.accentColor())
        button.typeface = ThemeManager.headingTypeface()
        button.background = Ui.roundedStroke(
            chipColor(), ThemeManager.alpha(ThemeManager.accentColor(), 60),
            dp(activity, 1).toFloat(), dp(activity, 14).toFloat()
        )
        button.setOnClickListener { onClick() }
        return button
    }

    private fun buttonRow(activity: Activity, buttons: List<Pair<String, () -> Unit>>): View {
        val row = LinearLayout(activity)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(activity, 6), 0, dp(activity, 6))
        buttons.forEach { (label, action) ->
            val button = TextView(activity)
            button.text = label
            button.textSize = 12f
            button.gravity = Gravity.CENTER
            button.setPadding(0, dp(activity, 10), 0, dp(activity, 10))
            button.setTextColor(ThemeManager.accentColor())
            button.background = Ui.roundedStroke(
                chipColor(), ThemeManager.alpha(ThemeManager.accentColor(), 40),
                dp(activity, 1).toFloat(), dp(activity, 10).toFloat()
            )
            button.setOnClickListener { action() }
            row.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(activity, 6)
            })
        }
        return row
    }

    private fun section(activity: Activity, text: String): View =
        Ui.label(activity, text.uppercase(), 10f, ThemeManager.accentColor(), bold = true).apply {
            typeface = ThemeManager.headingTypeface()
            try {
                letterSpacing = 0.18f
            } catch (t: Throwable) {
                // cosmetic only
            }
            setPadding(dp(activity, 6), dp(activity, 14), 0, dp(activity, 4))
        }

    private fun empty(activity: Activity, text: String): View =
        Ui.label(activity, text, 12f, mutedColor()).apply {
            setPadding(dp(activity, 8), dp(activity, 14), dp(activity, 8), dp(activity, 14))
        }

    private fun copyToClipboard(activity: Activity, label: String, text: String) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Ui.toast(activity, "Copied")
    }

    private fun shareText(activity: Activity, title: String, url: String) {
        try {
            val intent = Intent(Intent.ACTION_SEND)
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_SUBJECT, title)
            intent.putExtra(Intent.EXTRA_TEXT, url)
            Ui.startSafely(activity, Intent.createChooser(intent, "Share link"))
        } catch (t: Throwable) {
            Ui.toast(activity, "No app can share links")
        }
    }

    private fun avatar(activity: Activity, label: String): Bitmap? {
        return try {
            val drawable = Avatars.of(activity, label, 30)
            drawable.bitmap
        } catch (t: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------- bookmarks

    fun bookmarks(activity: Activity, onOpen: (String) -> Unit, onEdit: (Bookmark) -> Unit) {
        BookmarksRepository.load()
        var query = ""
        var render: () -> Unit = {}
        val sheet = createSheet(
            activity,
            "Bookmarks",
            "${BookmarksRepository.bookmarks.size} saved · ${BookmarksRepository.allFolders().size} folders",
            searchHint = "Search title, URL or nickname",
            onSearch = { value ->
                query = value
                render()
            }
        )
        render = {
            sheet.content.removeAllViews()
            val folders = BookmarksRepository.allFolders()
            var shown = 0
            folders.forEach { folder ->
                val items = BookmarksRepository.bookmarksIn(folder).filter {
                    query.isBlank() || it.searchBlob().contains(query.lowercase())
                }
                if (items.isEmpty()) return@forEach
                shown += items.size
                sheet.content.addView(section(activity, "$folder · ${items.size}"))
                items.forEach { bookmark ->
                    sheet.content.addView(
                        item(
                            activity,
                            bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) },
                            buildString {
                                append(Avatars.hostLabel(bookmark.url))
                                if (bookmark.nickname.isNotBlank()) append(" · ").append(bookmark.nickname)
                                if (bookmark.description.isNotBlank()) append(" · ").append(bookmark.description)
                            },
                            leading = avatar(activity, bookmark.title.ifBlank { bookmark.url }),
                            onClick = {
                                sheet.dialog.dismiss()
                                onOpen(bookmark.url)
                            },
                            onLongClick = { onEdit(bookmark) }
                        )
                    )
                }
            }
            if (shown == 0) {
                sheet.content.addView(
                    empty(activity, if (query.isBlank()) "No bookmarks yet" else "Nothing matches “$query”")
                )
            }
            sheet.content.addView(
                buttonRow(
                    activity,
                    listOf(
                        "Bookmark manager" to {
                            sheet.dialog.dismiss()
                            activity.startActivity(Intent(activity, BookmarksActivity::class.java))
                        },
                        "New folder" to {
                            Ui.input(activity, "New folder", "", "Folder name") { name ->
                                if (BookmarksRepository.addFolder(name)) {
                                    render()
                                    Ui.toast(activity, "Folder added")
                                } else {
                                    Ui.toast(activity, "That folder already exists")
                                }
                            }
                        }
                    )
                )
            )
        }
        render()
        sheet.dialog.show()
    }

    // ------------------------------------------------------------- sign-ins

    /**
     * 30.6: the sites the reader stays signed in to. Clearing history keeps them. Tap a site to
     * forget it: its cookies are removed and the next visit asks for the sign-in again.
     */
    fun signIns(activity: Activity) {
        SignInRepository.load()
        var render: () -> Unit = {}
        val sheet = createSheet(
            activity,
            "Saved sign-ins",
            "Clearing history does not sign you out of these sites"
        )
        render = {
            sheet.content.removeAllViews()
            val sites = SignInRepository.all()
            if (sites.isEmpty()) {
                sheet.content.addView(
                    empty(activity, "No saved sign-ins yet. A site appears here after you sign in to it.")
                )
            }
            sites.forEach { entry ->
                val used = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM)
                    .format(java.util.Date(entry.lastSeenAt))
                sheet.content.addView(
                    item(
                        activity,
                        entry.site,
                        "Last used $used",
                        onClick = {
                            Ui.confirm(
                                activity,
                                "Forget ${entry.site}?",
                                "You will need to sign in to ${entry.site} again.",
                                "Forget"
                            ) {
                                SignInRepository.forget(entry.site)
                                render()
                            }
                        }
                    )
                )
            }
        }
        render()
        sheet.dialog.show()
    }

    // ------------------------------------------------------------ ad blocking

    /** 30.3: the four ad-blocking levels for one site. */
    fun blockLevel(
        activity: Activity,
        site: String,
        current: com.omni.browser.data.BlockLevel,
        onPick: (com.omni.browser.data.BlockLevel) -> Unit
    ) {
        val sheet = createSheet(
            activity,
            "Ad blocking",
            "Only for $site. Other sites stay on Light."
        )
        com.omni.browser.data.BlockLevel.values().forEach { level ->
            sheet.content.addView(
                item(
                    activity,
                    level.label + if (level == com.omni.browser.data.BlockLevel.LIGHT) " (default)" else "",
                    level.blurb,
                    trailing = if (level == current) "On" else null,
                    onClick = {
                        sheet.dialog.dismiss()
                        onPick(level)
                    }
                )
            )
        }
        sheet.content.addView(
            Ui.label(
                activity,
                "If a page misbehaves, choose Off for this site. The page reloads with the new level.",
                11f,
                mutedColor()
            ).apply { setPadding(dp(activity, 4), dp(activity, 8), dp(activity, 4), dp(activity, 8)) }
        )
        sheet.dialog.show()
    }

    // --------------------------------------------------------------- history

    fun history(activity: Activity, onOpen: (String) -> Unit) {
        HistoryRepository.load()
        ClosedTabsRepository.load()
        var query = ""
        val selected = LinkedHashSet<String>()
        var selecting = false
        var render: () -> Unit = {}
        val selectedClosed = LinkedHashSet<String>()
        val sheet = createSheet(
            activity,
            "History",
            "${HistoryRepository.entries.size} visits · ${ClosedTabsRepository.entries.size} recently closed",
            searchHint = "Search history and closed tabs",
            onSearch = { value ->
                query = value
                render()
            },
            menuItems = listOf(
                "Select all" to {
                    selecting = true
                    HistoryRepository.search(query).take(200).forEach { selected.add(it.id) }
                    ClosedTabsRepository.entries.filter {
                        query.isBlank() || it.title.lowercase().contains(query.lowercase()) ||
                            it.url.lowercase().contains(query.lowercase())
                    }.take(30).forEach { selectedClosed.add(it.id) }
                    render()
                },
                "Clear history" to {
                    Ui.confirm(
                        activity,
                        "Clear history?",
                        "All ${HistoryRepository.entries.size} visits will be deleted.",
                        "Clear"
                    ) {
                        HistoryRepository.clear()
                        com.omni.browser.data.SearchHistoryRepository.clear()
                        render()
                    }
                },
                "Clear closed tabs" to {
                    ClosedTabsRepository.clear()
                    render()
                }
            )
        )

        fun selectionBar(): View {
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), dp(activity, 6))

            val label = Ui.label(
                activity,
                "${selected.size + selectedClosed.size} selected",
                11.5f,
                mutedColor()
            )
            row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(
                button(activity, "Delete") {
                    selected.forEach { id -> HistoryRepository.delete(id) }
                    selectedClosed.forEach { id -> ClosedTabsRepository.remove(id) }
                    val count = selected.size + selectedClosed.size
                    selected.clear()
                    selectedClosed.clear()
                    selecting = false
                    render()
                    Ui.toast(activity, "Deleted $count entries")
                }
            )
            row.addView(
                button(activity, "Cancel") {
                    selected.clear()
                    selectedClosed.clear()
                    selecting = false
                    render()
                }
            )
            return row
        }

        render = {
            sheet.content.removeAllViews()
            val closed = ClosedTabsRepository.entries.filter {
                query.isBlank() || it.title.lowercase().contains(query.lowercase()) ||
                    it.url.lowercase().contains(query.lowercase())
            }
            if (closed.isNotEmpty()) {
                sheet.content.addView(section(activity, "Recently closed · ${closed.size}"))
                closed.take(30).forEach { entry ->
                    val isSelected = selectedClosed.contains(entry.id)
                    val row = item(
                        activity,
                        (if (isSelected) "✓ " else "") + entry.title.ifBlank { Avatars.hostLabel(entry.url) },
                        Ui.whenText(entry.closedAt) + " · " + Avatars.hostLabel(entry.url),
                        leading = avatar(activity, entry.title.ifBlank { entry.url }),
                        trailing = if (selecting) null else "Reopen",
                        onClick = {
                            if (selecting) {
                                if (!selectedClosed.remove(entry.id)) selectedClosed.add(entry.id)
                                render()
                            } else {
                                sheet.dialog.dismiss()
                                onOpen(entry.url)
                            }
                        },
                        onLongClick = {
                            selecting = true
                            if (!selectedClosed.remove(entry.id)) selectedClosed.add(entry.id)
                            render()
                        }
                    )
                    sheet.content.addView(row)
                }
            }

            val visits = HistoryRepository.search(query).take(200)
            sheet.content.addView(section(activity, "Visits · ${visits.size}"))
            if (visits.isEmpty()) {
                sheet.content.addView(empty(activity, "No history yet"))
            }
            visits.forEach { entry ->
                val isSelected = selected.contains(entry.id)
                sheet.content.addView(
                    item(
                        activity,
                        (if (isSelected) "✓ " else "") + entry.title.ifBlank { Avatars.hostLabel(entry.url) },
                        Ui.whenText(entry.visitedAt) + " · " + Ui.shortUrl(entry.url),
                        leading = avatar(activity, entry.title.ifBlank { entry.url }),
                        trailing = null,
                        onClick = {
                            if (selecting) {
                                if (!selected.remove(entry.id)) selected.add(entry.id)
                                render()
                            } else {
                                sheet.dialog.dismiss()
                                onOpen(entry.url)
                            }
                        },
                        onLongClick = {
                            selecting = true
                            if (!selected.remove(entry.id)) selected.add(entry.id)
                            render()
                        }
                    )
                )
            }

            if (selecting) {
                sheet.content.addView(selectionBar())
            }
        }
        render()
        sheet.dialog.show()
    }

    // ------------------------------------------------------------- downloads

    /**
     * 30.3: downloads grouped by kind (images, video, audio, documents, archives, apps, other),
     * with filter chips. A tap opens the file; a long press offers Open, Share, Remove from
     * the list, or Delete file.
     */
    fun downloads(activity: Activity, onOpen: (DownloadOpen) -> Unit) {
        DownloadsRepository.load()
        var filter: com.omni.browser.data.DownloadCategory? = null
        var render: () -> Unit = {}
        val sheet = createSheet(activity, "Downloads", "${DownloadsRepository.entries.size} files")

        fun chip(text: String, selected: Boolean, onTap: () -> Unit): TextView =
            TextView(activity).apply {
                this.text = text
                textSize = 12f
                setTextColor(if (selected) Color.WHITE else ThemeManager.text())
                gravity = Gravity.CENTER
                setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
                background = if (selected) {
                    Ui.rounded(ThemeManager.accentColor(), dp(activity, 16).toFloat())
                } else {
                    Ui.roundedStroke(ThemeManager.panel(), ThemeManager.outline(), dp(activity, 1).toFloat(), dp(activity, 16).toFloat())
                }
                setOnClickListener { onTap() }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(activity, 6), 0) }
            }

        fun removeFile(entry: com.omni.browser.data.DownloadEntry) {
            try {
                val uri = DownloadsRepository.contentUri(activity, entry)
                val deleted = if (uri != null) activity.contentResolver.delete(uri, null, null) > 0 else false
                if (!deleted && entry.downloadId > 0) {
                    val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
                    manager?.remove(entry.downloadId)
                }
                DownloadsRepository.remove(entry.id)
                Ui.toast(activity, "File deleted")
            } catch (t: Throwable) {
                DownloadsRepository.remove(entry.id)
                Ui.toast(activity, "The file could not be deleted; it was removed from the list")
            }
        }

        fun actions(entry: com.omni.browser.data.DownloadEntry) {
            val labels = arrayOf("Open", "Share", "Remove from list", "Delete file")
            MaterialAlertDialogBuilder(activity)
                .setTitle(entry.fileName)
                .setItems(labels) { _, which ->
                    when (which) {
                        0 -> {
                            val uri = DownloadsRepository.contentUri(activity, entry)
                            if (uri == null) {
                                Ui.toast(activity, "This download is no longer available")
                            } else {
                                sheet.dialog.dismiss()
                                onOpen(DownloadOpen(entry.fileName, entry.mimeType, uri))
                            }
                        }
                        1 -> {
                            val uri = DownloadsRepository.contentUri(activity, entry)
                            if (uri == null) {
                                Ui.toast(activity, "This download is no longer available")
                            } else {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = entry.mimeType.ifBlank { "*/*" }
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                try {
                                    activity.startActivity(Intent.createChooser(send, entry.fileName))
                                } catch (t: Throwable) {
                                    Ui.toast(activity, "No app can share ${entry.fileName}")
                                }
                            }
                        }
                        2 -> {
                            DownloadsRepository.remove(entry.id)
                            render()
                        }
                        else -> MaterialAlertDialogBuilder(activity)
                            .setTitle("Delete ${entry.fileName}?")
                            .setMessage("The file is removed from this phone. This cannot be undone.")
                            .setPositiveButton("Delete") { _, _ ->
                                removeFile(entry)
                                render()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
                .show()
        }

        render = {
            sheet.content.removeAllViews()
            try {
                DownloadsRepository.refresh(activity)
            } catch (t: Throwable) {
                // ignore - status refresh is best effort
            }
            val all = DownloadsRepository.entries.toList()
            val chips = android.widget.HorizontalScrollView(activity)
            val chipRow = LinearLayout(activity)
            chipRow.orientation = LinearLayout.HORIZONTAL
            chipRow.setPadding(0, dp(activity, 4), 0, dp(activity, 8))
            chipRow.addView(chip("All ${all.size}", filter == null) {
                filter = null
                render()
            })
            com.omni.browser.data.DownloadCategory.values().forEach { category ->
                val count = all.count { com.omni.browser.data.DownloadCategory.of(it) == category }
                if (count == 0) return@forEach
                chipRow.addView(chip("${category.icon} ${category.label} $count", filter == category) {
                    filter = category
                    render()
                })
            }
            chips.isHorizontalScrollBarEnabled = false
            chips.addView(chipRow)
            sheet.content.addView(chips)

            val shown = all.filter { filter == null || com.omni.browser.data.DownloadCategory.of(it) == filter }
            if (all.isEmpty()) {
                sheet.content.addView(empty(activity, "Nothing downloaded yet"))
            } else if (shown.isEmpty()) {
                sheet.content.addView(empty(activity, "No files in this category"))
            }
            var shownGroup: com.omni.browser.data.DownloadCategory? = null
            shown.forEach { entry ->
                val category = com.omni.browser.data.DownloadCategory.of(entry)
                if (filter == null && category != shownGroup) {
                    shownGroup = category
                    sheet.content.addView(
                        Ui.label(
                            activity,
                            "${category.icon}  ${category.label}",
                            12f,
                            ThemeManager.accentColor(),
                            bold = true
                        ).apply { setPadding(dp(activity, 6), dp(activity, 10), 0, dp(activity, 2)) }
                    )
                }
                val size = if (entry.sizeBytes > 0) " · ${entry.sizeBytes / 1024} KB" else ""
                sheet.content.addView(
                    item(
                        activity,
                        entry.fileName,
                        "${entry.status}$size · ${Ui.shortUrl(entry.url)}",
                        onClick = {
                            val uri = DownloadsRepository.contentUri(activity, entry)
                            if (uri == null) {
                                Ui.toast(activity, "This download is no longer available")
                            } else {
                                sheet.dialog.dismiss()
                                onOpen(DownloadOpen(entry.fileName, entry.mimeType, uri))
                            }
                        },
                        onLongClick = { actions(entry) }
                    )
                )
            }
            sheet.content.addView(
                buttonRow(
                    activity,
                    listOf(
                        "Refresh" to { render() },
                        "Clear list" to {
                            DownloadsRepository.clear()
                            render()
                        }
                    )
                )
            )
        }
        render()
        sheet.dialog.show()
    }

    data class DownloadOpen(val fileName: String, val mimeType: String, val uri: Uri)

    // --------------------------------------------------------------- (notes gone)
    // 7.2: the Notes panel was removed with its sidebar row. The repository and the
    // backup entry stay, so notes a reader already saved are still in their backup
    // and are restored — there is simply no UI for them any more.

    // ------------------------------------------------------ 5.0: video downloader

    data class VideoEntry(
        val title: String,
        val poster: String,
        val duration: Int,
        val width: Int,
        val height: Int,
        val sources: List<String>,
        val bytes: Long = 0L
    )

    /**
     * The 5.0 video downloader: it lists what the page really plays, with a
     * poster, a title, the resolution and, per quality, an estimated file size.
     */
    fun videos(
        activity: Activity,
        webView: WebView?,
        sniffed: List<com.omni.browser.browser.MediaSniffer.Found> = emptyList(),
        onDownload: (url: String, name: String) -> Unit
    ) {
        val sheet = createSheet(activity, "Video downloader", "Looking for video on this page")
        if (webView == null) {
            sheet.content.addView(empty(activity, "Open a page with a video first"))
            sheet.dialog.show()
            return
        }
        sheet.dialog.show()
        val thread = Thread {
            val raw = evaluateBlocking(activity, webView)
            val entries = parseVideoEntries(raw).toMutableList()
            // 12.0: the streams the page requested while it loaded, which the page scan can miss
            val known = HashSet<String>()
            entries.forEach { known.addAll(it.sources) }
            sniffed.forEach { found ->
                if (known.add(found.url)) {
                    val name = found.url.substringBefore('?').substringAfterLast('/').ifBlank { "Video" }
                    entries.add(
                        VideoEntry(
                            title = name,
                            poster = "",
                            duration = 0,
                            width = 0,
                            height = 0,
                            sources = listOf(found.url),
                            bytes = 0L
                        )
                    )
                }
            }
            activity.runOnUiThread { renderVideos(activity, sheet, entries, onDownload) }
        }
        thread.start()
    }

    /** evaluateJavascript is async; this blocks the worker until it answers. */
    private fun evaluateBlocking(activity: Activity, webView: WebView): String {
        val latch = java.util.concurrent.CountDownLatch(1)
        val holder = arrayOf("[]")
        activity.runOnUiThread {
            try {
                webView.evaluateJavascript(com.omni.browser.browser.VideoScanner.SCRIPT) { result ->
                    holder[0] = result ?: "[]"
                    latch.countDown()
                }
            } catch (t: Throwable) {
                latch.countDown()
            }
        }
        latch.await(6, java.util.concurrent.TimeUnit.SECONDS)
        return holder[0]
    }

    private fun parseVideoEntries(raw: String): List<VideoEntry> {
        val list = ArrayList<VideoEntry>()
        val decoded = try {
            val parsed = JSONTokener(raw).nextValue()
            parsed as? String ?: ""
        } catch (t: Throwable) {
            ""
        }
        if (decoded.isBlank() || decoded == "null") return list
        try {
            val array = JSONArray(decoded)
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val sources = ArrayList<String>()
                val srcArray = o.optJSONArray("sources")
                if (srcArray != null) {
                    for (s in 0 until srcArray.length()) {
                        val value = srcArray.optString(s)
                        if (value.startsWith("http")) sources.add(value)
                    }
                }
                if (sources.isEmpty()) continue
                // 6.0: a file size the panel can actually show, measured with HEAD
                var bytes = 0L
                for (source in sources.take(2)) {
                    val measured = com.omni.browser.util.VideoProbe.contentLength(source)
                    if (measured > bytes) bytes = measured
                }
                list.add(
                    VideoEntry(
                        title = o.optString("title", "Video"),
                        poster = o.optString("poster", ""),
                        duration = o.optInt("duration", 0),
                        width = o.optInt("width", 0),
                        height = o.optInt("height", 0),
                        sources = sources,
                        bytes = bytes
                    )
                )
            }
        } catch (t: Throwable) {
            return list
        }
        return list
    }

    private fun renderVideos(
        activity: Activity,
        sheet: Sheet,
        entries: List<VideoEntry>,
        onDownload: (url: String, name: String) -> Unit
    ) {
        sheet.content.removeAllViews()
        if (entries.isEmpty()) {
            sheet.content.addView(
                empty(
                    activity,
                    "No video found yet. Start the video, then open this panel again — " +
                        "most sites only create the stream while it plays."
                )
            )
            return
        }
        entries.forEach { entry ->
            val card = LinearLayout(activity)
            card.orientation = LinearLayout.HORIZONTAL
            card.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8))
            card.background = Ui.roundedStroke(
                chipColor(), ThemeManager.alpha(ThemeManager.accentColor(), 30),
                dp(activity, 1).toFloat(), dp(activity, 14).toFloat()
            )
            card.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 8) }

            val poster = ImageView(activity)
            poster.scaleType = ImageView.ScaleType.CENTER_CROP
            poster.setBackgroundColor(ThemeManager.elevated())
            poster.setImageDrawable(Avatars.of(activity, entry.title, 64))
            card.addView(poster, LinearLayout.LayoutParams(dp(activity, 96), dp(activity, 64)).apply {
                marginEnd = dp(activity, 10)
            })
            if (entry.poster.startsWith("http")) {
                loadPoster(poster, entry.poster)
            }

            val column = LinearLayout(activity)
            column.orientation = LinearLayout.VERTICAL
            val title = Ui.label(activity, entry.title.ifBlank { "Video" }, 13f, onColor(), bold = true)
            title.maxLines = 2
            title.ellipsize = android.text.TextUtils.TruncateAt.END
            column.addView(title)

            val facts = ArrayList<String>()
            if (entry.height > 0) facts.add(entry.height.toString() + "p")
            if (entry.width > 0) facts.add(entry.width.toString() + "×" + entry.height)
            if (entry.duration > 0) facts.add(formatDuration(entry.duration))
            if (entry.bytes > 0) facts.add(com.omni.browser.util.VideoProbe.humanSize(entry.bytes))
            facts.add(if (entry.sources.firstOrNull().orEmpty().contains(".m3u8")) "HLS" else "MP4")
            column.addView(Ui.label(activity, facts.joinToString(" · "), 11f, mutedColor()))

            card.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            // the download button lives on the right edge of the card
            val downloadButton = TextView(activity)
            downloadButton.text = "Download"
            downloadButton.textSize = 11.5f
            downloadButton.gravity = Gravity.CENTER
            downloadButton.setPadding(dp(activity, 12), dp(activity, 9), dp(activity, 12), dp(activity, 9))
            downloadButton.setTextColor(ThemeManager.INK)
            downloadButton.background = Ui.rounded(ThemeManager.accentColor(), dp(activity, 14).toFloat())
            downloadButton.setOnClickListener {
                showQualities(activity, sheet, entry, onDownload)
            }
            card.addView(downloadButton, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(activity, 8); gravity = Gravity.CENTER_VERTICAL })

            sheet.content.addView(card)
        }
        sheet.content.addView(
            Ui.label(
                activity,
                "Every video is saved as MP4 in Movies/Omni. Sizes are estimates for streams. DRM-protected streams cannot be saved.",
                10.5f,
                mutedColor()
            ).apply { setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), 0) }
        )
    }

    private fun loadPoster(view: ImageView, url: String) {
        Thread {
            try {
                val connection = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Chrome/125.0.0.0 Mobile Safari/537.36"
                    )
                }
                val bytes = connection.inputStream.use { it.readBytes() }
                connection.disconnect()
                val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@Thread
                view.post { view.setImageBitmap(bitmap) }
            } catch (t: Throwable) {
                // the generated avatar stays
            }
        }.start()
    }

    private fun formatDuration(seconds: Int): String {
        val minutes = seconds / 60
        val rest = seconds % 60
        return String.format(java.util.Locale.US, "%d:%02d", minutes, rest)
    }

    private fun showQualities(
        activity: Activity,
        sheet: Sheet,
        entry: VideoEntry,
        onDownload: (url: String, name: String) -> Unit
    ) {
        sheet.content.removeAllViews()
        val back = Ui.label(activity, "← Back", 12f, ThemeManager.accentColor())
        back.setPadding(dp(activity, 4), dp(activity, 8), dp(activity, 4), dp(activity, 8))
        back.setOnClickListener { sheet.dialog.dismiss() }
        sheet.content.addView(back)
        sheet.content.addView(section(activity, entry.title.ifBlank { "Video" }))

        val loading = Ui.label(activity, "Reading the available qualities…", 12f, mutedColor())
        loading.setPadding(dp(activity, 4), dp(activity, 10), dp(activity, 4), dp(activity, 10))
        sheet.content.addView(loading)

        Thread {
            val variants = ArrayList<com.omni.browser.browser.VideoScanner.Variant>()
            entry.sources.forEach { source ->
                runCatching { variants.addAll(com.omni.browser.util.VideoProbe.probe(source, entry.duration)) }
            }
            activity.runOnUiThread {
                loading.visibility = View.GONE
                if (variants.isEmpty()) {
                    sheet.content.addView(empty(activity, "This page did not expose a downloadable quality"))
                    return@runOnUiThread
                }
                variants.distinctBy { it.label + it.url }.forEach { variant ->
                    val size = if (variant.bytes > 0) {
                        com.omni.browser.util.VideoProbe.humanSize(variant.bytes)
                    } else {
                        val measured = com.omni.browser.util.VideoProbe.contentLength(variant.url)
                        if (measured > 0) com.omni.browser.util.VideoProbe.humanSize(measured) else "size unknown"
                    }
                    sheet.content.addView(
                        item(
                            activity,
                            variant.label,
                            size + " · " + if (variant.url.contains(".m3u8")) "HLS stream" else "file",
                            trailing = "Download",
                            onClick = {
                                sheet.dialog.dismiss()
                                val base = entry.title.ifBlank { "video" }
                                // 6.0: one format for everything the panel saves
                                val suffix = ".mp4"
                                onDownload(variant.url, base + " " + variant.label + suffix)
                            }
                        )
                    )
                }
            }
        }.start()
    }

    // --------------------------------------------------------- translate

    /**
     * 25.0: one list of languages for both slots. With [auto] the first entry is "Auto detect"
     * (the empty code); [onPick] gets the code the reader chose.
     */
    private fun pickLanguage(
        activity: Activity,
        title: String,
        auto: Boolean,
        current: String,
        onPick: (String) -> Unit
    ) {
        val options = (if (auto) listOf("" to "Auto detect") else emptyList()) + OfflineTranslation.languages()
        val checked = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                onPick(options[which].first)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun translate(
        activity: Activity,
        pageUrl: String?,
        onOpenUrl: (String) -> Unit,
        onTranslatePage: ((String) -> Unit)? = null,
        onShowOriginal: (() -> Unit)? = null
    ) {
        var target = SettingsRepository.translateTarget
        var source = SettingsRepository.translateSource
        var render: () -> Unit = {}
        val sheet = createSheet(activity, "Translate", "Pick the page language and the language to translate into")
        render = {
            sheet.content.removeAllViews()
            sheet.content.addView(section(activity, "Languages"))
            sheet.content.addView(
                item(
                    activity,
                    "From · " + Translator.sourceLabel(source),
                    "Auto detect finds the language of the page",
                    onClick = {
                        pickLanguage(activity, "Translate from", true, source) { picked ->
                            source = picked
                            SettingsRepository.translateSource = picked
                            SettingsRepository.save()
                            render()
                        }
                    }
                )
            )
            sheet.content.addView(
                item(
                    activity,
                    "Into · " + Translator.labelFor(target),
                    "Tap to change the language to translate into",
                    onClick = {
                        pickLanguage(activity, "Translate into", false, target) { picked ->
                            target = picked
                            SettingsRepository.translateTarget = picked
                            SettingsRepository.save()
                            render()
                        }
                    }
                )
            )
            if (source.isNotBlank()) {
                sheet.content.addView(
                    item(
                        activity,
                        "Swap languages",
                        "Translate the other way round",
                        onClick = {
                            val oldSource = source
                            source = target
                            target = oldSource
                            SettingsRepository.translateSource = source
                            SettingsRepository.translateTarget = target
                            SettingsRepository.save()
                            render()
                        }
                    )
                )
            }

            sheet.content.addView(section(activity, "Page"))
            sheet.content.addView(
                item(
                    activity,
                    "Translate this page",
                    if (pageUrl != null && pageUrl.startsWith("http")) {
                        "Stays in this tab · no copy, no captcha wall"
                    } else {
                        "Open a website first"
                    },
                    onClick = {
                        if (pageUrl == null || !pageUrl.startsWith("http")) {
                            Ui.toast(activity, "Open a website first")
                        } else {
                            sheet.dialog.dismiss()
                            if (onTranslatePage != null) {
                                onTranslatePage(target)
                            } else {
                                onOpenUrl(Translator.pageUrl(pageUrl, target))
                            }
                        }
                    }
                )
            )
            if (onShowOriginal != null) {
                sheet.content.addView(
                    item(
                        activity,
                        "Show the original page",
                        "Puts the original text back",
                        onClick = {
                            sheet.dialog.dismiss()
                            onShowOriginal.invoke()
                        }
                    )
                )
            }
            sheet.content.addView(
                item(
                    activity,
                    "Auto-translate pages",
                    if (SettingsRepository.autoTranslatePages) {
                        "On · foreign pages open translated"
                    } else {
                        "Off · tap to translate page by page"
                    },
                    trailing = if (SettingsRepository.autoTranslatePages) "On" else "Off",
                    onClick = {
                        SettingsRepository.autoTranslatePages = !SettingsRepository.autoTranslatePages
                        SettingsRepository.save()
                        render()
                    }
                )
            )
            sheet.content.addView(
                item(
                    activity,
                    "Translate text in an image",
                    "Lens reads the text inside the picture",
                    onClick = {
                        Ui.input(activity, "Image URL", "", "https://…/image.jpg") { value ->
                            if (value.startsWith("http")) {
                                sheet.dialog.dismiss()
                                onOpenUrl(Translator.imageUrl(value))
                            } else {
                                Ui.toast(activity, "Enter an http(s) image address")
                            }
                        }
                    }
                )
            )

            sheet.content.addView(section(activity, "Text"))
            sheet.content.addView(
                item(
                    activity,
                    "Translate typed text",
                    "Opens the translated result",
                    onClick = {
                        Ui.input(activity, "Text to translate", "", "Type or paste") { value ->
                            if (value.isNotBlank()) {
                                sheet.dialog.dismiss()
                                onOpenUrl(Translator.textUrl(value, target, source))
                            }
                        }
                    }
                )
            )
            sheet.content.addView(
                item(
                    activity,
                    "Dictionary",
                    "Definition and meaning of a word",
                    onClick = {
                        Ui.input(activity, "Word", "", "Type a word") { value ->
                            if (value.isNotBlank()) {
                                sheet.dialog.dismiss()
                                onOpenUrl(Translator.dictionaryUrl(value, target))
                            }
                        }
                    }
                )
            )
        }
        render()
        sheet.dialog.show()
    }

    // ----------------------------------------------------------------- share

    fun share(activity: Activity, url: String, title: String) {
        val sheet = createSheet(activity, "Share", Avatars.hostLabel(url))
        val qr = QrUtil.encode(url, 640)
        if (qr != null) {
            val holder = FrameLayout(activity)
            holder.setBackgroundColor(Color.WHITE)
            val image = ImageView(activity)
            image.setImageBitmap(qr)
            image.scaleType = ImageView.ScaleType.FIT_CENTER
            holder.addView(image, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 220)
            ))
            sheet.content.addView(holder, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 220)
            ).apply {
                topMargin = dp(activity, 8)
                bottomMargin = dp(activity, 10)
            })
            sheet.content.addView(
                Ui.label(activity, "Scan to open “${Ui.shortUrl(url)}” on another device", 11f, mutedColor()).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            )
        } else {
            sheet.content.addView(empty(activity, "Could not draw the QR code"))
        }
        sheet.content.addView(
            buttonRow(
                activity,
                listOf(
                    "Share" to { shareText(activity, title, url) },
                    "Copy link" to { copyToClipboard(activity, "link", url) },
                    "Open outside" to {
                        try {
                            sheet.dialog.dismiss()
                            Ui.startSafely(activity, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (t: Throwable) {
                            Ui.toast(activity, "No app can open this link")
                        }
                    }
                )
            )
        )
        sheet.content.addView(
            buttonRow(
                activity,
                listOf(
                    "Copy title" to { copyToClipboard(activity, "title", title) },
                    "Copy title + link" to { copyToClipboard(activity, "text", "$title\n$url") },
                    "Save QR" to {
                        if (qr != null) {
                            val file = File(Store.dir("share"), "qr-${System.currentTimeMillis()}.png")
                            try {
                                file.outputStream().use { output ->
                                    qr.compress(Bitmap.CompressFormat.PNG, 100, output)
                                }
                                Ui.toast(activity, "Saved ${file.name}")
                            } catch (t: Throwable) {
                                Ui.toast(activity, "Could not save the QR code")
                            }
                        }
                    }
                )
            )
        )
        sheet.dialog.show()
    }

    // ------------------------------------------------------------------ zoom

    /**
     * The zoom control: one panel for both modes.
     *
     * "Whole page" scales the page the way Chrome does; "Text only" scales the letters and
     * leaves images and buttons at their size. Each mode keeps its own level per site. The
     * panel never writes anything itself: [onChange] receives both levels and the mode, and
     * the browser decides whether to keep them (a private tab does not).
     */
    fun zoom(
        activity: Activity,
        host: String,
        pageLevel: Int,
        textLevel: Int,
        textMode: Boolean,
        onChange: (page: Int, text: Int, textMode: Boolean) -> Unit
    ) {
        val sheet = createSheet(
            activity,
            "Zoom",
            (host.ifBlank { "This page" }) + " · remembered for this site"
        )

        var mode = textMode
        var page = PageZoom.clamp(pageLevel)
        var text = PageZoom.clamp(textLevel)
        fun current(): Int = if (mode) text else page

        // the big percentage in the middle of the control: tapping it is Chrome's
        // "reset to 100 %"
        val value = Ui.label(activity, current().toString() + "%", 26f, onColor(), bold = true)
        value.gravity = Gravity.CENTER
        value.typeface = ThemeManager.headingTypeface()

        var refreshSteps: () -> Unit = {}
        var refreshModes: () -> Unit = {}
        var hint: TextView? = null

        fun commit() {
            value.text = current().toString() + "%"
            refreshSteps()
            refreshModes()
            hint?.text = hintFor(mode)
            onChange(page, text, mode)
        }

        fun setZoom(percent: Int) {
            val clamped = PageZoom.clamp(percent)
            if (mode) text = clamped else page = clamped
            commit()
        }

        fun chooseMode(textOnlyMode: Boolean) {
            if (mode == textOnlyMode) return
            mode = textOnlyMode
            commit()
        }

        // ---- the mode switch: Whole page · Text only
        val modeRow = LinearLayout(activity)
        modeRow.orientation = LinearLayout.HORIZONTAL
        modeRow.setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), dp(activity, 4))
        modeRow.background = Ui.rounded(chipColor(), dp(activity, 16).toFloat())
        val wholeChip = TextView(activity)
        val textChip = TextView(activity)
        fun styleChip(chip: TextView, label: String, selected: Boolean) {
            chip.text = label
            chip.gravity = Gravity.CENTER
            chip.textSize = 13f
            chip.typeface = if (selected) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            chip.setTextColor(if (selected) ThemeManager.panel() else onColor())
            chip.background = if (selected) Ui.rounded(ThemeManager.accentColor(), dp(activity, 12).toFloat()) else null
            chip.isSelected = selected
        }
        wholeChip.setPadding(dp(activity, 8), dp(activity, 9), dp(activity, 8), dp(activity, 9))
        textChip.setPadding(dp(activity, 8), dp(activity, 9), dp(activity, 8), dp(activity, 9))
        wholeChip.setOnClickListener { chooseMode(false) }
        textChip.setOnClickListener { chooseMode(true) }
        modeRow.addView(wholeChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        modeRow.addView(textChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        refreshModes = {
            styleChip(wholeChip, "Whole page", !mode)
            styleChip(textChip, "Text only", mode)
        }
        refreshModes()
        sheet.content.addView(modeRow)

        // ---- the − value + control
        val control = LinearLayout(activity)
        control.orientation = LinearLayout.HORIZONTAL
        control.gravity = Gravity.CENTER_VERTICAL
        control.setPadding(dp(activity, 6), dp(activity, 6), dp(activity, 6), dp(activity, 6))
        control.background = Ui.roundedStroke(
            chipColor(),
            ThemeManager.alpha(ThemeManager.accentColor(), 45),
            dp(activity, 1).toFloat(),
            dp(activity, 18).toFloat()
        )

        fun stepButton(text: String, description: String, onClick: () -> Unit): TextView {
            val button = TextView(activity)
            button.text = text
            button.textSize = 22f
            button.gravity = Gravity.CENTER
            button.contentDescription = description
            button.background = Ui.rounded(chipColor(), dp(activity, 15).toFloat())
            button.setOnClickListener { onClick() }
            return button
        }

        val minus = stepButton("−", "Zoom out") { setZoom(PageZoom.zoomOut(current())) }
        val plus = stepButton("+", "Zoom in") { setZoom(PageZoom.zoomIn(current())) }
        refreshSteps = {
            minus.isEnabled = current() > PageZoom.MIN
            plus.isEnabled = current() < PageZoom.MAX
            minus.setTextColor(if (minus.isEnabled) onColor() else mutedColor())
            plus.setTextColor(if (plus.isEnabled) onColor() else mutedColor())
        }
        refreshSteps()

        control.addView(minus, LinearLayout.LayoutParams(dp(activity, 52), dp(activity, 46)))
        control.addView(value, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        control.addView(plus, LinearLayout.LayoutParams(dp(activity, 52), dp(activity, 46)))
        sheet.content.addView(control)

        val note = Ui.label(activity, hintFor(mode), 11f, mutedColor())
        note.setPadding(dp(activity, 2), dp(activity, 8), dp(activity, 2), dp(activity, 2))
        hint = note
        sheet.content.addView(note)

        value.setOnClickListener {
            setZoom(100)
            Ui.toast(activity, "Zoom reset to 100%")
        }

        sheet.content.addView(buttonRow(
            activity,
            listOf(
                "Reset to 100 %" to { setZoom(100) },
                "Close" to { sheet.dialog.dismiss() }
            )
        ))
        sheet.content.addView(
            empty(activity, "25 % (smallest) to 500 % (largest). Each site keeps its own level.")
        )
        sheet.dialog.show()
    }

    private fun hintFor(textMode: Boolean): String =
        if (textMode) {
            "Text only: the letters grow or shrink, while pictures and buttons keep their size."
        } else {
            "Chrome's zoom: − and + walk the same ladder (… 90 · 100 · 110 · 125 · 150 …), " +
                "and the whole page scales."
        }

    // ----------------------------------------------------------- install site

    fun installApp(activity: Activity, url: String?, title: String, onOpen: (String) -> Unit) {
        SiteAppsRepository.load()
        var render: () -> Unit = {}
        val sheet = createSheet(activity, "Install site as app", "Shortcuts that behave like tiny apps")
        render = {
            sheet.content.removeAllViews()
            val clean = url?.takeIf { it.startsWith("http") }
            if (clean != null) {
                sheet.content.addView(
                    item(
                        activity,
                        "Install “${Avatars.titleFor(clean, title)}”",
                        Ui.shortUrl(clean),
                        onClick = {
                            Ui.input(activity, "App name", Avatars.titleFor(clean, title), "Name") { name ->
                                SiteAppsRepository.add(clean, name.ifBlank { Avatars.hostLabel(clean) })
                                render()
                                Ui.toast(activity, "Installed as app shortcut")
                            }
                        }
                    )
                )
            } else {
                sheet.content.addView(empty(activity, "Open a website to install it"))
            }
            sheet.content.addView(section(activity, "Installed · ${SiteAppsRepository.apps.size}"))
            if (SiteAppsRepository.apps.isEmpty()) {
                sheet.content.addView(empty(activity, "No installed apps yet"))
            }
            SiteAppsRepository.apps.forEach { app ->
                sheet.content.addView(
                    item(
                        activity,
                        app.name,
                        app.url,
                        leading = avatar(activity, app.name),
                        onClick = {
                            sheet.dialog.dismiss()
                            onOpen(app.url)
                        },
                        onLongClick = {
                            Ui.confirm(activity, "Remove app?", app.name, "Remove") {
                                SiteAppsRepository.remove(app.id)
                                render()
                            }
                        }
                    )
                )
            }
        }
        render()
        sheet.dialog.show()
    }

    // ------------------------------------------------------------ home theme

    fun customizeHome(
        activity: Activity,
        pickImage: ((Uri) -> Unit) -> Unit,
        onChanged: () -> Unit,
        onThemeChanged: () -> Unit
    ) {
        var render: () -> Unit = {}
        val sheet = createSheet(activity, "Customize homepage", "Theme, background and search")
        render = {
            sheet.content.removeAllViews()
            sheet.content.addView(section(activity, "Appearance"))
            val themeLabel = when (SettingsRepository.themeMode) {
                1 -> "Light"
                2 -> "Dark"
                else -> "Follow system"
            }
            sheet.content.addView(
                item(activity, "Theme", themeLabel, onClick = {
                    SettingsRepository.themeMode = (SettingsRepository.themeMode + 1) % 3
                    SettingsRepository.save()
                    ThemeManager.applyNightMode()
                    onThemeChanged()
                    render()
                })
            )
            sheet.content.addView(
                item(activity, "Accent", ThemeManager.accent().label, onClick = {
                    val names = ThemeManager.ACCENTS.map { it.label }.toTypedArray()
                    MaterialAlertDialogBuilder(activity)
                        .setTitle("Accent colour")
                        .setItems(names) { _, which ->
                            SettingsRepository.accentId = ThemeManager.ACCENTS[which].id
                            SettingsRepository.save()
                            onThemeChanged()
                            render()
                        }
                        .show()
                })
            )

            sheet.content.addView(section(activity, "Homepage background"))
            sheet.content.addView(
                item(
                    activity,
                    "Background type",
                    when (SettingsRepository.homeBackgroundType) {
                        "color" -> "Solid colour"
                        "image" -> "Image"
                        else -> "Gradient"
                    },
                    onClick = {
                        SettingsRepository.homeBackgroundType = when (SettingsRepository.homeBackgroundType) {
                            "gradient" -> "color"
                            "color" -> "image"
                            else -> "gradient"
                        }
                        SettingsRepository.save()
                        onChanged()
                        render()
                    }
                )
            )
            when (SettingsRepository.homeBackgroundType) {
                "gradient" -> {
                    ThemeManager.HOMEPAGE_GRADIENTS.forEach { (key, name) ->
                        sheet.content.addView(
                            item(
                                activity,
                                name,
                                if (SettingsRepository.homeBackgroundValue == key) "Selected" else "Tap to use",
                                trailing = if (SettingsRepository.homeBackgroundValue == key) "✓" else null,
                                onClick = {
                                    SettingsRepository.homeBackgroundValue = key
                                    SettingsRepository.save()
                                    onChanged()
                                    render()
                                }
                            )
                        )
                    }
                }
                "color" -> sheet.content.addView(
                    item(activity, "Background colour", SettingsRepository.homeBackgroundValue, onClick = {
                        Ui.input(activity, "Colour", SettingsRepository.homeBackgroundValue, "#0c3b36") { value ->
                            try {
                                Color.parseColor(value)
                                SettingsRepository.homeBackgroundValue = value
                                SettingsRepository.save()
                                onChanged()
                                render()
                            } catch (t: Throwable) {
                                Ui.toast(activity, "Use a colour like #0c3b36")
                            }
                        }
                    })
                )
                else -> sheet.content.addView(
                    item(activity, "Background image", "Pick a photo from this device", onClick = {
                        pickImage { uri ->
                            try {
                                val file = File(Store.dir("home"), "background-${System.currentTimeMillis()}.jpg")
                                activity.contentResolver.openInputStream(uri)?.use { input ->
                                    file.outputStream().use { output -> input.copyTo(output) }
                                }
                                SettingsRepository.homeBackgroundImage = file.absolutePath
                                SettingsRepository.homeBackgroundType = "image"
                                SettingsRepository.homeBackgroundValue = file.absolutePath
                                SettingsRepository.save()
                                onChanged()
                                render()
                            } catch (t: Throwable) {
                                Ui.toast(activity, "Could not use that image")
                            }
                        }
                    })
                )
            }
            sheet.content.addView(
                item(
                    activity,
                    "Image dim",
                    "${SettingsRepository.homeBackgroundDim} % dark overlay",
                    onClick = {
                        val steps = listOf(0, 15, 25, 40, 55, 70)
                        val index = steps.indexOf(SettingsRepository.homeBackgroundDim)
                        SettingsRepository.homeBackgroundDim = steps[(index + 1) % steps.size]
                        SettingsRepository.save()
                        onChanged()
                        render()
                    }
                )
            )

            sheet.content.addView(section(activity, "Search"))
            sheet.content.addView(
                item(activity, "Search engine", SettingsRepository.searchEngine().label, onClick = {
                    val names = SearchEngine.ALL.map { it.label }.toTypedArray()
                    MaterialAlertDialogBuilder(activity)
                        .setTitle("Search engine")
                        .setItems(names) { _, which ->
                            SettingsRepository.searchEngineId = SearchEngine.ALL[which].id
                            SettingsRepository.save()
                            onChanged()
                            render()
                        }
                        .show()
                })
            )
            sheet.content.addView(
                item(activity, "Homepage", SettingsRepository.homepage.ifBlank { "Omni new tab" }, onClick = {
                    Ui.input(
                        activity,
                        "Homepage",
                        SettingsRepository.homepage,
                        "https://example.com or empty for the Omni new tab"
                    ) { value ->
                        SettingsRepository.homepage = value
                        SettingsRepository.save()
                        render()
                    }
                })
            )
        }
        render()
        sheet.dialog.show()
    }

    // -------------------------------------------------------- edit bookmark

    fun editBookmark(
        activity: Activity,
        existing: Bookmark?,
        defaultUrl: String,
        defaultFolder: String? = null,
        onSaved: () -> Unit
    ) {
        BookmarksRepository.load()
        val wrapper = LinearLayout(activity)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(activity, 20), dp(activity, 6), dp(activity, 20), 0)

        val titleField = EditText(activity)
        titleField.hint = "Title"
        titleField.setText(existing?.title ?: "")
        wrapper.addView(titleField)

        val urlField = EditText(activity)
        urlField.hint = "https://example.com"
        urlField.setText(existing?.url ?: defaultUrl)
        wrapper.addView(urlField)

        val nicknameField = EditText(activity)
        nicknameField.hint = "Nickname (optional, searchable)"
        nicknameField.setText(existing?.nickname ?: "")
        wrapper.addView(nicknameField)

        val descriptionField = EditText(activity)
        descriptionField.hint = "Description (optional)"
        descriptionField.setText(existing?.description ?: "")
        descriptionField.minLines = 2
        wrapper.addView(descriptionField)

        val folders = BookmarksRepository.allFolders()
        var folder = existing?.folder
            ?: defaultFolder?.takeIf { it.isNotBlank() }
            ?: folders.firstOrNull()
            ?: BookmarksRepository.FOLDER_SPEED_DIAL
        if (!folders.contains(folder)) folder = folders.firstOrNull() ?: folder
        val folderView = TextView(activity)
        folderView.text = "Folder · $folder"
        folderView.textSize = 13f
        folderView.setPadding(dp(activity, 4), dp(activity, 10), dp(activity, 4), dp(activity, 4))
        folderView.setTextColor(ThemeManager.accentColor())
        folderView.setOnClickListener {
            val names = folders.map { it }.toTypedArray()
            MaterialAlertDialogBuilder(activity)
                .setTitle("Folder")
                .setItems(names) { _, which ->
                    folder = names[which]
                    folderView.text = "Folder · $folder"
                }
                .show()
        }
        wrapper.addView(folderView)

        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(if (existing == null) "Add bookmark" else "Edit bookmark")
            .setView(wrapper)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val url = urlField.text.toString().trim()
                if (url.isBlank()) {
                    Ui.toast(activity, "A bookmark needs an address")
                    return@setPositiveButton
                }
                val bookmark = existing ?: Bookmark()
                bookmark.url = url
                bookmark.title = titleField.text.toString().trim().ifBlank { Avatars.hostLabel(url) }
                bookmark.nickname = nicknameField.text.toString().trim()
                bookmark.description = descriptionField.text.toString().trim()
                bookmark.folder = folder
                if (existing == null) {
                    BookmarksRepository.add(
                        url,
                        bookmark.title,
                        bookmark.description,
                        bookmark.nickname,
                        folder
                    )
                } else {
                    BookmarksRepository.update(bookmark)
                }
                Ui.toast(activity, "Bookmark saved")
                onSaved()
            }
        if (existing != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                BookmarksRepository.delete(existing.id)
                Ui.toast(activity, "Bookmark deleted")
                onSaved()
            }
        }
        builder.show()
    }
}
