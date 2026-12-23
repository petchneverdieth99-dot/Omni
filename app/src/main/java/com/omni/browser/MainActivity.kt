package com.omni.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebHistoryItem
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.omni.browser.browser.AdGuardScript
import com.omni.browser.browser.Blocker
import com.omni.browser.browser.ContextScript
import com.omni.browser.browser.ExtensionsRepository
import com.omni.browser.browser.RuleScript
import com.omni.browser.browser.StealthScript
import com.omni.browser.data.BackupManager
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.ClosedTabsRepository
import com.omni.browser.data.DesktopSitesRepository
import com.omni.browser.data.DownloadsRepository
import com.omni.browser.data.HistoryRepository
import com.omni.browser.data.NotesRepository
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.SiteAppsRepository
import com.omni.browser.data.TabsRepository
import com.omni.browser.data.WebPanelsRepository
import com.omni.browser.data.ZoomRepository
import com.omni.browser.ui.BookmarksActivity
import com.omni.browser.ui.ElementEditor
import com.omni.browser.ui.LivePreviewSheet
import com.omni.browser.ui.FiltersActivity
import com.omni.browser.ui.HomePageView
import com.omni.browser.ui.Panels
import com.omni.browser.ui.PreviewSheet
import com.omni.browser.ui.RulesActivity
import com.omni.browser.ui.SettingsActivity
import com.omni.browser.ui.TabStripView
import com.omni.browser.ui.WebPanelHost
import com.omni.browser.ui.TabsActivity
import com.omni.browser.util.Avatars
import com.omni.browser.util.Favicons
import com.omni.browser.util.MediaSaver
import com.omni.browser.util.PageTranslator
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Thumbnails
import com.omni.browser.util.Translator
import com.omni.browser.util.Ui
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream

class MainActivity : BaseActivity() {

    companion object {
        const val EXTRA_PREVIEW_RULE = "preview_rule"
        const val EXTRA_ARM_PICK = "arm_pick"

        /** 6.0: an empty WebView page, so "go home" still leaves a Back entry. */
        const val BLANK_PAGE = "about:blank"
        private const val REQUEST_STORAGE_PERMISSION = 4401
        private const val REQUEST_MEDIA_PERMISSION = 4402
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/125.0.0.0 Safari/537.36"

        /**
         * A normal Chrome user agent. The default WebView string carries the
         * "; wv" token plus "Version/4.0", which is exactly what Google, TikTok
         * and a few banks look at to decide that a browser is "not secure" and
         * to show the "unusual traffic" captcha. Without those tokens the same
         * login pages behave normally.
         */
        private const val CHROME_UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/125.0.0.0 Mobile Safari/537.36"

        private data class StableHint(val label: String, val matchType: String, val value: String)
    }

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var tabStrip: TabStripView
    private lateinit var homePage: HomePageView
    private lateinit var webContainer: FrameLayout
    private lateinit var urlInput: EditText
    private lateinit var progress: ProgressBar
    private lateinit var btnBookmarkPage: TextView
    private lateinit var btnTabs: TextView
    private lateinit var btnZoom: TextView
    private lateinit var webPanels: WebPanelHost
    private var lastTouchAt = 0L
    private var lastTouchWasAnchor = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var lastContextMenuAt = 0L
    private var preview: LivePreviewSheet? = null
    private lateinit var btnTranslate: TextView
    private lateinit var btnBack: TextView
    private lateinit var btnForward: TextView
    private lateinit var btnReload: TextView
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private lateinit var bookmarkBar: HorizontalScrollView
    private lateinit var bookmarkBarRow: LinearLayout
    private lateinit var switchAdBlock: Switch
    private lateinit var switchDesktop: Switch

    private val webViews = HashMap<String, WebView>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var desktopMode = false


