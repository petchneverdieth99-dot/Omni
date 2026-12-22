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

    private val background = ImageView(context)
    private val scrim = View(context)
    private val scroll = ScrollView(context)
    private val content = LinearLayout(context)
    private val searchField = EditText(context)
    private var activeFolder = BookmarksRepository.FOLDER_SPEED_DIAL
    private var editMode = false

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
                    val bitmap = BitmapFactory.decodeFile(file.absolutePath)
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

    private fun rebuild() {
        content.removeAllViews()
        val night = ThemeManager.isNight()
        val foreground = if (night) Color.WHITE else Color.BLACK

        content.addView(clockRow(foreground))

        val searchCard = buildSearchCard(foreground)
        content.addView(
            searchCard,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(54f)).apply { topMargin = dp(14f) }
        )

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
        hour.text = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
        hour.textSize = 40f
        hour.setTextColor(foreground)
        hour.setTypeface(hour.typeface, android.graphics.Typeface.BOLD)
        column.addView(hour)
        val date = TextView(context)
        date.text = java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault())
            .format(java.util.Date())
        date.textSize = 12f
        date.alpha = 0.75f
        date.setTextColor(foreground)
        column.addView(date)
        return column
    }

    private fun buildSearchCard(foreground: Int): View {
        val card = LinearLayout(context)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.minimumHeight = dp(52f)
        card.setPadding(dp(6f), 0, dp(10f), 0)
        card.background = Ui.rounded(if (ThemeManager.isNight()) 0xFF262A33.toInt() else 0xFFFFFFFF.toInt(), dp(26f).toFloat())

        val lens = ImageView(context)
        lens.setImageResource(R.drawable.ic_lens)
        lens.setColorFilter(ThemeManager.accentColor())
        lens.scaleType = ImageView.ScaleType.CENTER_INSIDE
        lens.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        lens.background = Ui.rounded(Ui.withAlpha(Color.WHITE, 1), dp(20f).toFloat())
        lens.contentDescription = "Search with Lens"
        lens.setOnClickListener { onLens?.invoke() }
        card.addView(lens, LinearLayout.LayoutParams(dp(38f), dp(38f)))

        searchField.hint = SettingsRepository.searchEngine().label + "  ·  Search or type a URL"
        searchField.textSize = 15f
        searchField.setSingleLine(true)
        searchField.background = null
        searchField.setTextColor(if (ThemeManager.isNight()) Color.WHITE else 0xFF111111.toInt())
        searchField.setHintTextColor(if (ThemeManager.isNight()) 0xFF8A93A6.toInt() else 0xFF6B7280.toInt())
        searchField.isFocusableInTouchMode = true
        searchField.isCursorVisible = true
        searchField.imeOptions = EditorInfo.IME_ACTION_GO
        searchField.setOnClickListener { openKeyboard() }
        searchField.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) openKeyboard()
        }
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
        go.setOnClickListener { submitSearch(searchField.text.toString()) }
        card.addView(go, LinearLayout.LayoutParams(dp(30f), dp(30f)))
        return card
    }

    /** Opens the keyboard for the homepage search box (first tap included). */
    private fun openKeyboard() {
        try {
            searchField.requestFocus()
            val manager = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            manager.showSoftInput(
                searchField,
                android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT
            )
            searchField.postDelayed({
                try {
                    manager.showSoftInput(
                        searchField,
                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT
                    )
                } catch (t: Throwable) {
                    // ignore
                }
            }, 220L)
        } catch (t: Throwable) {
            // ignore: a missing IME must not break the homepage
        }
    }

    private fun submitSearch(text: String) {
        val value = text.trim()
        if (value.isEmpty()) return
        searchField.setText("")
        searchField.clearFocus()
        onSearch?.invoke(value)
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
            chip.background = Ui.rounded(
                if (active) Ui.withAlpha(ThemeManager.accentColor(), 230) else Ui.withAlpha(foreground, 28),
                dp(15f).toFloat()
            )
            chip.setTextColor(if (active) Color.WHITE else foreground)
            chip.setOnClickListener {
                activeFolder = folder
                rebuild()
            }
            chip.setOnLongClickListener {
                onFolderMenu?.invoke(folder)
                true
            }
            chips.addView(chip, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6f)
            })
        }

        val add = TextView(context)
        add.text = "+"
        add.textSize = 14f
        add.gravity = Gravity.CENTER
        add.setTextColor(foreground)
        add.background = Ui.rounded(Ui.withAlpha(foreground, 32), dp(15f).toFloat())
        add.setOnClickListener { onAddFolder?.invoke() }
        chips.addView(add, LinearLayout.LayoutParams(dp(30f), dp(30f)))

        holder.addView(strip, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        val edit = TextView(context)
        edit.text = if (editMode) "Done" else "Edit"
        edit.textSize = 12.5f
        edit.setTextColor(ThemeManager.accentColor())
        edit.setPadding(dp(10f), dp(6f), dp(2f), dp(6f))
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

        val frame = FrameLayout(context)
        val icon = ImageView(context)
        icon.setImageDrawable(Avatars.of(context, bookmark.title.ifBlank { bookmark.url }, 52))
        icon.scaleType = ImageView.ScaleType.CENTER_INSIDE
        frame.addView(icon, FrameLayout.LayoutParams(dp(52f), dp(52f), Gravity.CENTER))

        if (editMode) {
            val remove = TextView(context)
            remove.text = "×"
            remove.textSize = 12f
            remove.gravity = Gravity.CENTER
            remove.setTextColor(Color.WHITE)
            remove.background = Ui.rounded(0xFFE53935.toInt(), dp(10f).toFloat())
            frame.addView(
                remove,
                FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.TOP or Gravity.END).apply {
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
        holder.background = Ui.roundedStroke(
            Ui.withAlpha(foreground, 12), Ui.withAlpha(foreground, 70), dp(1f).toFloat(), dp(14f).toFloat()
        )
        val plus = TextView(context)
        plus.text = "+"
        plus.textSize = 26f
        plus.setTextColor(foreground)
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
        customize.setTextColor(foreground)
        customize.alpha = 0.85f
        customize.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        customize.background = Ui.rounded(Ui.withAlpha(foreground, 26), dp(16f).toFloat())
        customize.setOnClickListener { onCustomize?.invoke() }
        row.addView(customize)

        val manager = TextView(context)
        manager.text = "Bookmarks"
        manager.textSize = 12.5f
        manager.setTextColor(foreground)
        manager.alpha = 0.85f
        manager.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        manager.background = Ui.rounded(Ui.withAlpha(foreground, 26), dp(16f).toFloat())
        manager.setOnClickListener { onManager?.invoke() }
        row.addView(manager, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8f)
        })
        return row
    }
}
