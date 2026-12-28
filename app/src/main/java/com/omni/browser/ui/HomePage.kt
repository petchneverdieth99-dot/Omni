package com.omni.browser.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.omni.browser.R
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.SettingsRepository
import com.omni.browser.util.Avatars
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Ui
import java.io.File

/**
 * Chrome-like new tab page: editable background, search box with the Lens
 * action on its left and a speed-dial grid grouped by bookmark folder.
 */
class HomePageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var onSearch: ((String) -> Unit)? = null
    var onLens: (() -> Unit)? = null
    var onOpen: ((Bookmark) -> Unit)? = null
    var onTileMenu: ((Bookmark) -> Unit)? = null
    var onRemove: ((Bookmark) -> Unit)? = null
    var onAddTile: ((String) -> Unit)? = null
    var onAddFolder: (() -> Unit)? = null
    var onFolderMenu: ((String) -> Unit)? = null
    var onCustomize: (() -> Unit)? = null
    var onManager: (() -> Unit)? = null
    // 6.2: the bookmark row lives on the start page itself (it used to be a strip
    // in the browser chrome, which resized the page and showed up over websites).
    var onBarBookmark: ((Bookmark) -> Unit)? = null
    var onBarMenu: ((Bookmark) -> Unit)? = null
    var onBarMore: (() -> Unit)? = null

    private val background = ImageView(context)
    private val scrim = View(context)
    private val scroll = ScrollView(context)
    private val content = LinearLayout(context)
    private val searchField = EditText(context)
    private var activeFolder = BookmarksRepository.FOLDER_SPEED_DIAL
    private var editMode = false

    // 6.0: the clock shows seconds, so it needs a one second ticker
    private var clockText: TextView? = null
    private val clockTick = object : Runnable {
        override fun run() {
            val view = clockText ?: return
            if (!isAttachedToWindow) return
            view.text = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date())
            postDelayed(this, 1000L - (System.currentTimeMillis() % 1000L))
        }
    }

    init {
        background.scaleType = ImageView.ScaleType.CENTER_CROP
        addView(background, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        scrim.setBackgroundColor(Color.BLACK)
        addView(scrim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(16f), dp(30f), dp(16f), dp(28f))
        scroll.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun dp(value: Float): Int = Ui.dp(context, value)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (childCount > 0) refresh()
        updateClock()
    }

    // 28.1: the one-second clock stops when the start page is hidden or the app is in the background
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateClock()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateClock()
    }

    private fun updateClock() {
        if (isAttachedToWindow && windowVisibility == View.VISIBLE && getVisibility() == View.VISIBLE) {
            startClock()
        } else {
            stopClock()
        }
    }

    /** 28.1: a touch ripple for any control that is not a plain text view. */
    private fun pressable(view: View, borderless: Boolean = false) {
        val attr = if (borderless) android.R.attr.selectableItemBackgroundBorderless
        else android.R.attr.selectableItemBackground
        val typed = android.util.TypedValue()
        if (context.theme.resolveAttribute(attr, typed, true) && typed.resourceId != 0) {
            view.foreground = context.getDrawable(typed.resourceId)
        }
    }

    override fun onDetachedFromWindow() {
        stopClock()
        super.onDetachedFromWindow()
    }

    private fun startClock() {
        stopClock()
        clockText?.text = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date())
        postDelayed(clockTick, 1000L - (System.currentTimeMillis() % 1000L))
    }

    private fun stopClock() {
        try {
            removeCallbacks(clockTick)
        } catch (t: Throwable) {
            // ignore
        }
    }

    fun refresh() {
        if (!isAttachedToWindow) return
        try {
            applyBackground()
            rebuild()
        } catch (t: Throwable) {
            // A single broken tile/background must never take the browser down.
            android.util.Log.e("OmniHome", "home page rebuild failed", t)
        }
    }

    private fun applyBackground() {
        val settings = SettingsRepository
        val type = settings.homeBackgroundType
        val value = settings.homeBackgroundValue
        if (type == "image" && value.isNotBlank()) {
            val file = File(value)
            if (file.exists()) {
                try {
                    val bitmap = decodeBackground(file)
                    if (bitmap != null) {
                        background.setImageDrawable(BitmapDrawable(resources, bitmap))
                        scrim.setBackgroundColor(Color.argb(settings.homeBackgroundDim, 0, 0, 0))
                        return
                    }
                } catch (t: Throwable) {
                    // fall through to the gradient
                }
            }
        }
        if (type == "color") {
            val parsed = try {
                Color.parseColor(value)
            } catch (t: Throwable) {
                ThemeManager.gradientFor("aurora").first
            }
            background.setImageDrawable(GradientDrawable().apply { setColor(parsed) })
            scrim.setBackgroundColor(Color.argb(settings.homeBackgroundDim, 0, 0, 0))
            return
        }
        val (start, end) = ThemeManager.gradientFor(value)
        background.setImageDrawable(
            GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end))
        )
        scrim.setBackgroundColor(Color.argb(settings.homeBackgroundDim, 0, 0, 0))
    }

    private var backgroundKey = ""
    private var backgroundBitmap: android.graphics.Bitmap? = null

    /**
     * 28.1: a photo as large as the phone's screen, not its camera resolution. A full-size decode of a
     * big photo on every visit to the start page made it stutter and could run the app out of memory.
     */
    private fun decodeBackground(file: File): android.graphics.Bitmap? {
        val key = file.absolutePath + "@" + file.lastModified()
        backgroundBitmap?.let { cached ->
            if (key == backgroundKey && !cached.isRecycled) return cached
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val screen = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= screen && bounds.outHeight / (sample * 2) >= screen) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        backgroundKey = key
        backgroundBitmap = bitmap
        return bitmap
    }

    private fun rebuild() {
        content.removeAllViews()
        val foreground = ThemeManager.text()

        content.addView(clockRow(foreground))

        val searchCard = buildSearchCard(foreground)
        content.addView(
            searchCard,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(54f)).apply { topMargin = dp(14f) }
        )

        if (SettingsRepository.bookmarkBarVisible) {
            val bar = bookmarkRow(foreground)
            if (bar != null) content.addView(bar)
        }

        content.addView(folderRow(foreground))

        val folders = if (activeFolder in BookmarksRepository.allFolders()) activeFolder
        else BookmarksRepository.FOLDER_SPEED_DIAL
        activeFolder = folders
        content.addView(grid(foreground))

        content.addView(footer(foreground))
    }

    private fun clockRow(foreground: Int): View {
        val column = LinearLayout(context)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER_HORIZONTAL
        val hour = TextView(context)
        hour.text = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date())
        hour.textSize = 40f
        hour.setTextColor(ThemeManager.accentColor())
        hour.setTypeface(ThemeManager.headingTypeface(), android.graphics.Typeface.BOLD)
        try {
            hour.letterSpacing = 0.06f
        } catch (t: Throwable) {
            // cosmetic only
        }
        hour.setShadowLayer(18f, 0f, 0f, ThemeManager.alpha(ThemeManager.accentColor(), 45))
        // a monospaced face keeps the digits from dancing while the seconds tick
        hour.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        column.addView(hour)
        clockText = hour
        updateClock()

        val divider = View(context)
        divider.background = Ui.rounded(
            Ui.withAlpha(ThemeManager.accentAlt(), 120), dp(1f).toFloat()
        )
        column.addView(divider, LinearLayout.LayoutParams(dp(54f), dp(2f)).apply {
            topMargin = dp(2f)
            bottomMargin = dp(6f)
        })
        val date = TextView(context)
        date.text = java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault())
            .format(java.util.Date())
        date.textSize = 11.5f
        date.alpha = 0.9f
        date.setTextColor(ThemeManager.muted())
        date.setTypeface(ThemeManager.headingTypeface())
        try {
            date.letterSpacing = 0.18f
        } catch (t: Throwable) {
            // cosmetic only
        }
        column.addView(date)
        return column
    }

    private fun buildSearchCard(foreground: Int): View {
        val card = LinearLayout(context)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.minimumHeight = dp(52f)
        card.setPadding(dp(6f), 0, dp(10f), 0)
        card.background = ThemeManager.neonCard(
            fill = ThemeManager.elevated(), borderPercent = 45, radius = dp(26f).toFloat()
        )

        val lens = ImageView(context)
        lens.setImageResource(R.drawable.ic_lens)
        lens.setColorFilter(ThemeManager.accentColor())
        lens.scaleType = ImageView.ScaleType.CENTER_INSIDE
        lens.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        lens.background = Ui.rounded(Ui.withAlpha(Color.WHITE, 1), dp(20f).toFloat())
        lens.contentDescription = "Search with Lens"
        lens.setOnClickListener { onLens?.invoke() }
        pressable(lens, true)
        card.addView(lens, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        searchField.hint = SettingsRepository.searchEngine().label + "  ·  Search or type a URL"
        searchField.textSize = 15f
        searchField.setSingleLine(true)
        searchField.background = null
        searchField.setTextColor(ThemeManager.text())
        searchField.setHintTextColor(ThemeManager.muted())
        searchField.isFocusableInTouchMode = true
        searchField.isCursorVisible = true
        searchField.imeOptions = EditorInfo.IME_ACTION_GO
        // 12.0: focus never opens the keyboard; only a tap on the search box does
        com.omni.browser.util.Keyboard.quiet(searchField)
        searchField.setOnClickListener { openKeyboard() }
        searchField.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_VARIATION_URI
        searchField.setOnEditorActionListener { textView, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_UNSPECIFIED
            ) {
                submitSearch(textView.text.toString())
                true
            } else false
        }
        // The search box is reused across rebuilds so the typed text and the
        // cursor survive; its old parent has to let go of it first, otherwise
        // ViewGroup.addView throws "The specified child already has a parent".
        (searchField.parent as? ViewGroup)?.removeView(searchField)
        card.addView(
            searchField,
            LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4f)
                marginEnd = dp(6f)
            }
        )

        val go = TextView(context)
        go.text = "→"
        go.textSize = 18f
        go.gravity = Gravity.CENTER
        go.setTextColor(ThemeManager.accentColor())
        go.contentDescription = "Search"
        go.setOnClickListener { submitSearch(searchField.text.toString()) }
        pressable(go, true)
        card.addView(go, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        return card
    }

    /** 5.0: the homepage must never leave the keyboard behind when the tab moves on. */
    fun closeKeyboard() {
        com.omni.browser.util.Keyboard.close(searchField)
    }

    /** Opens the keyboard for the homepage search box (a tap on it). */
    private fun openKeyboard() {
        com.omni.browser.util.Keyboard.open(searchField)
    }

    private fun submitSearch(text: String) {
        val value = text.trim()
        if (value.isEmpty()) return
        searchField.setText("")
        searchField.clearFocus()
        onSearch?.invoke(value)
    }

    /**
     * 6.2: the "bookmarks bar" as part of the start page.
     *
     * It only ever exists inside the start page, so it can no longer appear under
     * the toolbar over a website, and showing/hiding it cannot resize a WebView
     * (which is what used to throw long pages back to the top).
     */
    private fun bookmarkRow(foreground: Int): View? {
        val items = BookmarksRepository.bookmarksIn(BookmarksRepository.FOLDER_BAR)
        if (items.isEmpty()) return null

        val strip = HorizontalScrollView(context)
        strip.isHorizontalScrollBarEnabled = false
        strip.setPadding(0, dp(12f), 0, 0)
        strip.clipToPadding = false

        val chips = LinearLayout(context)
        chips.orientation = LinearLayout.HORIZONTAL
        chips.gravity = Gravity.CENTER_VERTICAL
        strip.addView(chips, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        items.forEach { bookmark ->
            val chip = TextView(context)
            chip.text = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
            chip.textSize = 11.5f
            chip.maxLines = 1
            chip.ellipsize = TextUtils.TruncateAt.END
            chip.setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
            chip.setTextColor(foreground)
            chip.background = Ui.roundedStroke(
                ThemeManager.alpha(ThemeManager.panel(), 210),
                ThemeManager.alpha(ThemeManager.accentColor(), 60),
                dp(1f).toFloat(),
                dp(12f).toFloat()
            )
            chip.setOnClickListener { onBarBookmark?.invoke(bookmark) }
            pressable(chip)
            chip.setOnLongClickListener {
                onBarMenu?.invoke(bookmark)
                true
            }
            chips.addView(
                chip,
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
                    .apply { marginEnd = dp(5f) }
            )
        }

        val more = TextView(context)
        more.text = "»"
        more.textSize = 14f
        more.setPadding(dp(8f), dp(2f), dp(8f), dp(2f))
        more.setTextColor(ThemeManager.accentColor())
        more.gravity = Gravity.CENTER
        more.minWidth = dp(44f)
        more.minHeight = dp(40f)
        more.contentDescription = "More bookmarks"
        more.setOnClickListener { onBarMore?.invoke() }
        pressable(more, true)
        chips.addView(more)
        return strip
    }

    private fun folderRow(foreground: Int): View {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.HORIZONTAL
        holder.gravity = Gravity.CENTER_VERTICAL
        holder.setPadding(0, dp(14f), 0, dp(10f))

        val strip = HorizontalScrollView(context)
        strip.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(context)
        chips.orientation = LinearLayout.HORIZONTAL
        strip.addView(chips)

        BookmarksRepository.topLevelFolders().forEach { folder ->
            val chip = TextView(context)
            chip.text = folder
            chip.textSize = 12.5f
            chip.maxLines = 1
            chip.ellipsize = TextUtils.TruncateAt.END
            chip.setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            val active = folder == activeFolder
            chip.setTypeface(ThemeManager.headingTypeface())
            chip.background = if (active) {
                Ui.rounded(ThemeManager.accentColor(), dp(15f).toFloat())
            } else {
                Ui.roundedStroke(
                    ThemeManager.panel(), Ui.withAlpha(ThemeManager.accentColor(), 70),
                    dp(1f).toFloat(), dp(15f).toFloat()
                )
            }
            chip.setTextColor(if (active) ThemeManager.INK else ThemeManager.text())
            chip.setOnClickListener {
                activeFolder = folder
                rebuild()
            }
            chip.setOnLongClickListener {
                onFolderMenu?.invoke(folder)
                true
            }
            chip.minHeight = dp(40f)
            chip.gravity = Gravity.CENTER
            pressable(chip)
            chips.addView(chip, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6f)
            })
        }

        val add = TextView(context)
        add.text = "+"
        add.textSize = 14f
        add.gravity = Gravity.CENTER
        add.setTextColor(ThemeManager.accentColor())
        add.background = Ui.roundedStroke(
            ThemeManager.panel(), Ui.withAlpha(ThemeManager.accentColor(), 90),
            dp(1f).toFloat(), dp(15f).toFloat()
        )
        add.setOnClickListener { onAddFolder?.invoke() }
        add.contentDescription = "New folder"
        pressable(add, true)
        chips.addView(add, LinearLayout.LayoutParams(dp(40f), dp(40f)))

        holder.addView(strip, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val edit = TextView(context)
        edit.text = if (editMode) "Done" else "Edit"
        edit.textSize = 12.5f
        edit.setTextColor(ThemeManager.accentColor())
        edit.setPadding(dp(10f), dp(6f), dp(6f), dp(6f))
        edit.minHeight = dp(40f)
        edit.gravity = Gravity.CENTER_VERTICAL
        pressable(edit, true)
        edit.setOnClickListener {
            editMode = !editMode
            rebuild()
        }
        holder.addView(edit)
        return holder
    }

    private fun grid(foreground: Int): View {
        val grid = LinearLayout(context)
        grid.orientation = LinearLayout.VERTICAL

        val items = BookmarksRepository.bookmarksIn(activeFolder)
        val perRow = 4
        var index = 0
        while (index < items.size) {
            val row = LinearLayout(context)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(0, dp(4f), 0, dp(4f))
            for (slot in 0 until perRow) {
                if (index + slot < items.size) {
                    val bookmark = items[index + slot]
                    row.addView(tile(bookmark, foreground), LinearLayout.LayoutParams(0, dp(96f), 1f))
                } else {
                    row.addView(View(context), LinearLayout.LayoutParams(0, dp(96f), 1f))
                }
            }
            grid.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            index += perRow
        }

        val addRow = LinearLayout(context)
        addRow.orientation = LinearLayout.HORIZONTAL
        addRow.setPadding(0, dp(2f), 0, 0)
        addRow.addView(addTile(foreground), LinearLayout.LayoutParams(0, dp(96f), 1f))
        addRow.addView(View(context), LinearLayout.LayoutParams(0, dp(96f), 3f))
        grid.addView(addRow)
        return grid
    }

    private fun tile(bookmark: Bookmark, foreground: Int): View {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.VERTICAL
        holder.gravity = Gravity.CENTER_HORIZONTAL
        holder.setPadding(dp(4f), dp(6f), dp(4f), dp(4f))
        holder.isClickable = true
        holder.contentDescription = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
        pressable(holder)

        val frame = FrameLayout(context)
        val icon = ImageView(context)
        icon.setImageDrawable(Avatars.of(context, bookmark.title.ifBlank { bookmark.url }, 52))
        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
        frame.addView(icon, FrameLayout.LayoutParams(dp(52f), dp(52f), Gravity.CENTER))

        if (editMode) {
            val remove = TextView(context)
            remove.contentDescription = "Remove from this folder"
            remove.text = "×"
            remove.textSize = 12f
            remove.gravity = Gravity.CENTER
            remove.setTextColor(ThemeManager.INK)
            remove.background = Ui.rounded(ThemeManager.MAGENTA, dp(10f).toFloat())
            frame.addView(
                remove,
                FrameLayout.LayoutParams(dp(28f), dp(28f), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(2f)
                    marginEnd = dp(4f)
                }
            )
            remove.setOnClickListener {
                onRemove?.invoke(bookmark)
            }
        }
        holder.addView(frame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(56f)))

        val title = TextView(context)
        title.text = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
        title.textSize = 11f
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        title.gravity = Gravity.CENTER_HORIZONTAL
        title.setTextColor(foreground)
        title.setShadowLayer(2f, 0f, 1f, Ui.withAlpha(Color.BLACK, 90))
        holder.addView(title, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4f)
        })

        holder.setOnClickListener {
            if (editMode) onTileMenu?.invoke(bookmark) else onOpen?.invoke(bookmark)
        }
        holder.setOnLongClickListener {
            onTileMenu?.invoke(bookmark)
            true
        }
        return holder
    }

    private fun addTile(foreground: Int): View {
        val holder = LinearLayout(context)
        holder.orientation = LinearLayout.VERTICAL
        holder.gravity = Gravity.CENTER
        holder.isClickable = true
        holder.contentDescription = "Add a bookmark"
        pressable(holder)
        holder.background = Ui.roundedStroke(
            ThemeManager.alpha(ThemeManager.accentColor(), 10),
            ThemeManager.alpha(ThemeManager.accentColor(), 45),
            dp(1f).toFloat(), dp(14f).toFloat()
        )
        val plus = TextView(context)
        plus.text = "+"
        plus.textSize = 26f
        plus.setTextColor(ThemeManager.accentColor())
        holder.addView(plus)
        holder.setOnClickListener { onAddTile?.invoke(activeFolder) }
        return holder
    }

    private fun footer(foreground: Int): View {
        val row = LinearLayout(context)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        row.setPadding(0, dp(18f), 0, 0)

        val customize = TextView(context)
        customize.text = "🎨  Customize"
        customize.textSize = 12.5f
        customize.setTypeface(ThemeManager.headingTypeface())
        customize.setTextColor(ThemeManager.accentColor())
        customize.alpha = 0.95f
        customize.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        customize.background = Ui.roundedStroke(
            ThemeManager.alpha(ThemeManager.accentColor(), 12),
            ThemeManager.alpha(ThemeManager.accentColor(), 60),
            dp(1f).toFloat(), dp(16f).toFloat()
        )
        customize.minHeight = dp(44f)
        customize.gravity = Gravity.CENTER
        pressable(customize)
        customize.setOnClickListener { onCustomize?.invoke() }
        row.addView(customize)

        val manager = TextView(context)
        manager.text = "Bookmarks"
        manager.textSize = 12.5f
        manager.setTypeface(ThemeManager.headingTypeface())
        manager.setTextColor(ThemeManager.accentAlt())
        manager.alpha = 0.95f
        manager.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        manager.background = Ui.roundedStroke(
            ThemeManager.alpha(ThemeManager.accentAlt(), 12),
            ThemeManager.alpha(ThemeManager.accentAlt(), 55),
            dp(1f).toFloat(), dp(16f).toFloat()
        )
        manager.minHeight = dp(44f)
        manager.gravity = Gravity.CENTER
        pressable(manager)
        manager.setOnClickListener { onManager?.invoke() }
        row.addView(manager, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8f)
        })
        return row
    }
}