    private var isLoading = false
    private var findActive = false
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingDownloadUrl: String? = null
    private var pendingMediaRequest: PermissionRequest? = null
    private var pendingHighlightRuleId: String? = null
    private var noteImageCallback: ((Uri) -> Unit)? = null
    private var homeImageCallback: ((Uri) -> Unit)? = null
    private var editor: ElementEditor? = null
    private var displayedTabId: String? = null
    private var seenRulesVersion = ChangeBus.rulesVersion
    private var seenFiltersVersion = ChangeBus.filtersVersion
    private var seenExtensionsVersion = ChangeBus.extensionsVersion

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingFileCallback
            pendingFileCallback = null
            if (callback != null) {
                val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                callback.onReceiveValue(uris)
            }
        }

    private val noteImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val callback = noteImageCallback
            noteImageCallback = null
            if (callback != null && uri != null) callback(uri)
        }

    private val homeImageLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val callback = homeImageCallback
            homeImageCallback = null
            if (callback != null && uri != null) callback(uri)
        }

    // ------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
            )
        } catch (t: Throwable) {
            // ignore: the manifest value is used instead
        }
        TabsRepository.load()
        RulesRepository.load()
        BookmarksRepository.load()
        ExtensionsRepository.load()
        HistoryRepository.load()
        ClosedTabsRepository.load()
        NotesRepository.load()
        DownloadsRepository.load()
        ZoomRepository.load()
        SiteAppsRepository.load()
        DesktopSitesRepository.load()
        Blocker.load(this)
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        desktopMode = SettingsRepository.desktopMode

        setContentView(R.layout.activity_main)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        bindViews()
        setupUi()
        WebPanelsRepository.load()
        webPanels = WebPanelHost(this)
        try {
            (findViewById<ViewGroup>(android.R.id.content)).addView(webPanels.build())
        } catch (t: Throwable) {
            // the panel stays optional if the content view is not ready
        }
        webPanels.onClose {
            if (TabsRepository.activeTabId.isNotEmpty()) showTab(TabsRepository.activeTabId)
        }
        openSession()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        if (desktopMode != SettingsRepository.desktopMode) {
            desktopMode = SettingsRepository.desktopMode
            webViews.values.forEach { view ->
                view.settings.userAgentString = if (desktopMode) DESKTOP_UA else CHROME_UA
                view.reload()
            }
        }
        val rulesChanged = seenRulesVersion != ChangeBus.rulesVersion
        val filtersChanged = seenFiltersVersion != ChangeBus.filtersVersion
        val extensionsChanged = seenExtensionsVersion != ChangeBus.extensionsVersion
        seenRulesVersion = ChangeBus.rulesVersion
        seenFiltersVersion = ChangeBus.filtersVersion
        seenExtensionsVersion = ChangeBus.extensionsVersion

        val stale = webViews.keys.filter { TabsRepository.tab(it) == null }
        stale.forEach { id ->
            webViews.remove(id)?.let { view ->
                try {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.stopLoading()
                    view.destroy()
                } catch (t: Throwable) {
                    // ignore
                }
            }
        }
        val activeId = TabsRepository.activeTabId
        if (activeId.isNotEmpty() && activeId != displayedTabId) {
            showTab(activeId)
        } else {
            updateChrome()
        }
        homePage.refresh()
        if (rulesChanged || filtersChanged || extensionsChanged) {
            currentWebView()?.let { view ->
                if ((view.url ?: "").startsWith("http")) view.reload()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        TabsRepository.save()
        try {
            CookieManager.getInstance().flush()
        } catch (t: Throwable) {
            // ignore
        }
    }

    override fun onStop() {
        super.onStop()
        sleepBackgroundTabs(keep = 1)
        TabsRepository.save()
        DownloadsRepository.save()
        BackupManager.maybeAutoBackup(this)
    }

    override fun onDestroy() {
        editor?.stop()
        editor = null
        if (this::webPanels.isInitialized) {
            try {
                webPanels.destroy()
            } catch (t: Throwable) {
                // the panel was never opened
            }
        }
        webViews.values.forEach { view ->
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.stopLoading()
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
        }
        webViews.clear()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MEDIA_PERMISSION) {
            val request = pendingMediaRequest
            pendingMediaRequest = null
            if (request == null) return
            val granted = grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (granted) {
                try {
                    request.grant(request.resources)
                } catch (t: Throwable) {
                    request.deny()
                }
            } else {
                request.deny()
                Ui.toast(this, "Camera and microphone stay blocked")
            }
            return
        }
        if (requestCode == REQUEST_STORAGE_PERMISSION) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            val url = pendingDownloadUrl
            pendingDownloadUrl = null
            if (granted && url != null) {
                enqueueDownload(url, null, null, null)
            } else if (url != null) {
                Ui.toast(this, "Storage permission is needed to save downloads")
            }
        }
    }

    // -------------------------------------------------------------------- ui

    private fun bindViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        tabStrip = findViewById(R.id.tabStrip)
        homePage = findViewById(R.id.homePage)
        webContainer = findViewById(R.id.webContainer)
        urlInput = findViewById(R.id.urlInput)
        progress = findViewById(R.id.progress)
        btnBookmarkPage = findViewById(R.id.btnBookmarkPage)
        btnTabs = findViewById(R.id.btnTabs)
        btnZoom = findViewById(R.id.btnZoom)
        btnTranslate = findViewById(R.id.btnTranslate)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnReload = findViewById(R.id.btnReload)
        findBar = findViewById(R.id.findBar)
        findInput = findViewById(R.id.findInput)
        findCount = findViewById(R.id.findCount)
        bookmarkBar = findViewById(R.id.bookmarkBar)
        bookmarkBarRow = findViewById(R.id.bookmarkBarRow)
        switchAdBlock = findViewById(R.id.switchAdBlock)
        switchDesktop = findViewById(R.id.switchDesktop)
    }

    private fun setupUi() {
        // tab strip
        tabStrip.onSelectTab = { tabId -> showTab(tabId) }
        tabStrip.onCloseTab = { tabId -> closeTab(tabId) }
        tabStrip.onSelectGroup = { groupId ->
            // Chrome behaviour: coming back to a group lands on the tab you last
            // looked at in that group, not on its first tab.
            TabsRepository.selectGroup(groupId)
            showTab(TabsRepository.activeTabId)
            updateChrome()
        }
        tabStrip.onToggleCollapse = { _ -> promptNewGroup() }
        tabStrip.onNewTab = { openNewTab(SearchEngine.START_PAGE) }
        tabStrip.onLongPressTab = { tabId -> tabLongPress(tabId) }
        tabStrip.onTabMoved = {
            ChangeBus.tabsChanged()
            updateChrome()
        }

        // homepage
        homePage.onSearch = { value -> openFromHome(value) }
        homePage.onLens = { showLens() }
        // 5.0: opening a speed dial navigates the current tab instead of cloning it
        homePage.onOpen = { bookmark -> loadInActive(bookmark.url) }
        homePage.onTileMenu = { bookmark -> tileMenu(bookmark) }
        homePage.onRemove = { bookmark ->
            BookmarksRepository.delete(bookmark.id)
            ChangeBus.bookmarksChanged()
            homePage.refresh()
            Ui.toast(this, "Removed from speed dial")
        }
        homePage.onAddTile = { folder ->
            Panels.editBookmark(this, null, "", folder) {
                homePage.refresh()
                ChangeBus.bookmarksChanged()
            }
        }
        homePage.onAddFolder = {
            Ui.input(this, "New speed-dial group", "", "Group name") { name ->
                if (BookmarksRepository.addFolder(name)) {
                    homePage.refresh()
                } else {
                    Ui.toast(this, "That folder already exists")
                }
            }
        }
        homePage.onFolderMenu = { folder -> folderMenu(folder) }
        homePage.onCustomize = { customizeHome() }
        homePage.onManager = { startActivity(Intent(this, BookmarksActivity::class.java)) }

        // toolbar
        findViewById<TextView>(R.id.btnDrawerLeft).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }
        findViewById<TextView>(R.id.btnDrawerRight).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.END)
        }
        findViewById<TextView>(R.id.btnHome).setOnClickListener {
            // 5.0: the home button no longer creates a tab, it loads the start page here
            loadInActive(SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE })
        }
        findViewById<TextView>(R.id.btnHome).setOnLongClickListener {
            openNewTab(SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE })
            true
        }
        btnBack.setOnClickListener {
            val view = currentWebView()
            if (view != null && view.canGoBack()) view.goBack()
            else Ui.toast(this, "No page to go back to")
        }
        btnBack.setOnLongClickListener {
            showHistoryJump(forward = false)
            true
        }
        btnForward.setOnClickListener {
            val view = currentWebView()
            if (view != null && view.canGoForward()) view.goForward()
            else Ui.toast(this, "No page to go forward to")
        }
        btnForward.setOnLongClickListener {
            showHistoryJump(forward = true)
            true
        }
        btnReload.setOnClickListener { reloadOrStop() }
        btnReload.setOnLongClickListener {
            currentWebView()?.let { view ->
                view.clearCache(true)
                view.reload()
                Ui.toast(this, "Hard reload")
            }
            true
        }
        btnBookmarkPage.setOnClickListener { bookmarkButtonPressed() }
        btnTranslate.setOnClickListener { translatePage() }
        btnTranslate.setOnLongClickListener {
            Panels.translate(
                this,
                activeUrl(),
                { url -> loadInActive(url) },
                { target -> translatePage(target) },
                { showOriginalPage() }
            )
            true
        }
        btnZoom.setOnClickListener { showZoom() }
        findViewById<TextView>(R.id.btnTextSize).setOnClickListener { showZoom() }
        findViewById<TextView>(R.id.btnPinPanel).setOnClickListener { pinCurrentToPanel() }
        btnTabs.setOnClickListener {
            // 6.0: the switcher shows a real preview, so grab the visible tab first
            val id = TabsRepository.activeTabId
            if (id.isNotEmpty()) {
                try {
                    com.omni.browser.util.Thumbnails.capture(id, currentWebView())
                } catch (t: Throwable) {
                    // a preview is cosmetic
                }
            }
            startActivity(Intent(this, TabsActivity::class.java))
        }
        urlInput.setOnEditorActionListener { _, _, _ ->
            navigateToInput()
            true
        }
        urlInput.setOnClickListener { showKeyboard(urlInput) }

        setupSuggestions()

        // find bar
        findInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                findAll(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        findViewById<TextView>(R.id.btnFindPrev).setOnClickListener {
            currentWebView()?.findNext(false)
        }
        findViewById<TextView>(R.id.btnFindNext).setOnClickListener {
            currentWebView()?.findNext(true)
        }
        findViewById<TextView>(R.id.btnFindClose).setOnClickListener { closeFindBar() }

        // left drawer
        findViewById<TextView>(R.id.btnLeftClose).setOnClickListener { drawerLayout.closeDrawers() }
        // 5.0: one bookmark entry only, and it opens as a draggable bottom sheet
        findViewById<TextView>(R.id.btnLeftManager).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.bookmarkManager(this) { url -> loadInActive(url) }
        }
        findViewById<TextView>(R.id.btnLeftHistory).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.history(this, { url -> openUrlInNewTab(url) })
        }
        findViewById<TextView>(R.id.btnLeftDownloads).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.downloads(this, { open -> openDownload(open) })
        }
        findViewById<TextView>(R.id.btnLeftNotes).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.notes(this, activeUrl(), { callback ->
                noteImageCallback = callback
                noteImageLauncher.launch("image/*")
            })
        }

        findViewById<TextView>(R.id.btnLeftExtensions).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.extensions(this)
        }
        findViewById<TextView>(R.id.btnLeftWebPanels).setOnClickListener {
            drawerLayout.closeDrawers()
            // 5.0: the panel list is a draggable sheet, not a dialog or a screen
            Panels.webPanels(this, activeUrl()) { panel ->
                if (this::webPanels.isInitialized) webPanels.show(panel.id)
            }
        }
        findViewById<TextView>(R.id.btnLeftSleep).setOnClickListener {
            drawerLayout.closeDrawers()
            val before = webViews.size
            sleepBackgroundTabs(keep = 1)
            val freed = before - webViews.size
            if (freed <= 0) {
                Ui.toast(this, "Nothing to sleep — only this tab is open")
            } else {
                Ui.toast(this, "Slept $freed background tabs")
            }
        }
        findViewById<TextView>(R.id.btnLeftRules).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, RulesActivity::class.java))
        }
        findViewById<TextView>(R.id.btnLeftFilters).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, FiltersActivity::class.java))
        }
        findViewById<TextView>(R.id.btnLeftSettings).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<TextView>(R.id.btnLeftCustomize).setOnClickListener {
            drawerLayout.closeDrawers()
            customizeHome()
        }
        findViewById<TextView>(R.id.btnLeftAbout).setOnClickListener {
            drawerLayout.closeDrawers()
            showAbout()
        }

        // right drawer
        switchAdBlock.isChecked = SettingsRepository.adBlockEnabled
        switchAdBlock.setOnCheckedChangeListener { _, checked ->
            SettingsRepository.adBlockEnabled = checked
            SettingsRepository.save()
            Blocker.enabled = checked
            Ui.toast(this, if (checked) "Ad blocking on" else "Ad blocking off")
            currentWebView()?.reload()
        }
        switchDesktop.isChecked = desktopFor(activeUrl())
        switchDesktop.setOnCheckedChangeListener { _, checked ->
            if (checked != desktopFor(activeUrl())) toggleDesktopMode()
        }
        findViewById<TextView>(R.id.btnRightClose).setOnClickListener { drawerLayout.closeDrawers() }
        findViewById<TextView>(R.id.btnVideo).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.videos(this, currentWebView()) { url, name -> downloadVideo(url, name) }
        }
        findViewById<TextView>(R.id.btnShare).setOnClickListener {
            drawerLayout.closeDrawers()
            val url = activeUrl()
            if (url.isBlank() || !url.startsWith("http")) {
                Ui.toast(this, "Open a website first")
            } else {
                Panels.share(this, url, TabsRepository.activeTab()?.title ?: url)
            }
        }
        findViewById<TextView>(R.id.btnEditElements).setOnClickListener {
            drawerLayout.closeDrawers()
            startElementEditor()
        }
        findViewById<TextView>(R.id.btnIncognito).setOnClickListener {
            drawerLayout.closeDrawers()
            openIncognito()
        }
        findViewById<TextView>(R.id.btnFind).setOnClickListener {
            drawerLayout.closeDrawers()
            openFindBar()
        }
        findViewById<TextView>(R.id.btnInstallApp).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.installApp(this, activeUrl(), TabsRepository.activeTab()?.title ?: "", { url ->
                openUrlInNewTab(url)
            })
        }
        findViewById<TextView>(R.id.btnOpenExternal).setOnClickListener {
            drawerLayout.closeDrawers()
            openInAnotherBrowser()
        }
        findViewById<TextView>(R.id.btnNewGroupRight).setOnClickListener {
            drawerLayout.closeDrawers()
            promptNewGroup()
        }
        findViewById<TextView>(R.id.btnReloadPage).setOnClickListener {
            drawerLayout.closeDrawers()
            currentWebView()?.reload()
        }
        findViewById<TextView>(R.id.btnCloseAllTabs).setOnClickListener {
            drawerLayout.closeDrawers()
            closeAllTabs()
        }
        findViewById<TextView>(R.id.btnSettingsRight).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (preview?.isOpen() == true) {
                    preview?.close()
                    preview = null
                    return
                }
                if (this@MainActivity::webPanels.isInitialized && webPanels.isOpen()) {
                    webPanels.hide()
                    return
                }
                if (drawerLayout.isDrawerOpen(GravityCompat.START) ||
                    drawerLayout.isDrawerOpen(GravityCompat.END)
                ) {
                    drawerLayout.closeDrawers()
                    return
                }
                if (editor?.isOpen() == true) {
                    editor?.stop()
                    editor = null
                    return
                }
                if (findActive) {
                    closeFindBar()
                    return
                }
                if (urlInput.hasFocus()) {
                    urlInput.clearFocus()
                    hideKeyboard()
                    return
                }
                val view = currentWebView()
                if (view != null && view.canGoBack()) {
                    view.goBack()
                } else if (TabsRepository.tabs.size > 1) {
                    closeCurrentTab()
                } else {
                    finish()
                }
            }
        })
    }

    // -------------------------------------------------------------- chrome

    private fun activeUrl(): String {
        val view = currentWebView()
        val live = view?.url
        if (view != null && view.visibility == View.VISIBLE && !live.isNullOrBlank() &&
            live != BLANK_PAGE && !SearchEngine.isHomeUrl(live)
        ) {
            return live
        }
        return TabsRepository.activeTab()?.url ?: ""
    }

    private fun updateChrome() {
        try {
            applyChrome()
        } catch (t: Throwable) {
            // Chrome state is cosmetic: a bad bookmark or zoom entry must not
            // take the whole browser down.
            android.util.Log.e("OmniChrome", "updateChrome failed", t)
        }
    }

    private fun applyChrome() {
        val tab = TabsRepository.activeTab()
        val url = tab?.url ?: ""
        if (!urlInput.hasFocus()) {
            urlInput.setText(if (SearchEngine.isHomeUrl(url)) "" else url)
        }
        val view = currentWebView()
        btnBack.alpha = if (view?.canGoBack() == true) 1f else 0.35f
        btnForward.alpha = if (view?.canGoForward() == true) 1f else 0.35f
        btnReload.text = if (isLoading) "✕" else "⟳"
        btnTabs.text = TabsRepository.tabCount().toString()
        val host = Ui.hostOf(activeUrl())
        btnZoom.text = ZoomRepository.get(host).toString() + "%"
        btnBookmarkPage.text = if (url.startsWith("http") && BookmarksRepository.isBookmarked(url)) "★" else "☆"
        val group = TabsRepository.activeGroup()
        switchAdBlock.isChecked = SettingsRepository.adBlockEnabled
        switchDesktop.isChecked = desktopFor(activeUrl() ?: "")
        tabStrip.refresh()
        refreshBookmarkBar()
        if (group?.incognito == true) {
            btnTabs.setTextColor(ThemeManager.PURPLE)
        } else {
            btnTabs.setTextColor(ThemeManager.text())
        }
        // the address pill glows when the page is secure, magenta when it is not
        try {
            urlInput.setTextColor(ThemeManager.text())
            urlInput.setHintTextColor(ThemeManager.muted())
        } catch (t: Throwable) {
            // cosmetic only
        }
    }

    private var bookmarkBarSignature = ""

    private fun refreshBookmarkBar() {
        if (!::bookmarkBar.isInitialized) return
        // 6.0: the bar is a start-page decoration. Showing it over a website resized
        // the WebView mid-scroll (which also threw long pages back to the top) and
        // it sat under the toolbar over every video.
        val onStartPage = homePage.visibility == View.VISIBLE ||
            SearchEngine.isHomeUrl(activeUrl()) || activeUrl() == BLANK_PAGE
        val items = BookmarksRepository.bookmarksIn(BookmarksRepository.FOLDER_BAR)
        val signature = SettingsRepository.bookmarkBarVisible.toString() + "|" +
            onStartPage.toString() + "|" +
            items.joinToString("|") { it.id + it.title + it.url }
        if (signature == bookmarkBarSignature) return
        bookmarkBarSignature = signature
        bookmarkBarRow.removeAllViews()
        if (!SettingsRepository.bookmarkBarVisible || !onStartPage || items.isEmpty()) {
            bookmarkBar.visibility = View.GONE
            return
        }
        bookmarkBar.visibility = View.VISIBLE
        items.forEach { bookmark ->
            val chip = TextView(this)
            chip.text = bookmark.title.ifBlank { Avatars.hostLabel(bookmark.url) }
            chip.textSize = 11.5f
            chip.maxLines = 1
            chip.ellipsize = android.text.TextUtils.TruncateAt.END
            chip.setPadding(Ui.dp(this, 8f), Ui.dp(this, 4f), Ui.dp(this, 8f), Ui.dp(this, 4f))
            chip.setTextColor(ThemeManager.text())
            chip.background = com.omni.browser.util.Ui.roundedStroke(
                ThemeManager.elevated(), ThemeManager.alpha(ThemeManager.accentColor(), 40),
                Ui.dp(this, 1f).toFloat(), Ui.dp(this, 10f).toFloat()
            )
            chip.setOnClickListener { loadInActive(bookmark.url) }
            chip.setOnLongClickListener {
                tileMenu(bookmark)
                true
            }
            bookmarkBarRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = Ui.dp(this@MainActivity, 4f) }
            )
        }
        val more = TextView(this)
        more.text = "»"
        more.textSize = 14f
        more.setPadding(Ui.dp(this, 8f), Ui.dp(this, 2f), Ui.dp(this, 8f), Ui.dp(this, 2f))
        more.setTextColor(ThemeManager.accentColor())
        more.setOnClickListener {
            Panels.bookmarks(this, { url -> openUrlInNewTab(url) }, { bookmark -> editBookmark(bookmark) })
        }
        bookmarkBarRow.addView(more)
    }

    private fun reloadOrStop() {
        val view = currentWebView() ?: return
        if (isLoading) {
            view.stopLoading()
            isLoading = false
            progress.visibility = View.GONE
            updateChrome()
        } else {
            view.reload()
        }
    }

    /**
     * Long press on back/forward: a quick list of the pages of this tab, so the
     * user can jump several steps instead of tapping one step at a time.
     */
    private fun showHistoryJump(forward: Boolean) {
        val view = currentWebView()
        if (view == null) {
            Ui.toast(this, "Open a page first")
            return
        }
        val list = view.copyBackForwardList()
        val current = list.currentIndex
        val indices = ArrayList<Int>()
        val labels = ArrayList<String>()
        if (forward) {
            for (index in current + 1 until list.size) {
                indices.add(index)
                labels.add(historyLabel(list.getItemAtIndex(index)))
            }
        } else {
            for (index in current - 1 downTo 0) {
                indices.add(index)
                labels.add(historyLabel(list.getItemAtIndex(index)))
            }
        }
        if (labels.isEmpty()) {
            Ui.toast(this, if (forward) "Already at the last page" else "Already at the first page")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(if (forward) "Pages ahead in this tab" else "Recent pages in this tab")
            .setItems(labels.toTypedArray()) { _, which ->
                val target = indices[which]
                view.goBackOrForward(target - current)
            }
            .show()
    }

    private fun historyLabel(item: WebHistoryItem?): String {
        if (item == null) return "(unknown page)"
        val title = item.title ?: ""
        val url = item.url ?: ""
        if (title.isNotBlank()) return title.take(60) + " · " + Ui.shortUrl(url)
        return Ui.shortUrl(url).ifBlank { url.take(60) }
    }

    /** Explicitly opens the keyboard; Android sometimes ignores the first tap. */
    private fun showKeyboard(view: View) {
        try {
            view.requestFocus()
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            manager.showSoftInput(view, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            view.postDelayed({
                try {
                    manager.showSoftInput(
                        view,
                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT
                    )
                } catch (t: Throwable) {
                    // ignore
                }
            }, 220L)
        } catch (t: Throwable) {
            // A missing IME must never crash the browser.
        }
    }

    private fun hideKeyboard() {
        try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            manager.hideSoftInputFromWindow(urlInput.windowToken, 0)
        } catch (t: Throwable) {
            // ignore
        }
    }

    /** Grants a WebView media request after the runtime permission is in place. */
    private fun grantMedia(request: PermissionRequest) {
        val needed = ArrayList<String>()
        request.resources.forEach { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                    if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        needed.add(android.Manifest.permission.CAMERA)
                    }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                    if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED
                    ) {
                        needed.add(android.Manifest.permission.RECORD_AUDIO)
                    }
            }
        }
        if (needed.isEmpty()) {
            try {
                request.grant(request.resources)
            } catch (t: Throwable) {
                Ui.toast(this, "Could not start the camera")
            }
            return
        }
        pendingMediaRequest = request
        try {
            requestPermissions(needed.toTypedArray(), REQUEST_MEDIA_PERMISSION)
        } catch (t: Throwable) {
            pendingMediaRequest = null
            request.deny()
            Ui.toast(this, "This device cannot grant camera access")
        }
    }

    // ------------------------------------------------------------- session

    private fun openSession() {
        val group = TabsRepository.ensureDefaultGroup()
        if (TabsRepository.tabs.isEmpty()) {
            val url = SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE }
            val tab = TabsRepository.addTab(group.id, url, "New tab")
            TabsRepository.selectTab(tab.id)
        }
        val active = TabsRepository.activeTab() ?: TabsRepository.tabs.first()
        showTab(active.id)
    }

    private fun openNewTab(url: String, groupId: String = TabsRepository.activeGroupId): String {
        val targetGroup = groupId.ifBlank { TabsRepository.ensureDefaultGroup().id }
        val tab = TabsRepository.addTab(targetGroup, url, "New tab")
        TabsRepository.selectTab(tab.id)
        showTab(tab.id)
        return tab.id
    }

    /** Opens a link outside the current group (a fresh "Home" group). */
    private fun openUrlInNewTab(url: String, outsideGroup: Boolean = false) {
        if (outsideGroup) {
            val currentGroupId = TabsRepository.activeGroupId
            val target = TabsRepository.groups.firstOrNull {
                it.id != currentGroupId && !it.incognito && !it.locked && it.name == "Home"
            } ?: TabsRepository.groups.firstOrNull {
                it.id != currentGroupId && !it.incognito && !it.locked
            } ?: TabsRepository.createGroup("Home", Ui.GROUP_COLORS[0])
            val afterId = TabsRepository.activeTabId
            val tab = TabsRepository.insertTab(target.id, afterId, url, "New tab")
            TabsRepository.selectTab(tab.id)
            showTab(tab.id)
            return
        }
        val active = TabsRepository.activeTab()
        if (TabsRepository.tabs.size == 1 && active != null && SearchEngine.isHomeUrl(active.url)) {
            TabsRepository.updateTab(active.id, url = url, touch = true)
            loadInActive(url)
            return
        }
        openNewTab(url)
    }

    /** Opens a link in a new tab without leaving the current page (Chrome style). */
    private fun openInBackground(url: String) {
        if (url.isBlank()) return
        val groupId = TabsRepository.activeGroupId.ifBlank {
            TabsRepository.ensureDefaultGroup().id
        }
        TabsRepository.insertTab(groupId, TabsRepository.activeTabId, url, "New tab")
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
        Ui.toast(this, "Opened in a new tab (background)")
    }

    /**
     * 5.0: a background tab that does *not* join the group of the current tab.
     * Home is preferred when it is not the current group, otherwise any other
     * normal group; a new one is created when the browser only has the current one.
     */
    private fun openInBackgroundOutsideGroup(url: String) {
        if (url.isBlank()) return
        val currentGroupId = TabsRepository.activeGroupId
        val target = TabsRepository.groups.firstOrNull {
            it.id != currentGroupId && !it.incognito && !it.locked && it.name == "Home"
        } ?: TabsRepository.groups.firstOrNull {
            it.id != currentGroupId && !it.incognito && !it.locked
        } ?: TabsRepository.createGroup("Home", Ui.GROUP_COLORS[0])
        TabsRepository.insertTab(target.id, TabsRepository.activeTabId, url, "New tab")
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
        Ui.toast(this, "Opened in the background · ${target.name}")
    }

    /** 5.0: a background tab that stays in the group of the current tab. */
    private fun openInBackgroundInGroup(url: String) {
        if (url.isBlank()) return
        val groupId = TabsRepository.activeGroupId.ifBlank {
            TabsRepository.ensureDefaultGroup().id
        }
        TabsRepository.insertTab(groupId, TabsRepository.activeTabId, url, "New tab")
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
        Ui.toast(this, "Opened in the background · ${TabsRepository.group(groupId)?.name ?: "this group"}")
    }

    /**
     * 5.0 "Preview page": the link opens in a live web view inside a draggable
     * bottom sheet; ⤢ promotes it to a real tab inside the originating group.
     */
    private fun openPreview(url: String) {
        if (!url.startsWith("http")) {
            Ui.toast(this, "Only web pages can be previewed")
            return
        }
        val groupId = TabsRepository.activeGroupId.ifBlank {
            TabsRepository.ensureDefaultGroup().id
        }
        try {
            preview?.close()
            val sheet = LivePreviewSheet(this, url) { target -> promotePreview(target, groupId) }
            preview = sheet
            sheet.show()
        } catch (t: Throwable) {
            Ui.toast(this, "Preview is not available: ${t.message ?: "unknown error"}")
        }
    }

    private fun promotePreview(url: String, groupId: String) {
        val gid = groupId.ifBlank { TabsRepository.ensureDefaultGroup().id }
        val tab = TabsRepository.insertTab(gid, TabsRepository.activeTabId, url, "Preview")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        showTab(tab.id)
        Ui.toast(this, "Opened in ${TabsRepository.group(gid)?.name ?: "this group"}")
    }

    /**
     * 5.0 video downloader: keeps the chosen stream in the public Movies/Omni
     * folder through MediaStore, with a progress toast. HLS playlists are
     * stitched into a single .ts file; encrypted streams are refused.
     */
    private fun downloadVideo(url: String, name: String) {
        Ui.toast(this, "Downloading ${name}…")
        Thread {
            var lastToast = 0
            val result = MediaSaver.save(this, url, name) { percent ->
                if (percent >= lastToast + 20) {
                    lastToast = percent
                    runOnUiThread { Ui.toast(this, "$name · $percent%") }
                }
            }
            runOnUiThread {
                when (result) {
                    is MediaSaver.Result.Saved ->
                        Ui.toast(this, "Saved · ${result.location}/${result.displayName}")
                    is MediaSaver.Result.Failed ->
                        Ui.toast(this, "Download failed: ${result.message}")
                }
            }
        }.start()
    }

    /** Hands the page to another installed browser (needed for Google sign-in). */
    private fun openInAnotherBrowser() {
        val url = activeUrl()
        if (!url.startsWith("http")) {
            Ui.toast(this, "Open a website first")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (t: Throwable) {
            Ui.toast(this, "No other browser is installed")
        }
    }

    /** Shows the start page on top of the current WebView without losing it. */
    private fun showHomeOverlay() {
        try {
            webViews.values.forEach { it.visibility = View.GONE }
            homePage.visibility = View.VISIBLE
            homePage.refresh()
            isLoading = false
            progress.visibility = View.GONE
            updateChrome()
        } catch (t: Throwable) {
            android.util.Log.e("OmniHome", "could not show the start page", t)
        }
    }

    private fun openHomeTab() {
        openNewTab(SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE })
    }

    private fun openIncognito() {
        val group = TabsRepository.groups.firstOrNull { it.incognito }
            ?: TabsRepository.createGroup("Incognito", 0xFF37474F.toInt(), incognito = true)
        val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "Incognito")
        TabsRepository.selectTab(tab.id)
        showTab(tab.id)
        Ui.toast(this, "Incognito: history is not saved and cookies are cleared when this group closes")
    }

    private fun promptNewGroup() {
        Ui.input(this, "New tab group", "", "Group name") { name ->
            val group = TabsRepository.createGroup(name, Ui.GROUP_COLORS[0])
            val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
            TabsRepository.selectTab(tab.id)
            showTab(tab.id)
            Ui.toast(this, "Group “${group.name}” created")
        }
    }

    private fun currentWebView(): WebView? = webViews[TabsRepository.activeTabId]

    /**
     * Releases the WebViews of tabs that are not on screen. The tab record keeps
     * its URL, so a sleeping tab reloads when it is shown again - that is what
     * gives the RAM back without losing the session.
     */
    private fun sleepBackgroundTabs(keep: Int = 2) {
        if (!SettingsRepository.sleepBackgroundTabs) return
        val active = TabsRepository.activeTabId
        val idle = webViews.keys.filter { it != active }
        val limit = keep.coerceAtLeast(0)
        if (idle.size <= limit) return
        idle.dropLast(limit).forEach { id ->
            val view = webViews.remove(id) ?: return@forEach
            Thumbnails.drop(id)
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.stopLoading()
                view.loadUrl("about:blank")
                view.destroy()
            } catch (t: Throwable) {
                // ignore: the tab is already gone
            }
        }
        TabsRepository.save()
    }

    private fun showTab(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val previous = displayedTabId
        if (previous != null && previous != tabId) {
            val previousView = webViews[previous]
            if (previousView != null && previousView.visibility == View.VISIBLE) {
                Thumbnails.capture(previous, previousView)
            }
        }
        TabsRepository.selectTab(tabId)
        // 6.0: the element editor's frame lives above the WebView, so switching tabs
        // must close it — otherwise its handles hover over the new page.
        if (editor?.isOpen() == true) {
            editor?.stop()
            editor = null
        }
        if (SearchEngine.isHomeUrl(tab.url)) {
            webViews.values.forEach { it.visibility = View.GONE }
            homePage.visibility = View.VISIBLE
            homePage.refresh()
            displayedTabId = tabId
            isLoading = false
            progress.visibility = View.GONE
            updateChrome()
            return
        }
        homePage.visibility = View.GONE
        homePage.closeKeyboard()
        var view = webViews[tabId]
        if (view == null) {
            view = createTabWebView(tab, loadNow = true)
            webViews[tabId] = view
            webContainer.addView(view)
        }
        webViews.values.forEach { it.visibility = if (it === view) View.VISIBLE else View.GONE }
        view.visibility = View.VISIBLE
        view.requestFocus()
        displayedTabId = tabId
        updateChrome()
        // keep the last two tabs warm, park the rest so the app stays light
        sleepBackgroundTabs(keep = 2)
    }

    private fun closeTab(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val url = tab.url
        val error = TabsRepository.closeTab(tabId)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        if (url.startsWith("http")) {
            ClosedTabsRepository.add(url, tab.title, tab.groupId)
        }
        Thumbnails.drop(tabId)
        webViews.remove(tabId)?.let { view ->
            try {
                webContainer.removeView(view)
                view.stopLoading()
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
        }
        if (TabsRepository.tabs.isEmpty()) {
            val group = TabsRepository.ensureDefaultGroup()
            val fresh = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
            TabsRepository.selectTab(fresh.id)
        }
        cleanupIncognito()
        showTab(TabsRepository.activeTabId)
        offerUndo(tab)
    }

    /** "You just closed a tab - redo it?" prompt, Material snackbar with UNDO. */
    private fun offerUndo(tab: com.omni.browser.data.BrowserTab) {
        try {
            val label = tab.title.ifBlank { Ui.shortUrl(tab.url) }
            Snackbar.make(
                drawerLayout,
                "Closed “" + label.take(40) + "”",
                Snackbar.LENGTH_LONG
            ).setAction("UNDO") {
                val restored = TabsRepository.restoreTab(tab.groupId, tab.url, tab.title)
                TabsRepository.selectTab(restored.id)
                ChangeBus.tabsChanged()
                showTab(restored.id)
                Ui.toast(this, "Tab restored")
            }.show()
        } catch (t: Throwable) {
            // The snackbar is a convenience, never a crash source.
        }
    }

    private fun closeCurrentTab() {
        val tabId = TabsRepository.activeTabId
        if (tabId.isEmpty()) return
        if (TabsRepository.group(TabsRepository.activeTab()?.groupId ?: "")?.locked == true) {
            Ui.toast(this, "This group is locked — unlock it in the tab switcher to close tabs")
            return
        }
        closeTab(tabId)
    }

    private fun closeAllTabs() {
        Ui.confirm(
            this,
            "Close all tabs?",
            "Every tab in every group will be closed. Recently closed tabs stays available in History.",
            "Close all"
        ) {
            val ids = TabsRepository.tabs.map { it.id }
            ids.forEach { id ->
                if (TabsRepository.group(TabsRepository.tab(id)?.groupId ?: "")?.locked != true) {
                    closeTab(id)
                }
            }
            cleanupIncognito()
            if (TabsRepository.tabs.isEmpty()) {
                val group = TabsRepository.ensureDefaultGroup()
                val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
                TabsRepository.selectTab(tab.id)
            }
            showTab(TabsRepository.activeTabId)
        }
    }

    private fun cleanupIncognito() {
        val groups = TabsRepository.groups.filter { it.incognito }
        if (groups.isEmpty()) return
        groups.forEach { group ->
            if (TabsRepository.tabsIn(group.id).isEmpty()) {
                try {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    webViews.values.forEach { view -> view.clearCache(true) }
                } catch (t: Throwable) {
                    // ignore
                }
            }
        }
    }

    private fun tabLongPress(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val options = arrayOf("Close tab", "Duplicate tab", "Move to another group", "Copy link")
        MaterialAlertDialogBuilder(this)
            .setTitle(tab.title.ifBlank { Ui.shortUrl(tab.url) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> closeTab(tabId)
                    1 -> openNewTab(tab.url, tab.groupId)
                    2 -> {
                        val groups = TabsRepository.groups.filter { it.id != tab.groupId && !it.locked }
                        if (groups.isEmpty()) {
                            Ui.toast(this, "No other unlocked group")
                        } else {
                            val names = groups.map { it.name }.toTypedArray()
                            MaterialAlertDialogBuilder(this)
                                .setTitle("Move to group")
                                .setItems(names) { _, index ->
                                    val error = TabsRepository.moveTab(tabId, groups[index].id)
                                    if (error != null) Ui.toast(this, error)
                                    tabStrip.refresh()
                                }
                                .show()
                        }
                    }
                    else -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("link", tab.url))
                        Ui.toast(this, "Link copied")
                    }
                }
            }
            .show()
    }

    // ---------------------------------------------------------- navigation

    private fun navigateToInput() {
        val input = urlInput.text.toString().trim()
        if (input.isEmpty()) return
        urlInput.clearFocus()
        hideKeyboard()
        hideSuggestions()
        val url = toUrl(input)
        urlInput.setText(if (SearchEngine.isHomeUrl(url)) "" else url)
        loadInActive(url)
    }

    private fun loadInActive(url: String) {
        val tabId = TabsRepository.activeTabId
        if (tabId.isEmpty()) {
            openNewTab(url)
            return
        }
        if (SearchEngine.isHomeUrl(url)) {
            // 6.0: going home no longer destroys the WebView. It loads about:blank,
            // which pushes one history entry, and the start page is drawn on top —
            // so the Back arrow returns to the page you left and Forward comes back.
            TabsRepository.updateTab(tabId, url = url, touch = true)
            val live = webViews[tabId]
            if (live != null) {
                try {
                    live.stopLoading()
                    if (live.url != BLANK_PAGE) {
                        live.loadUrl(BLANK_PAGE)
                    }
                } catch (t: Throwable) {
                    // ignore
                }
            }
            showHomeOverlay()
            return
        }
        TabsRepository.updateTab(tabId, url = url, touch = true)
        var view = webViews[tabId]
        if (view == null) {
            val tab = TabsRepository.tab(tabId) ?: return
            view = createTabWebView(tab, loadNow = false)
            webViews[tabId] = view
            webContainer.addView(view)
        }
        homePage.visibility = View.GONE
        view.visibility = View.VISIBLE
        webViews.values.forEach { other -> if (other !== view) other.visibility = View.GONE }
        displayedTabId = tabId
        view.loadUrl(url)
        updateChrome()
    }

    private fun openFromHome(value: String) {
        val url = toUrl(value)
        loadInActive(url)
    }

    private fun showLens() {
        openUrlInNewTab("https://lens.google.com/")
    }

    private fun toUrl(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) return input
        if (input.startsWith("about:") || input.startsWith("omni:")) {
            return if (input.startsWith("omni:")) SearchEngine.START_PAGE else input
        }
        val looksLikeHost = !input.contains(' ') &&
            (input.contains('.') || input == "localhost" || input.contains(':'))
        return if (looksLikeHost) {
            "https://$input"
        } else {
            SettingsRepository.searchEngine().searchUrl(input)
        }
    }

    private fun normalizeUrl(url: String): String {
        if (url.isBlank() || url == "about:blank" || url.startsWith("data:text/html")) {
            return SearchEngine.START_PAGE
        }
        return url
    }

    /** Hands non-web schemes (intent:, mailto:, tel:, market:, ...) to Android. */
    private fun openExternallyIfNeeded(url: String): Boolean {
        if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:")) {
            return false
        }
        if (url.startsWith("blob:") || url.startsWith("data:") || url.startsWith("javascript:")) {
            return false
        }
        try {
            if (url.startsWith("intent:")) {
                val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                startActivity(intent)
                return true
            }
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (t: ActivityNotFoundException) {
            Ui.toast(this, "No app can open this link")
        } catch (t: Throwable) {
            Ui.toast(this, "Could not open link")
        }
        return true
    }

    // -------------------------------------------------------------- actions

    private fun bookmarkButtonPressed() {
        val url = activeUrl()
        if (url.isBlank() || !url.startsWith("http")) {
            Ui.toast(this, "Open a website first")
            return
        }
        val existing: Bookmark? = BookmarksRepository.findByUrl(url)
        if (existing != null) {
            Panels.editBookmark(this, existing, url) {
                ChangeBus.bookmarksChanged()
                homePage.refresh()
                updateChrome()
                refreshBookmarkBar()
            }
        } else {
            Panels.editBookmark(this, null, url) {
                ChangeBus.bookmarksChanged()
                homePage.refresh()
                updateChrome()
                refreshBookmarkBar()
                Ui.toast(this, "Bookmarked")
            }
        }
    }

    private fun editBookmark(bookmark: Bookmark) {
        Panels.editBookmark(this, bookmark, bookmark.url) {
            ChangeBus.bookmarksChanged()
            homePage.refresh()
            updateChrome()
        }
    }

    private fun tileMenu(bookmark: Bookmark) {
        val options = arrayOf("Open", "Open in new tab", "Edit", "Remove from speed dial")
        MaterialAlertDialogBuilder(this)
            .setTitle(bookmark.title.ifBlank { Ui.shortUrl(bookmark.url) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> loadInActive(bookmark.url)
                    1 -> openUrlInNewTab(bookmark.url)
                    2 -> editBookmark(bookmark)
                    else -> {
                        BookmarksRepository.delete(bookmark.id)
                        ChangeBus.bookmarksChanged()
                        homePage.refresh()
                        Ui.toast(this, "Removed from speed dial")
                    }
                }
            }
            .show()
    }

    private fun folderMenu(folder: String) {
        if (folder == BookmarksRepository.FOLDER_SPEED_DIAL) {
            Ui.toast(this, "The default group cannot be renamed")
            return
        }
        val options = arrayOf("Rename group", "Delete group", "Add tile here")
        MaterialAlertDialogBuilder(this)
            .setTitle(folder)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> Ui.input(this, "Rename group", folder, "Name") { name ->
                        if (BookmarksRepository.renameFolder(folder, name)) {
                            homePage.refresh()
                        } else {
                            Ui.toast(this, "Could not rename that group")
                        }
                    }
                    1 -> Ui.confirm(
                        this,
                        "Delete “$folder”?",
                        "Tiles move back to Speed dial. Bookmarks are not deleted.",
                        "Delete"
                    ) {
                        BookmarksRepository.deleteFolder(folder)
                        homePage.refresh()
                    }
                    else -> Panels.editBookmark(this, null, "", folder) {
                        homePage.refresh()
                        ChangeBus.bookmarksChanged()
                    }
                }
            }
            .show()
    }

    private fun customizeHome() {
        Panels.customizeHome(
            this,
            { callback ->
                homeImageCallback = callback
                homeImageLauncher.launch("image/*")
            },
            { homePage.refresh() },
            {
                ThemeManager.applyNightMode()
                recreate()
            }
        )
    }

    private fun showZoom() {
        val host = Ui.hostOf(activeUrl())
        Panels.zoom(this, host, ZoomRepository.get(host)) { percent ->
            val view = currentWebView() ?: return@zoom
            val group = TabsRepository.activeGroup()
            if (group?.incognito != true) ZoomRepository.save()
            view.settings.textZoom = percent
        }
    }

    private fun translatePage(target: String = SettingsRepository.translateTarget) {
        val url = activeUrl()
        if (url.isBlank() || !url.startsWith("http")) {
            Ui.toast(this, "Open a website first")
            return
        }
        translateInPlace(target)
    }

    /**
     * Translates the open page by rewriting its text, so no copy of the page is
     * opened and the browser never passes through translate.goog (whose proxy
     * domain is what sites answered with a reCAPTCHA wall).
     */
    private fun translateInPlace(target: String) {
        val view = currentWebView() ?: run {
            Ui.toast(this, "Open a website first")
            return
        }
        Ui.toast(this, "Translating to " + Translator.labelFor(target) + "…")
        PageTranslator.translate(this, view, target) { count ->
            if (isFinishing || isDestroyed) return@translate
            if (count > 0) {
                Ui.toast(this, "Translated $count blocks · this tab stays the same")
            } else {
                Ui.toast(this, "Nothing to translate here — try after the page loads")
            }
        }
    }

    private fun showOriginalPage() {
        val view = currentWebView() ?: return
        PageTranslator.showOriginal(view)
        Ui.toast(this, "Showing the original text")
    }

    /** True when [url] should be loaded with the desktop user agent. */
    private fun desktopFor(url: String): Boolean {
        if (SettingsRepository.desktopMode) return true
        val host = Ui.hostOf(url)
        return host.isNotEmpty() && DesktopSitesRepository.isDesktop(host)
    }

    /**
     * 5.0: "Request desktop site" is remembered per site, like Chrome. YouTube can
     * be desktop while danbooru stays mobile — the choice is stored per host, and
     * the global switch still forces desktop everywhere.
     */
    private fun toggleDesktopMode() {
        val url = activeUrl()
        val host = Ui.hostOf(url)
        if (host.isEmpty()) {
            Ui.toast(this, "Open a website first")
            return
        }
        val nowDesktop = if (SettingsRepository.desktopMode) {
            // the global switch was on: turn it off and make this host explicit
            SettingsRepository.desktopMode = false
            SettingsRepository.save()
            DesktopSitesRepository.set(host, true)
            true
        } else {
            DesktopSitesRepository.toggle(host)
        }
        desktopMode = false
        switchDesktop.isChecked = nowDesktop
        val view = currentWebView() ?: return
        view.settings.userAgentString = if (nowDesktop) DESKTOP_UA else CHROME_UA
        view.reload()
        Ui.toast(
            this,
            if (nowDesktop) "Desktop site for $host" else "Mobile site for $host"
        )
    }

    private fun openDownload(download: Panels.DownloadOpen) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
            intent.setDataAndType(download.uri, download.mimeType.ifBlank { "*/*" })
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (t: Throwable) {
            Ui.toast(this, "No app can open ${download.fileName}")
        }
    }

    private fun showAbout() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "6.1"
        } catch (t: Throwable) {
            "2.0"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Omni Browser $version")
            .setMessage(
                "One app, every tab.\n\n" +
                    "Omni keeps your tabs, groups, bookmarks, notes and element rules on this device. " +
                    "Nothing is uploaded. Pages run sandboxed from app data, and extensions only see " +
                    "the sites they are matched to."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------------------------------------------------------- suggestions

    private var suggestionPopup: android.widget.PopupWindow? = null
    private var suggestionHolder: LinearLayout? = null

    private fun setupSuggestions() {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.setBackgroundColor(ThemeManager.elevated())
        val scroll = android.widget.ScrollView(this)
        scroll.addView(holder)
        val popup = android.widget.PopupWindow(
            scroll,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        )
        popup.isOutsideTouchable = true
        popup.isFocusable = false
        popup.elevation = Ui.dp(this, 8f).toFloat()
        suggestionHolder = holder
        suggestionPopup = popup

        urlInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                showSuggestions(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                urlInput.postDelayed({ showKeyboard(urlInput) }, 120L)
            } else {
                hideSuggestions()
            }
        }
    }

    private fun showSuggestions(query: String) {
        val holder = suggestionHolder ?: return
        val popup = suggestionPopup ?: return
        if (!urlInput.hasFocus() || query.trim().length < 1) {
            hideSuggestions()
            return
        }
        holder.removeAllViews()
        val values = ArrayList<String>()
        HistoryRepository.suggestions(query, 5).forEach { url ->
            if (!values.contains(url)) values.add(url)
        }
        BookmarksRepository.search(query).take(4).forEach { bookmark ->
            if (!values.contains(bookmark.url)) values.add(bookmark.url)
        }
        if (values.isEmpty()) {
            hideSuggestions()
            return
        }
        values.forEach { url ->
            val row = TextView(this)
            row.text = url
            row.textSize = 13f
            row.maxLines = 1
            row.ellipsize = android.text.TextUtils.TruncateAt.END
            row.setPadding(Ui.dp(this, 14f), Ui.dp(this, 10f), Ui.dp(this, 14f), Ui.dp(this, 10f))
            row.setTextColor(ThemeManager.text())
            row.setOnClickListener {
                urlInput.setText(url)
                urlInput.setSelection(url.length)
                hideSuggestions()
                navigateToInput()
            }
            holder.addView(row)
        }
        val anchor = findViewById<View>(R.id.addressPill)
        try {
            if (anchor.width <= 0) return
            popup.width = anchor.width
            if (!popup.isShowing) popup.showAsDropDown(anchor, 0, Ui.dp(this, 4f))
        } catch (t: Throwable) {
            // A popup failure must never block typing
        }
    }

    private fun hideSuggestions() {
        try {
            if (suggestionPopup?.isShowing == true) suggestionPopup?.dismiss()
        } catch (t: Throwable) {
            // ignore
        }
    }

    // ------------------------------------------------------------- find bar

    private fun openFindBar() {
        val view = currentWebView()
        if (view == null || homePage.visibility == View.VISIBLE) {
            Ui.toast(this, "Open a page to find text in it")
            return
        }
        findActive = true
        findBar.visibility = View.VISIBLE
        findInput.requestFocus()
        try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            manager.showSoftInput(findInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        } catch (t: Throwable) {
            // ignore
        }
        view.setFindListener { activeMatch, matches, done ->
            if (!done) return@setFindListener
            findCount.text = if (matches > 0) "${activeMatch.coerceAtLeast(1)}/$matches" else "0/0"
        }
    }

    private fun findAll(query: String) {
        val view = currentWebView() ?: return
        if (query.isBlank()) {
            view.clearMatches()
            findCount.text = ""
            return
        }
        view.findAllAsync(query)
    }

    private fun closeFindBar() {
        findActive = false
        findBar.visibility = View.GONE
        findInput.setText("")
        findCount.text = ""
        try {
            currentWebView()?.clearMatches()
        } catch (t: Throwable) {
            // ignore
        }
        hideKeyboard()
    }

    // -------------------------------------------------------------- webview

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTabWebView(tab: com.omni.browser.data.BrowserTab, loadNow: Boolean): WebView {
        val view = WebView(this)
        view.tag = tab.id
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.visibility = View.GONE

        view.settings.apply {
            javaScriptEnabled = SettingsRepository.javascriptEnabled
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            textZoom = ZoomRepository.get(Ui.hostOf(tab.url))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            userAgentString = if (desktopFor(tab.url)) DESKTOP_UA else CHROME_UA
            setGeolocationEnabled(false)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, SettingsRepository.thirdPartyCookies)

        view.webViewClient = omniWebViewClient
        view.webChromeClient = omniChromeClient
        view.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
        view.setOnLongClickListener { handleLongPress(view) }
        // WebView swallows long presses for its own selection UI, so the context
        // menu is armed here with a timer instead of relying on OnLongClickListener.
        val longPressRunnable = Runnable { longPressAt(view) }
        // The first tap on a page input used to be swallowed to focus the
        // WebView, so the keyboard only appeared on the second tap.
        view.setOnTouchListener { webView, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchAt = System.currentTimeMillis()
                    touchDownX = event.x
                    touchDownY = event.y
                    webView.removeCallbacks(longPressRunnable)
                    webView.postDelayed(longPressRunnable, 520L)
                    try {
                        webView.requestFocusFromTouch()
                    } catch (t: Throwable) {
                        // ignore
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(event.x - touchDownX) > Ui.dp(this, 10f) ||
                        Math.abs(event.y - touchDownY) > Ui.dp(this, 10f)
                    ) {
                        webView.removeCallbacks(longPressRunnable)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    webView.removeCallbacks(longPressRunnable)
                    webView.postDelayed({
                        // the touch listener hands us a View; the hit test lives on WebView
                        val type = (webView as? WebView)?.hitTestResult?.type ?: -1
                        lastTouchWasAnchor =
                            type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                    }, 120L)
                }

                MotionEvent.ACTION_CANCEL -> {
                    webView.removeCallbacks(longPressRunnable)
                }
            }
            false
        }
        attachStealth(view)
        attachBridge(view)
        if (loadNow) loadInto(view, tab.url)
        return view
    }

    private fun loadInto(view: WebView, url: String) {
        if (SearchEngine.isHomeUrl(url)) {
            view.loadUrl("about:blank")
        } else {
            view.loadUrl(url)
        }
    }

    private val omniWebViewClient = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url.toString()
            // 6.0: an ad network in the address bar is never what the user wanted,
            // whether it arrived as a redirect, a script or a hijacked tap.
            if (request.isForMainFrame && Blocker.isKnownAdHost(target) &&
                !lastTouchWasAnchor
            ) {
                Ui.toast(this@MainActivity, "Blocked an ad page: " + Ui.hostOf(target))
                return true
            }
            if (isClickHijack(view, target, request.isRedirect)) {
                Ui.toast(this@MainActivity, "Blocked a forced redirect to " + Ui.hostOf(target))
                return true
            }
            return openExternallyIfNeeded(target)
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? {
            if (request.isForMainFrame) return null
            return try {
                if (Blocker.isBlocked(request.url.toString())) {
                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                } else {
                    null
                }
            } catch (t: Throwable) {
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            super.onPageStarted(view, url, favicon)
            try {
                view.evaluateJavascript(StealthScript.SCRIPT, null)
            } catch (t: Throwable) {
                // older WebView: the document-start hook is not available either
            }
            val tabId = view.tag as? String ?: return
            val clean = normalizeUrl(url)
            // the blank "go home" page belongs to the start page, not to the tab url
            val storedStart = if (clean == BLANK_PAGE) SearchEngine.START_PAGE else clean
            TabsRepository.updateTab(tabId, url = storedStart, touch = true)
            if (TabsRepository.activeTabId == tabId) {
                if (!SearchEngine.isHomeUrl(clean) && clean != BLANK_PAGE &&
                    homePage.visibility == View.VISIBLE
                ) {
                    // a real page is taking over: hide the start page overlay
                    homePage.visibility = View.GONE
                    homePage.closeKeyboard()
                    view.visibility = View.VISIBLE
                }
                isLoading = true
                progress.visibility = View.VISIBLE
                progress.progress = 0
                btnReload.text = "✕"
                if (!urlInput.hasFocus()) {
                    urlInput.setText(if (SearchEngine.isHomeUrl(clean)) "" else clean)
                }
                updateChrome()
            }
            injectForPage(view, clean, "start")
        }

        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            val tabId = view.tag as? String ?: return
            val clean = normalizeUrl(url)
            // 6.0: the blank page used by "go home" belongs to the start page
            val stored = if (clean == BLANK_PAGE) SearchEngine.START_PAGE else clean
            TabsRepository.updateTab(tabId, url = stored)
            if (clean == BLANK_PAGE) {
                if (TabsRepository.activeTabId == tabId) showHomeOverlay()
                return
            }
            applyZoom(view, clean)
            injectForPage(view, clean, "end")
            recordHistory(tabId, clean, view.title ?: "")
            if (TabsRepository.activeTabId == tabId) {
                isLoading = false
                progress.visibility = View.GONE
                updateChrome()
                maybeHighlight(view)
            }
            maybeAutoTranslate(view, tabId, clean)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            val tabId = view.tag as? String ?: return
            if (url == BLANK_PAGE) {
                TabsRepository.updateTab(tabId, url = SearchEngine.START_PAGE, touch = false)
            } else if (!url.startsWith("about:")) {
                TabsRepository.updateTab(tabId, url = url, touch = false)
            }
            if (TabsRepository.activeTabId == tabId) {
                if (!urlInput.hasFocus()) {
                    urlInput.setText(if (url.startsWith("about:")) "" else url)
                }
                updateChrome()
            }
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError
        ) {
            if (request.isForMainFrame) {
                Ui.toast(this@MainActivity, "Could not load page: ${error.description}")
            }
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: android.webkit.RenderProcessGoneDetail
        ): Boolean {
            val tabId = view.tag as? String
            webViews.remove(tabId)
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
            if (tabId != null) {
                Ui.toast(this@MainActivity, "This page ran out of memory — reloading it")
                mainHandler.post { if (TabsRepository.tab(tabId) != null) showTab(tabId) }
            }
            return true
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: android.net.http.SslError
        ) {
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("Certificate problem")
                .setMessage(
                    "The certificate for ${error.url} is not trusted (error ${error.primaryError}). " +
                        "Continue only if you trust this network."
                )
                .setNegativeButton("Cancel") { _, _ -> handler.cancel() }
                .setPositiveButton("Continue anyway") { _, _ -> handler.proceed() }
                .show()
        }
    }

    private val omniChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (view.tag != TabsRepository.activeTabId) return
            progress.progress = newProgress
            isLoading = newProgress < 100
            progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            if (newProgress >= 100) btnReload.text = "⟳"
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            super.onReceivedIcon(view, icon)
            if (icon == null) return
            val url = view.url ?: return
            Favicons.put(this@MainActivity, url, icon)
            tabStrip.refresh()
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            val tabId = view.tag as? String ?: return
            if (!title.isNullOrBlank()) {
                TabsRepository.updateTab(tabId, title = title, touch = false)
                if (TabsRepository.activeTabId == tabId) updateChrome()
            }
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams
        ): Boolean {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = filePathCallback
            return try {
                fileChooserLauncher.launch(fileChooserParams.createIntent())
                true
            } catch (t: Throwable) {
                pendingFileCallback = null
                Ui.toast(this@MainActivity, "No file picker available on this device")
                false
            }
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val origin = request.origin?.host ?: "This page"
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("Camera and microphone")
                .setMessage(
                    "$origin asks for the camera or microphone. Sites need this to sign in " +
                        "with a selfie check, to upload a video or to record one."
                )
                .setNegativeButton("Block") { _, _ -> request.deny() }
                .setPositiveButton("Allow") { _, _ -> grantMedia(request) }
                .setOnCancelListener { request.deny() }
                .show()
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message
        ): Boolean {
            // Popunders and ad popups open a window without a tap. Real popups
            // (window.open from a click) are still shown, unless they point at an ad
            // network — those were the tabs that "trashed" the session in 5.0.
            if (SettingsRepository.blockPopups && !isUserGesture && !isDialog) {
                return true
            }
            if (isUserGesture && System.currentTimeMillis() - lastTouchAt > 1500) {
                // a stale gesture: the page waited and then opened a window
                return true
            }
            val groupId = TabsRepository.activeGroupId.ifBlank {
                TabsRepository.ensureDefaultGroup().id
            }
            val tab = TabsRepository.addTab(groupId, "about:blank", "New tab")
            val popupView = createTabWebView(tab, loadNow = false)
            webViews[tab.id] = popupView
            webContainer.addView(popupView)
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popupView
            resultMsg.sendToTarget()
            mainHandler.post {
                TabsRepository.selectTab(tab.id)
                showTab(tab.id)
            }
            return true
        }

        override fun onJsPrompt(
            view: WebView,
            url: String,
            message: String,
            defaultValue: String,
            result: JsPromptResult
        ): Boolean {
            val input = EditText(this@MainActivity)
            input.setText(defaultValue)
            val wrapper = FrameLayout(this@MainActivity)
            val pad = Ui.dp(this@MainActivity, 20f)
            wrapper.setPadding(pad, Ui.dp(this@MainActivity, 8f), pad, 0)
            wrapper.addView(input)
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(Ui.hostOf(view.url.orEmpty()).ifBlank { "This page asks" })
                .setMessage(message)
                .setView(wrapper)
                .setCancelable(false)
                .setNegativeButton("Cancel") { _, _ -> result.cancel() }
                .setPositiveButton("OK") { _, _ -> result.confirm(input.text.toString()) }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onJsAlert(
            view: WebView,
            url: String,
            message: String,
            result: JsResult
        ): Boolean {
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(Ui.hostOf(view.url.orEmpty()).ifBlank { "This page says" })
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("OK") { _, _ -> result.confirm() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }

        override fun onJsConfirm(
            view: WebView,
            url: String,
            message: String,
            result: JsResult
        ): Boolean {
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(Ui.hostOf(view.url.orEmpty()).ifBlank { "This page asks" })
                .setMessage(message)
                .setCancelable(false)
                .setNegativeButton("Cancel") { _, _ -> result.cancel() }
                .setPositiveButton("OK") { _, _ -> result.confirm() }
                .setOnCancelListener { result.cancel() }
                .show()
            return true
        }
    }

    // ------------------------------------------------------------- blocking

    /**
     * 5.0: setting textZoom always forces a full relayout, and on long pages that
     * relayout was what threw the reader back to the top while scrolling up. Now
     * the value is applied only when it actually differs, and the scroll offset is
     * restored around the change.
     */
    private fun applyZoom(view: WebView, url: String) {
        try {
            val host = Ui.hostOf(url)
            if (host.isEmpty()) return
            val target = ZoomRepository.get(host)
            if (view.settings.textZoom == target) return
            val scroll = view.scrollY
            view.settings.textZoom = target
            if (scroll > 0) {
                view.postDelayed({
                    try {
                        if (view.scrollY != scroll) view.scrollTo(view.scrollX, scroll)
                    } catch (t: Throwable) {
                        // the view may already be gone
                    }
                }, 90L)
            }
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun recordHistory(tabId: String, url: String, title: String) {
        if (!url.startsWith("http")) return
        val group = TabsRepository.group(TabsRepository.tab(tabId)?.groupId ?: "")
        if (group?.incognito == true) return
        HistoryRepository.add(url, title)
    }

    private var lastAutoTranslation: String? = null

    private fun maybeAutoTranslate(view: WebView, tabId: String, url: String) {
        if (!SettingsRepository.autoTranslatePages) return
        if (!url.startsWith("http")) return
        if (url.contains("translate.goog")) return
        val group = TabsRepository.group(TabsRepository.tab(tabId)?.groupId ?: "")
        if (group?.incognito == true) return
        val key = tabId + "|" + url
        if (lastAutoTranslation == key) return
        lastAutoTranslation = key
        try {
            PageTranslator.translate(this, view, SettingsRepository.translateTarget) { count ->
                if (count > 0) Ui.toast(this, "Auto-translated to " + Translator.labelFor(SettingsRepository.translateTarget))
            }
        } catch (t: Throwable) {
            // ignore
        }
    }

    /**
     * 5.0: pages get a small, permanent hygiene pass.
     *
     * It removes overlay nodes a previous editor or picker session may have left
     * behind (the stray blue square in the top-left corner was the WebView tap
     * highlight painted over such a node), disables that tap highlight, and
     * stops the page from stealing the scroll offset on its own.
     */
    private val pageHygieneScript = """
(function () {
  try {
    var ids = ['__omni_editor_root', 'omni-picker-overlay', 'omni-picker-label',
               'omni-picker-bar', 'omni-picker-style'];
    for (var i = 0; i < ids.length; i++) {
      var node = document.getElementById(ids[i]);
      if (node && node.parentNode) { node.parentNode.removeChild(node); }
    }
    var stray = document.querySelectorAll('[data-omni-preview]');
    for (var s = 0; s < stray.length; s++) {
      stray[s].style.removeProperty('outline');
      stray[s].style.removeProperty('background-color');
      stray[s].removeAttribute('data-omni-preview');
    }
    if (!document.getElementById('__omni_hygiene')) {
      var style = document.createElement('style');
      style.id = '__omni_hygiene';
      style.textContent = '*{-webkit-tap-highlight-color:transparent !important}' +
        'html{overscroll-behavior-y:contain}';
      (document.head || document.documentElement).appendChild(style);
    }
    window.__omniEditorActive = false;
  } catch (e) {}
})();
    """.trimIndent()

    private fun injectForPage(view: WebView, url: String, phase: String) {
        if (!url.startsWith("http")) return
        if (phase == "start") {
            view.evaluateJavascript(pageHygieneScript, null)
            applyBlockerCss(view, url)
            applyRules(view, url)
            ExtensionsRepository.injectionScripts(url, "start").forEach { script ->
                view.evaluateJavascript(script, null)
            }
        } else {
            ExtensionsRepository.injectionScripts(url, "end").forEach { script ->
                view.evaluateJavascript(script, null)
            }
            applyRules(view, url)
            applyBlockerCss(view, url)
            view.evaluateJavascript(ContextScript.SCRIPT, null)
            if (SettingsRepository.adBlockEnabled) {
                view.evaluateJavascript(AdGuardScript.SCRIPT, null)
            }
        }
    }

    private fun applyRules(view: WebView, url: String) {
        try {
            val rules = RulesRepository.enabledRulesFor(url)
            if (rules.isEmpty()) return
            view.evaluateJavascript(RuleScript.build(rules), null)
        } catch (t: Throwable) {
            // A bad selector must never break browsing.
        }
    }

    private fun applyBlockerCss(view: WebView, url: String) {
        try {
            val css = Blocker.cosmeticCss(Ui.hostOf(url))
            if (css.isEmpty()) return
            view.evaluateJavascript(cosmeticScript(css), null)
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun cosmeticScript(css: String): String =
        "(function(){try{var old=document.getElementById('omni-cosmetic');" +
            "if(old&&old.parentNode)old.parentNode.removeChild(old);" +
            "var s=document.createElement('style');s.id='omni-cosmetic';s.textContent=" +
            JSONObject.quote(css) +
            ";(document.head||document.documentElement).appendChild(s);}catch(e){}})();"

    private fun applyRulesNow() {
        val view = currentWebView() ?: return
        val url = view.url ?: return
        applyRules(view, url)
        applyBlockerCss(view, url)
    }

    // --------------------------------------------------------------- editor

    private fun startElementEditor() {
        val view = currentWebView()
        val url = activeUrl()
        if (view == null || !url.startsWith("http") || homePage.visibility == View.VISIBLE) {
            Ui.toast(this, "Open a website first, then tap an element")
            return
        }
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER
            )
        ) {
            Ui.toast(this, "The element editor needs Android System WebView 88 or newer")
            return
        }
        editor?.stop()
        val host = Ui.hostOf(url)
        val instance = ElementEditor(this, view, host) { applyRulesNow() }
        editor = instance
        instance.start()
        Ui.toast(this, "Tap an element · drag the handles to resize it")
    }

    private fun maybeHighlight(view: WebView) {
        val ruleId = pendingHighlightRuleId ?: return
        pendingHighlightRuleId = null
        val rule = RulesRepository.find(ruleId) ?: return
        try {
            view.evaluateJavascript(RuleScript.build(listOf(rule), RuleScript.MODE_HIGHLIGHT), null)
            Ui.toast(this, "Previewing “${rule.label}” on this page")
        } catch (t: Throwable) {
            Ui.toast(this, "Preview failed")
        }
    }

    // ---------------------------------------------------------------- bridge

    private fun attachBridge(view: WebView) {
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(
                androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER
            )
        ) {
            return
        }
        try {
            val listener = androidx.webkit.WebViewCompat.WebMessageListener { webView, message, sourceOrigin, _, replyProxy ->
                onBridgeMessage(webView, message.data ?: "", sourceOrigin, replyProxy)
            }
            androidx.webkit.WebViewCompat.addWebMessageListener(view, "OmniBridge", setOf("*"), listener)
        } catch (t: Throwable) {
            // Older WebView builds: extensions and the editor stay disabled safely.
        }
    }

    private fun onBridgeMessage(
        view: WebView,
        raw: String,
        origin: Uri,
        replyProxy: androidx.webkit.JavaScriptReplyProxy
    ) {
        if (raw.isEmpty() || raw.length > 512 * 1024) return
        val currentUrl = view.url ?: return
        if (!sameOrigin(currentUrl, origin)) return
        val json = try {
            JSONObject(raw)
        } catch (t: Throwable) {
            return
        }
        when (json.optString("type")) {
            "context" -> {
                val payload = json.optJSONObject("payload") ?: return
                mainHandler.post { showContextMenu(payload) }
            }
            "editor-select" -> {
                val payload = json.optJSONObject("payload") ?: return
                mainHandler.post { editor?.onSelect(payload) }
            }
            "editor-geometry" -> {
                val payload = json.optJSONObject("payload") ?: return
                mainHandler.post { editor?.onGeometry(payload) }
            }
            "ext-storage-get", "ext-storage-set", "ext-storage-remove", "ext-runtime-message" -> {
                val requestId = json.optString("id")
                val response = ExtensionsRepository.handleBridgeMessage(
                    json.optString("ext"),
                    json.optString("type"),
                    json.optJSONObject("payload")
                )
                val envelope = JSONObject().put("id", requestId).put("data", response)
                try {
                    replyProxy.postMessage(envelope.toString())
                } catch (t: Throwable) {
                    // reply proxy can be gone if the page navigated away
                }
            }
        }
    }

    private fun sameOrigin(currentUrl: String, origin: Uri): Boolean {
        val current = try {
            Uri.parse(currentUrl)
        } catch (t: Throwable) {
            return false
        }
        val currentHost = current.host?.lowercase() ?: return false
        val originHost = origin.host?.lowercase() ?: return false
        if (current.scheme != origin.scheme) return false
        return currentHost == originHost
    }

    // --------------------------------------------------------- context menu

    private var lastNativeLongPress = 0L

    /**
     * 6.1: the long-press menu is Chrome's bottom sheet now.
     *
     * Same actions as before, but grouped the way Chrome groups them ("Open",
     * "Copy & share", "Image", "Video", "Selection"), each row with an icon tile,
     * and a header that shows the site icon, the text you pressed and its address.
     */
    private fun showContextMenu(payload: JSONObject) {
        val now = System.currentTimeMillis()
        if (now - lastContextMenuAt < 450) return
        lastContextMenuAt = now
        val link = payload.optString("href")
        val image = payload.optString("src")
        val linkText = payload.optString("text")
        val selection = payload.optString("selection")
        val video = payload.optString("video")
        val isImage = payload.optBoolean("isImage")
        val pageHost = Ui.hostOf(activeUrl())

        fun copyText(label: String, value: String) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            Ui.toast(this, Ui.shortUrl(value).ifBlank { "Copied" } + " copied")
        }

        val sections = ArrayList<com.omni.browser.ui.ChromeMenuSheet.Section>()
        val headerText: String
        val headerSub: String

        if (link.isNotBlank()) {
            headerText = linkText.ifBlank { Ui.hostOf(link) }
                .replace(Regex("\\s+"), " ").trim().take(90)
            headerSub = Ui.shortUrl(link)
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Open",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⧉", "Open in new tab", "In the background, outside this group") {
                            openInBackgroundOutsideGroup(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("▤", "Open in new tab in group", currentGroupName()) {
                            openInBackgroundInGroup(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("◐", "Open in incognito tab") {
                            openInIncognitoTab(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("◉", "Preview page", "Read it here without leaving the tab") {
                            openPreview(link)
                        }
                    )
                )
            )
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Copy & share",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy link address") {
                            copyText("link", link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy link text") {
                            copyText("link text", linkText.ifBlank { link })
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("↗", "Share link") {
                            try {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, link)
                                }
                                startActivity(Intent.createChooser(send, "Share link"))
                            } catch (t: Throwable) {
                                Ui.toast(this, "Nothing to share with")
                            }
                        }
                    )
                )
            )
        } else {
            headerText = when {
                selection.isNotBlank() -> selection.take(90)
                isImage && image.isNotBlank() -> "Image"
                video.isNotBlank() -> "Video"
                else -> "Page"
            }
            headerSub = pageHost
        }

        if (isImage && image.isNotBlank()) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Image",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⬇", "Download image") {
                            startDownload(image, null, null, null)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("▣", "Open image in new tab") {
                            openUrlInNewTab(image)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy image address") {
                            copyText("image", image)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("文", "Translate text in image") {
                            openUrlInNewTab(Translator.imageUrl(image))
                        }
                    )
                )
            )
        }
        if (video.isNotBlank()) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Video",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⬇", "Download video") {
                            startDownload(video, null, null, "video/mp4")
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("▣", "Open video in new tab") {
                            openUrlInNewTab(video)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy video address") {
                            copyText("video", video)
                        }
                    )
                )
            )
        }
        if (selection.isNotBlank()) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Selected text",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy") {
                            copyText("selection", selection)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("⌕", "Search for this text") {
                            openUrlInNewTab(SettingsRepository.searchEngine().searchUrl(selection))
                        }
                    )
                )
            )
        }

        if (sections.isEmpty()) {
            Ui.toast(this, "Nothing to do with this element")
            return
        }
        com.omni.browser.ui.ChromeMenuSheet.show(
            this,
            headerText.ifBlank { pageHost.ifBlank { "Page element" } },
            headerSub,
            if (link.isNotBlank()) link else activeUrl(),
            sections
        )
    }

    /** Name of the group the current tab lives in, for the "in group" row. */
    private fun currentGroupName(): String {
        val group = TabsRepository.activeGroup()
        return if (group == null) "This group" else "In “${group.name}”"
    }

    /** 6.1: Chrome's "Open in incognito tab". */
    private fun openInIncognitoTab(url: String) {
        val group = TabsRepository.groups.firstOrNull { it.incognito }
            ?: TabsRepository.createGroup("Incognito", 0xFF37474F.toInt(), incognito = true)
        val tab = TabsRepository.addTab(group.id, url, "Incognito")
        TabsRepository.selectTab(tab.id)
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        showTab(tab.id)
        Ui.toast(this, "Opened in the incognito group")
    }

    // ------------------------------------------------- 4.0 browser mechanics

    /** Makes the WebView answer bot checks like a real Chrome for Android. */
    private fun attachStealth(view: WebView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(view, StealthScript.SCRIPT, setOf("*"))
            }
        } catch (t: Throwable) {
            // the onPageStarted fallback covers this
        }
    }

    /**
     * Long press anywhere on the page. The element under the finger is asked
     * first so images, videos and links all get a menu, then the WebView hit
     * test fills in what the script could not see.
     */
    private fun longPressAt(view: WebView) {
        val scale = try {
            view.scale.takeIf { it > 0f } ?: 1f
        } catch (t: Throwable) {
            1f
        }
        val pointX = ((touchDownX + view.scrollX) / scale).toInt()
        val pointY = ((touchDownY + view.scrollY) / scale).toInt()
        val script = """
(function () {
  try {
    var el = document.elementFromPoint($pointX, $pointY);
    var out = {};
    if (!el) return '{}';
    var img = el.tagName === 'IMG' ? el : (el.querySelector ? el.querySelector('img') : null);
    if (img) {
      var src = img.currentSrc || img.src || '';
      if (src) { out.src = src; out.isImage = true; }
    }
    var vid = el.tagName === 'VIDEO' ? el : (el.querySelector ? el.querySelector('video') : null);
    if (vid) {
      var vsrc = vid.currentSrc || vid.src || '';
      if (!vsrc) {
        var sources = vid.querySelectorAll('source');
        if (sources.length) vsrc = sources[0].src || '';
      }
      if (vsrc) out.video = vsrc;
    }
    var a = el.closest ? el.closest('a[href]') : (el.tagName === 'A' ? el : null);
    if (a && a.href) out.href = a.href;
    var sel = window.getSelection ? String(window.getSelection()) : '';
    if (sel) out.selection = sel;
    return JSON.stringify(out);
  } catch (e) { return '{}'; }
})()
"""
        view.evaluateJavascript(script) { result ->
            val payload = decodeJsPayload(result)
            val hit = view.hitTestResult
            val hitType = hit?.type ?: -1
            val extra = hit?.extra
            if (!payload.has("href") && !extra.isNullOrBlank() &&
                (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
            ) {
                payload.put("href", extra)
            }
            if (hitType == WebView.HitTestResult.IMAGE_TYPE && !extra.isNullOrBlank() &&
                !payload.has("src")
            ) {
                payload.put("src", extra)
                payload.put("isImage", true)
            }
            if (payload.length() == 0) return@evaluateJavascript
            showContextMenu(payload)
        }
    }

    private fun decodeJsPayload(result: String?): JSONObject {
        if (result.isNullOrBlank() || result == "null") return JSONObject()
        val text = try {
            val parsed = JSONTokener(result).nextValue()
            parsed as? String ?: ""
        } catch (t: Throwable) {
            ""
        }
        if (text.isBlank()) return JSONObject()
        return try {
            JSONObject(text)
        } catch (t: Throwable) {
            JSONObject()
        }
    }

    /**
     * True when a page pushes the browser to another site without the user
     * tapping a link: the classic forced redirect to a junk / ad site.
     */
    private fun isClickHijack(view: WebView, target: String, isRedirect: Boolean): Boolean {
        if (!SettingsRepository.blockHijackRedirects) return false
        if (!target.startsWith("http")) return false
        if (isRedirect) return false
        val currentHost = Ui.hostOf(view.url ?: activeUrl())
        val targetHost = Ui.hostOf(target)
        if (currentHost.isBlank() || targetHost.isBlank()) return false
        if (currentHost == targetHost) return false
        if (targetHost.endsWith("." + currentHost) || currentHost.endsWith("." + targetHost)) return false
        if (HistoryRepository.knowsHost(targetHost)) return false
        if (TRUSTED_REDIRECTS.any { targetHost == it || targetHost.endsWith("." + it) }) return false
        val sinceTouch = System.currentTimeMillis() - lastTouchAt
        // no tap for a while = an automatic redirect
        if (sinceTouch > 1200) return true
        // a tap that did not land on a link cannot be the reason for the jump
        return !lastTouchWasAnchor
    }

    /**
     * Sign-in and payment hops a page is allowed to start without a tap. Blocking
     * one of these would look like a broken login, which is worse than an ad.
     */
    private val TRUSTED_REDIRECTS = listOf(
        "accounts.google.com", "accounts.youtube.com", "myaccount.google.com",
        "login.microsoftonline.com", "login.live.com", "appleid.apple.com",
        "facebook.com", "twitter.com", "x.com", "discord.com", "steampowered.com",
        "paypal.com", "stripe.com", "checkout.stripe.com", "line.me", "access.line.me"
    )

    private fun showWebPanelPicker() {
        WebPanelsRepository.load()
        val panels = WebPanelsRepository.panels
        if (panels.isEmpty()) {
            pinCurrentToPanel()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Web panels")
            .setItems(panels.map { it.title }.toTypedArray()) { _, which ->
                webPanels.show(panels[which].id)
            }
            .setNeutralButton("Pin this page") { _, _ -> pinCurrentToPanel() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun pinCurrentToPanel() {
        val url = activeUrl()
        if (!url.startsWith("http")) {
            Ui.toast(this, "Open a website first")
            return
        }
        val title = TabsRepository.activeTab()?.title?.takeIf { it.isNotBlank() }
            ?: Ui.hostOf(url)
        val panel = WebPanelsRepository.add(url, title)
        if (panel == null) {
            Ui.toast(this, "That page cannot be pinned")
            return
        }
        Ui.toast(this, "Pinned “${panel.title}” to the web panels")
        webPanels.show(panel.id)
    }

    private fun handleLongPress(view: WebView): Boolean {
        val result = view.hitTestResult ?: return false
        val extra = result.extra
        return when (result.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE,
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                if (extra.isNullOrBlank()) {
                    false
                } else {
                    lastNativeLongPress = System.currentTimeMillis()
                    val payload = JSONObject()
                        .put("href", extra)
                        .put("text", "")
                        .put("src", if (result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) extra else "")
                        .put("isImage", result.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
                    showContextMenu(payload)
                    true
                }
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                if (extra.isNullOrBlank()) {
                    false
                } else {
                    lastNativeLongPress = System.currentTimeMillis()
                    showContextMenu(
                        JSONObject().put("href", "").put("src", extra).put("isImage", true)
                    )
                    true
                }
            }
            else -> false
        }
    }

    // -------------------------------------------------------------- download

    private fun startDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Ui.toast(this, "This page generated the file in memory — open it first, then download")
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadUrl = url
            requestPermissions(
                arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
                REQUEST_STORAGE_PERMISSION
            )
            return
        }
        enqueueDownload(url, userAgent, contentDisposition, mimeType)
    }

    private fun enqueueDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimeType)
            request.setTitle(fileName)
            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            if (!userAgent.isNullOrBlank()) request.addRequestHeader("User-Agent", userAgent)
            CookieManager.getInstance().getCookie(url)?.let { cookie ->
                if (cookie.isNotBlank()) request.addRequestHeader("Cookie", cookie)
            }
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            DownloadsRepository.add(url, fileName, mimeType ?: "", id)
            Ui.toast(this, "Download started: $fileName")
        } catch (t: Throwable) {
            Ui.toast(this, "Download failed: ${t.message}")
        }
    }

    // --------------------------------------------------------------- intents

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_ARM_PICK, false)) {
            intent.removeExtra(EXTRA_ARM_PICK)
            intent.data = null
            mainHandler.postDelayed({ startElementEditor() }, 400)
            return
        }
        val previewRuleId = intent.getStringExtra(EXTRA_PREVIEW_RULE)
        val data = intent.dataString
        when {
            !previewRuleId.isNullOrEmpty() -> {
                intent.removeExtra(EXTRA_PREVIEW_RULE)
                intent.data = null
                val rule = RulesRepository.find(previewRuleId)
                if (rule == null) {
                    Ui.toast(this, "Rule not found")
                } else {
                    pendingHighlightRuleId = rule.id
                    openUrlInNewTab(rule.sourceUrl.ifBlank { "https://${rule.site}" })
                }
            }
            !data.isNullOrEmpty() && (data.startsWith("http://") || data.startsWith("https://")) -> {
                intent.data = null
                openUrlInNewTab(data)
            }
        }
    }
}
