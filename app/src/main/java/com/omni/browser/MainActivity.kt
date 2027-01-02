package com.omni.browser

import com.omni.browser.browser.BlankPageCheck
import com.omni.browser.ui.GroupPanel

import android.annotation.SuppressLint
import android.app.ActivityManager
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
import com.omni.browser.browser.CapitalizeScript
import com.omni.browser.browser.LongPressScript
import com.omni.browser.browser.SearchSuggest
import com.omni.browser.browser.SiteIdentity
import com.omni.browser.browser.AbuseList
import com.omni.browser.browser.ScreenLock
import com.omni.browser.browser.Blocker
import com.omni.browser.data.BlockLevel
import com.omni.browser.browser.DnsProviders
import com.omni.browser.browser.SecureDns
import com.omni.browser.browser.ScrollDiagnostics
import com.omni.browser.browser.KeepAliveScript
import com.omni.browser.browser.PageGuard
import com.omni.browser.browser.ScrollMemory
import com.omni.browser.browser.PageZoom
import com.omni.browser.browser.PinchFreeze
import com.omni.browser.browser.PinchWebView
import com.omni.browser.browser.AdOverlayGuard
import com.omni.browser.browser.VideoAdSkipper
import com.omni.browser.browser.ContextScript
import com.omni.browser.browser.FeedPager
import com.omni.browser.browser.RuleScript
import com.omni.browser.browser.StealthScript
import com.omni.browser.data.BackupManager
import com.omni.browser.data.Bookmark
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.SignInRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.ClosedTabsRepository
import com.omni.browser.data.DesktopSitesRepository
import com.omni.browser.data.DownloadsRepository
import com.omni.browser.data.HistoryRepository
import com.omni.browser.data.NoteEntry
import com.omni.browser.data.NotesRepository
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.SearchHistoryRepository
import com.omni.browser.data.SiteAppsRepository
import com.omni.browser.data.TabsRepository
import com.omni.browser.data.ZoomRepository
import com.omni.browser.ui.BookmarksActivity
import com.omni.browser.ui.LivePreviewSheet
import com.omni.browser.ui.FiltersActivity
import com.omni.browser.ui.HomePageView
import com.omni.browser.ui.Panels
import com.omni.browser.ui.SettingsActivity
import com.omni.browser.ui.TabStripView
import com.omni.browser.ui.TabsActivity
import com.omni.browser.util.Favicons
import com.omni.browser.util.MediaSaver
import com.omni.browser.browser.MediaSniffer
import com.omni.browser.util.Connectivity
import com.omni.browser.util.PageTranslator
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Thumbnails
import com.omni.browser.util.Translator
import com.omni.browser.util.Keyboard
import com.omni.browser.util.Ui
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream

class MainActivity : BaseActivity() {

    companion object {
        const val EXTRA_PREVIEW_RULE = "preview_rule"

        /** 35.0: the window a "New window" task shows; its tabs are its own. */
        const val EXTRA_WINDOW_ID = "window_id"

        /** 36.0: the address a new window opens with, from a link's "Open in new window". */
        const val EXTRA_START_URL = "start_url"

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
    private var lastTouchAt = 0L
    private var lastTouchWasAnchor = false
    private var touchDownX = 0f
    /** 31.0: the address box had the focus when the current touch went down. */
    private var typingAtDown = false

    /** 35.0: the window this activity shows. The main window is the one the launcher opens. */
    private var windowId = TabsRepository.MAIN_WINDOW
    /** 31.2: typing was ended on purpose (Done/Go, closing the app) during the current touch. */
    private var typingEnded = false
    private var addressSwipe = false
    private var touchDownY = 0f
    // 10.0: one touch makes at most one long-press menu. The touch timer and the WebView's
    // own long-click both ask for the press; the first one served for a touch wins.
    private var touchSerial = 0L
    private var longPressServedFor = -1L
    private var lastContextMenuAt = 0L
    /** 7.0: the last URL a tab showed that was not an ad destination. */
    private val lastSafeUrl = HashMap<String, String>()
    /** 7.0: popup tab id -> the tab that opened it, used to kill duplicates. */
    private val popupOwner = HashMap<String, String>()
    /** 7.0: when a popup was created, so duplicates are only killed early. */
    private val popupBornAt = HashMap<String, Long>()
    /**
     * 7.1: a popup tab exists but has not navigated anywhere yet. It is *not*
     * shown and it is closed again if it never gets a real page, so an ad can no
     * longer leave an empty "New tab" behind (and can no longer steal the tab you
     * were reading).
     */
    private val popupPending = HashSet<String>()
    // 27.0: the address each tab shows, kept for the network thread (WebView methods are UI only)
    private val openPageUrl = java.util.concurrent.ConcurrentHashMap<String, String>()
    // 27.0: popups the reader opened with a tap: they are not judged by the ad-address heuristics
    private val userPopups = HashSet<String>()
    private var preview: LivePreviewSheet? = null
    private var wordLookup: com.omni.browser.ui.WordLookupSheet? = null
    private lateinit var btnTranslate: TextView
    private lateinit var btnShield: TextView
    private lateinit var btnBack: TextView
    private lateinit var btnForward: TextView
    private lateinit var btnReload: TextView
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private lateinit var switchAdBlock: Switch
    private lateinit var switchDesktop: Switch
    private lateinit var switchCapitalize: Switch
    private lateinit var switchFeedPages: Switch

    private val webViews = HashMap<String, WebView>()
    // 31.0: the page state of tabs that are asleep (their WebView is released)
    private val sleepingStates = HashMap<String, Bundle>()

    // 30.6: hosts a private tab visited; their cookies are cleared when the private group closes
    private val incognitoHosts = HashSet<String>()
    // 14.0: a blank page is loaded again once from a clean start; this remembers which
    private val blankRetried = HashSet<String>()
    // 11.0: the tabs whose next finished load may put the reader back where they were: the
    // tabs restored at app start, and a reload. Any other load (a link, a next-page button,
    // a typed address) starts at the top of the page.
    /**
     * 12.0: the tabs whose next load is a reload or a restart, and the address each one was
     * for. Only the load of that same address puts the reader back; any other page starts at
     * its top.
     */
    private val restoreOnNextLoad = HashMap<String, String>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var desktopMode = false


    /**
     * 7.4: loading is a property of **one tab**, never of the window.
     *
     * [tabLoading] holds the tabs that are still fetching and [tabProgress] their
     * percentage, so switching tabs shows the progress of the tab you switched to
     * (usually none) instead of the half-finished bar of the tab you left. The old
     * single `isLoading` flag was what carried a load from one tab into another.
     */
    private val tabLoading = HashSet<String>()
    private val tabProgress = HashMap<String, Int>()

    /** True only while the tab on screen is fetching. */
    private var isLoading = false
    private var findActive = false
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingDownloadUrl: String? = null
    private var pendingMediaRequest: PermissionRequest? = null
    private var pendingHighlightRuleId: String? = null
    private var homeImageCallback: ((Uri) -> Unit)? = null
    private var displayedTabId: String? = null
    private var seenRulesVersion = ChangeBus.rulesVersion
    private var seenFiltersVersion = ChangeBus.filtersVersion

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingFileCallback
            pendingFileCallback = null
            if (callback != null) {
                val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                callback.onReceiveValue(uris)
            }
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
        // 30.6: saved sign-ins whose cookies the browser lost are put back
        try {
            SignInRepository.restoreMissing()
        } catch (t: Throwable) {
            // the sign-in list stays; nothing else depends on it
        }
        try {
            window.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
            )
        } catch (t: Throwable) {
            // ignore: the manifest value is used instead
        }
        // 35.0: a window from "New window" loads its own tabs, never the ones of the window it came from
        windowId = intent?.getStringExtra(EXTRA_WINDOW_ID) ?: TabsRepository.MAIN_WINDOW
        TabsRepository.useWindow(windowId)
        TabsRepository.load()
        // 37.0: the tabs of windows with no live task are removed; nothing is removed from a partial list
        liveWindowIds()?.let { TabsRepository.pruneClosedWindows(it + windowId) }
        TabsRepository.tabs.forEach { restoreOnNextLoad[it.id] = it.url }
        RulesRepository.load()
        BookmarksRepository.load()
        HistoryRepository.load()
        ClosedTabsRepository.load()
        NotesRepository.load()
        DownloadsRepository.load()
        ZoomRepository.load()
        SiteAppsRepository.load()
        DesktopSitesRepository.load()
        Blocker.load(this)
        // 30.3: the encrypted abusive-ads list loads and refreshes in the background
        AbuseList.startInBackground(this)
        // 7.0: one-time cleanup of the rules the deleted element editor wrote —
        // they were still painting a coloured frame over pages (and could take a
        // page's scrolling with them).
        val retired = RulesRepository.retireEditorRules()
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        desktopMode = SettingsRepository.desktopMode

        setContentView(R.layout.activity_main)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        bindViews()
        setupUi()
        openSession()
        if (retired > 0) {
            Ui.toast(
                this,
                "Turned off $retired old element-editor rule(s) that drew a frame over pages"
            )
        }
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 35.0: with several windows on screen, the window that is resumed owns the tab list
        TabsRepository.useWindow(windowId)
        refreshTaskLabel()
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
        seenRulesVersion = ChangeBus.rulesVersion
        seenFiltersVersion = ChangeBus.filtersVersion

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
        if (rulesChanged || filtersChanged) {
            // 6.2: re-inject instead of reloading. A reload to pick up a filter put
            // every open page back at the top, which felt like the browser yanking
            // the reader upwards out of nowhere.
            currentWebView()?.let { view ->
                val live = view.url ?: ""
                if (live.startsWith("http")) injectForPage(view, live, "end")
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // 31.0: leaving the app ends typing, so the keyboard is never left on screen
        hideKeyboard()
        TabsRepository.saveWindow(windowId)
        try {
            CookieManager.getInstance().flush()
        } catch (t: Throwable) {
            // ignore
        }
    }

    override fun onStop() {
        super.onStop()
        TabsRepository.saveWindow(windowId)
        DownloadsRepository.save()
        // 29.0: the backup serialises all data; it runs off the UI thread so stopping the app never stalls
        val appContext = applicationContext
        Thread { BackupManager.maybeAutoBackup(appContext) }.start()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(keepAliveTick)
        // 35.0: a "New window" that is closed takes its tabs with it; the main window keeps them
        if (isFinishing) TabsRepository.discardWindow(windowId)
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
        // 29.0: the search-suggestion thread is shut down with the activity (it was never stopped)
        suggestExecutor.shutdownNow()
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
        btnShield = findViewById(R.id.btnShield)
        btnShield.setOnClickListener { openBlockLevel() }
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnReload = findViewById(R.id.btnReload)
        findBar = findViewById(R.id.findBar)
        findInput = findViewById(R.id.findInput)
        findCount = findViewById(R.id.findCount)
        switchAdBlock = findViewById(R.id.switchAdBlock)
        switchDesktop = findViewById(R.id.switchDesktop)
        switchCapitalize = findViewById(R.id.switchCapitalize)
        switchFeedPages = findViewById(R.id.switchFeedPages)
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
        // 17.0: the tab the reader is on never opens the tab menu on hold (it drags instead)
        tabStrip.onLongPressTab = { tabId ->
            if (tabId != TabsRepository.activeTabId) tabLongPress(tabId)
        }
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
        homePage.onBarBookmark = { bookmark -> loadInActive(bookmark.url) }
        homePage.onBarMenu = { bookmark -> tileMenu(bookmark) }
        homePage.onBarMore = {
            Panels.bookmarks(this, { url -> openUrlInNewTab(url) }, { bookmark -> editBookmark(bookmark) })
        }

        // toolbar
        findViewById<TextView>(R.id.btnDrawerLeft).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }
        findViewById<TextView>(R.id.btnDrawerRight).setOnClickListener {
            refreshSecureRow()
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
            if (view != null && view.canGoBack()) goHistory(view, -1)
            else Ui.toast(this, "No page to go back to")
        }
        btnBack.setOnLongClickListener {
            showHistoryJump(forward = false)
            true
        }
        btnForward.setOnClickListener {
            val view = currentWebView()
            if (view != null && view.canGoForward()) goHistory(view, 1)
            else Ui.toast(this, "No page to go forward to")
        }
        btnForward.setOnLongClickListener {
            showHistoryJump(forward = true)
            true
        }
        btnReload.setOnClickListener { reloadOrStop() }
        btnReload.setOnLongClickListener {
            val view = currentWebView()
            if (view == null) {
                showTab(TabsRepository.activeTabId)
            } else {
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
                { target -> translatePage(target) },
                { showOriginalPage() }
            )
            true
        }
        btnZoom.setOnClickListener { showZoom() }
        // 7.4: Chrome resets a site to 100 % from the same control — long-press does it
        // here, and a toast says which site went back to normal size.
        btnZoom.setOnLongClickListener {
            val host = Ui.hostOf(activeUrl())
            if (host.isBlank()) {
                Ui.toast(this, "Open a website first")
            } else {
                ZoomRepository.setActive(host, 100)
                currentWebView()?.let { view -> applyZoomNow(view, host) }
                refreshZoomButton(host)
                Ui.toast(this, "Zoom on " + host + " back to 100%")
            }
            true
        }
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
        // 12.0: focus never opens the keyboard; only a tap on the address bar does
        Keyboard.quiet(urlInput)
        urlInput.setOnEditorActionListener { _, _, _ ->
            // Done / Go: an empty box ends typing too, so the keyboard never stays behind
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
            allowPageMove()
            currentWebView()?.findNext(false)
        }
        findViewById<TextView>(R.id.btnFindNext).setOnClickListener {
            allowPageMove()
            currentWebView()?.findNext(true)
        }
        findViewById<TextView>(R.id.btnFindClose).setOnClickListener { closeFindBar() }

        // left drawer
        findViewById<TextView>(R.id.btnLeftClose).setOnClickListener { drawerLayout.closeDrawers() }
        // 5.0: one bookmark entry only, and it opens as a draggable bottom sheet
        // 13.0: the bookmark manager is the file-manager screen (the same one the home page opens)
        findViewById<TextView>(R.id.btnLeftManager).setOnClickListener {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, BookmarksActivity::class.java))
        }
        findViewById<TextView>(R.id.btnLeftHistory).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.history(this, { url -> openUrlInNewTab(url) })
        }
        findViewById<TextView>(R.id.btnLeftDownloads).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.downloads(this, { open -> openDownload(open) })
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
        findViewById<TextView>(R.id.btnLeftAbout).text = "ⓘ   About Omni " + appVersionName()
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
        // 9.0: capitalise the first letter of every word, on every open page
        switchCapitalize.isChecked = SettingsRepository.capitalizeWords
        switchCapitalize.setOnCheckedChangeListener { _, checked ->
            if (checked != SettingsRepository.capitalizeWords) {
                SettingsRepository.capitalizeWords = checked
                SettingsRepository.save()
                val script = CapitalizeScript.script(checked)
                webViews.values.forEach { page ->
                    try {
                        page.evaluateJavascript(script, null)
                    } catch (t: Throwable) {
                        // a page that is going away needs no change
                    }
                }
                Ui.toast(this, if (checked) "Every word starts with a capital" else "Capitals off")
            }
        }
        // 11.0 / 21.0 / 31.0: infinite feeds in pages of 10 (Have A Page), switched on per site
        switchFeedPages.isChecked = SettingsRepository.feedPagingFor(Ui.hostOf(activeUrl()))
        switchFeedPages.setOnCheckedChangeListener { _, checked ->
            val site = SettingsRepository.siteKey(Ui.hostOf(activeUrl()))
            if (site.isEmpty()) {
                if (checked) {
                    switchFeedPages.isChecked = false
                    Ui.toast(this, "Open a website first")
                }
                return@setOnCheckedChangeListener
            }
            if (checked != SettingsRepository.feedPagingFor(site)) {
                SettingsRepository.setFeedPagingFor(site, checked)
                SettingsRepository.save()
                webViews.values.forEach { page ->
                    if (SettingsRepository.siteKey(Ui.hostOf(page.url.orEmpty())) == site) {
                        FeedPager.apply(page, checked)
                    }
                }
                Ui.toast(this, if (checked) "Have A Page is on for $site: 10 items a page" else "Feeds on $site show every item")
            }
        }
        // 21.0: the DNS choice
        findViewById<TextView>(R.id.btnDns).setOnClickListener { chooseDns() }
        findViewById<TextView>(R.id.btnSecureSite).setOnClickListener { toggleSecureSite() }
        refreshDnsRow()
        findViewById<TextView>(R.id.btnRightClose).setOnClickListener { drawerLayout.closeDrawers() }
        // 7.6: the scroll jump log — what the page changed just before it moved up.
        findViewById<TextView>(R.id.btnScrollLog).setOnClickListener {
            drawerLayout.closeDrawers()
            showScrollLog()
        }
        findViewById<TextView>(R.id.btnVideo).setOnClickListener {
            drawerLayout.closeDrawers()
            Panels.videos(this, currentWebView(), MediaSniffer.listFor(TabsRepository.activeTabId)) { url, name ->
                downloadVideo(url, name)
            }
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
        findViewById<TextView>(R.id.btnIncognito).setOnClickListener {
            drawerLayout.closeDrawers()
            openIncognito()
        }
        findViewById<TextView>(R.id.btnNewWindow).setOnClickListener {
            drawerLayout.closeDrawers()
            openNewWindow()
        }
        findViewById<TextView>(R.id.btnWindows).setOnClickListener {
            showWindows()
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
            currentWebView()?.let { view ->
                restoreOnNextLoad[TabsRepository.activeTabId] = view.url ?: activeUrl()
                view.reload()
            }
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
                if (drawerLayout.isDrawerOpen(GravityCompat.START) ||
                    drawerLayout.isDrawerOpen(GravityCompat.END)
                ) {
                    drawerLayout.closeDrawers()
                    return
                }
                if (findActive) {
                    closeFindBar()
                    return
                }
                val view = currentWebView()
                if (view != null && view.canGoBack()) {
                    goHistory(view, -1)
                } else if (TabsRepository.tabs.size > 1) {
                    closeCurrentTab()
                } else {
                    finish()
                }
            }
        })
    }

    // -------------------------------------------------------------- chrome

    // ------------------------------------------------------------- DNS (21.0)

    /** 24.0: the DNS choice. No VPN: the browser fetches pages over the chosen provider, at once. */
    private fun chooseDns() {
        val ids = listOf(DnsProviders.SYSTEM) + DnsProviders.all.map { it.id }
        val labels = (listOf("System default") + DnsProviders.all.map { it.label }).toTypedArray()
        val checked = ids.indexOf(SecureDns.current()).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle("DNS")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                dialog.dismiss()
                applyDns(ids[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyDns(id: String) {
        SecureDns.setProvider(id)
        SettingsRepository.dnsProvider = SecureDns.current()
        SettingsRepository.save()
        refreshDnsRow()
        val label = DnsProviders.find(id)?.label
        Ui.toast(
            this,
            if (label == null) "DNS back to the system default" else "DNS set to $label. No VPN is needed"
        )
    }

    /** 25.0: opens the current site over secure DNS, or takes it back to the phone's own DNS. */
    private fun toggleSecureSite() {
        drawerLayout.closeDrawers()
        val host = Ui.hostOf(activeUrl())
        if (host.isEmpty()) {
            Ui.toast(this, "Open a website first")
            return
        }
        if (SecureDns.isSecure()) {
            Ui.toast(this, "Secure DNS is already on for every site")
            return
        }
        if (SecureDns.isForced(host)) {
            SecureDns.unforce(host)
            Ui.toast(this, "$host uses the phone's DNS again")
        } else {
            SecureDns.force(host)
            Ui.toast(this, "$host opens with secure DNS")
        }
        currentWebView()?.let { loadInto(it, activeUrl()) }
    }

    private fun refreshSecureRow() {
        val host = Ui.hostOf(activeUrl())
        findViewById<TextView>(R.id.btnSecureSite).text = when {
            SecureDns.isSecure() -> "Secure DNS: on for every site"
            host.isNotEmpty() && SecureDns.isForced(host) -> "This site uses secure DNS · tap to turn off"
            else -> "Open this site with secure DNS"
        }
    }

    private fun refreshDnsRow() {
        val label = DnsProviders.find(SecureDns.current())?.label ?: "System default"
        findViewById<TextView>(R.id.btnDns).text = "DNS: $label"
    }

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
        paintShield()
        refreshTaskLabel()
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
        refreshZoomButton(host)
        btnBookmarkPage.text = if (url.startsWith("http") && BookmarksRepository.isBookmarked(url)) "★" else "☆"
        val group = TabsRepository.activeGroup()
        switchAdBlock.isChecked = SettingsRepository.adBlockEnabled
        switchDesktop.isChecked = desktopFor(activeUrl() ?: "")
        switchCapitalize.isChecked = SettingsRepository.capitalizeWords
        switchFeedPages.isChecked = SettingsRepository.feedPagingFor(Ui.hostOf(activeUrl()))
        refreshDnsRow()
        tabStrip.refresh()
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

    /** 7.6: shows the recorded upward jumps, with copy and clear. Memory only. */
    private fun showScrollLog() {
        val count = ScrollDiagnostics.count()
        val body = if (count == 0) {
            "Nothing recorded yet.\n\nReproduce the jump on the page, then open this again. " +
                "Each entry shows the page, how far it moved, and the page changes made just before."
        } else {
            ScrollDiagnostics.text()
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Scroll jump log ($count)")
            .setMessage(body)
            .setPositiveButton("Copy") { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Omni scroll log", ScrollDiagnostics.text()))
                Ui.toast(this, "Copied the scroll log")
            }
            .setNeutralButton("Clear") { _, _ ->
                ScrollDiagnostics.clear()
                Ui.toast(this, "Scroll log cleared")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    /**
     * 15.0: a view parked at about:blank while its tab keeps a real address is dead: a reload
     * on it does nothing, so the page stays blank. Such a view is removed here, and the next
     * show or reload builds a fresh one. A view that is still loading is never touched.
     */
    private fun dropStaleBlankView(tabId: String): Boolean {
        val view = webViews[tabId] ?: return false
        val tab = TabsRepository.tab(tabId) ?: return false
        val real = tab.url.isNotBlank() && tab.url != BLANK_PAGE && !tab.url.startsWith("data:")
        if (!real || tabLoading.contains(tabId) || view.url != BLANK_PAGE) return false
        try {
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.destroy()
        } catch (t: Throwable) {
            // already gone
        }
        webViews.remove(tabId)
        return true
    }

    private fun reloadOrStop() {
        // 15.0: a dead blank view is rebuilt first, so the reload loads the page again
        if (dropStaleBlankView(TabsRepository.activeTabId)) {
            showTab(TabsRepository.activeTabId)
            return
        }
        // 14.0: no WebView for the tab (it was dropped after a crash, or never shown): show it,
        // which loads it again, instead of doing nothing
        val view = currentWebView() ?: run {
            showTab(TabsRepository.activeTabId)
            return
        }
        val tabId = TabsRepository.activeTabId
        if (tabLoading.contains(tabId)) {
            view.stopLoading()
            setTabLoading(tabId, 100)
            paintProgress(tabId)
            updateChrome()
        } else {
            setTabLoading(tabId, 0)
            paintProgress(tabId)
            restoreOnNextLoad[tabId] = view.url ?: TabsRepository.tab(tabId)?.url.orEmpty()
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

    /** Opens the keyboard after a real tap on [view]; see [Keyboard]. */
    private fun showKeyboard(view: View) {
        Keyboard.open(view)
    }

    private fun hideKeyboard() {
        // every explicit end of typing (Done/Go, closing the app) goes through finish
        typingEnded = true
        if (::urlInput.isInitialized) Keyboard.finish(urlInput)
    }

    /**
     * 33.0: typing is not ended by a tap outside the address box. While the box is being typed in,
     * the text cursor stays in it: a tap on the page or the home screen does not move the focus
     * (see the WebView touch listener). Typing ends only by Done/Go, Back, leaving the app, or a
     * tab or screen change (all call [hideKeyboard]).
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // 35.0: a touch makes this window the one whose tabs are changed
                TabsRepository.useWindow(windowId)
                touchDownX = ev.rawX
                touchDownY = ev.rawY
                typingAtDown = urlInput.hasFocus()
                typingEnded = false
                // 29.1: a swipe that starts on the address bar switches tabs
                addressSwipe = insideView(findViewById<View>(R.id.addressPill), ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_UP -> {
                typingAtDown = false
                if (addressSwipe) {
                    addressSwipe = false
                    val dx = ev.rawX - touchDownX
                    val dy = ev.rawY - touchDownY
                    val minDistance = Ui.dp(this, 72f)
                    // left: the tab to the right; right: the tab to the left. Mostly-horizontal only.
                    if (Math.abs(dx) >= minDistance && Math.abs(dx) > 2f * Math.abs(dy)) {
                        switchTabBy(if (dx < 0) 1 else -1)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> addressSwipe = false
        }
        return super.dispatchTouchEvent(ev)
    }

    /** 29.1: true when the screen point is inside [view]. */
    private fun insideView(view: View?, x: Float, y: Float): Boolean {
        if (view == null || !view.isShown) return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return x >= location[0] && x <= location[0] + view.width &&
            y >= location[1] && y <= location[1] + view.height
    }

    /**
     * 29.1: moves to the neighbouring tab in the strip (the tabs of the current group, in order).
     * Stops at the first and last tab; it does not wrap.
     */
    private fun switchTabBy(step: Int) {
        val current = TabsRepository.activeTab() ?: return
        val order = TabsRepository.tabsIn(current.groupId)
        val index = order.indexOfFirst { it.id == current.id }
        if (index < 0) return
        val target = order.getOrNull(index + step) ?: return
        TabsRepository.selectTab(target.id)
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        showTab(target.id)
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

    /** 7.1: the right sidebar's pin row always shows what it will do. */

    private fun openSession() {
        val group = TabsRepository.ensureDefaultGroup()
        if (TabsRepository.tabs.isEmpty()) {
            // 36.0: a window from "Open in new window" opens that link; others open the homepage
            val url = intent?.getStringExtra(EXTRA_START_URL)?.takeIf { it.startsWith("http") }
                ?: SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE }
            val tab = TabsRepository.addTab(group.id, url, "New tab")
            TabsRepository.selectTab(tab.id)
        }
        val active = TabsRepository.activeTab() ?: TabsRepository.tabs.first()
        showTab(active.id)
        // 7.0: pinned tabs are pages the reader expects to be running already.
        restorePinnedTabs()
        startKeepAlive()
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
     * 7.3: "Open in new tab" from the context menu loads the link in the
     * background, **outside** the current group, as a single tab that belongs to no
     * group at all — the reader stays exactly where they are, and the new tab shows
     * up in the strip with a 📄 of its own.
     */
    private fun openInBackgroundLooseTab(url: String) {
        if (url.isBlank()) return
        val tab = TabsRepository.addUngroupedTab(url, "New tab")
        TabsRepository.updateTab(tab.id, title = Ui.shortUrl(url))
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
        Ui.toast(this, "Opened in the background, outside every folder")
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
        Ui.toast(this, "Opened in the background · ${TabsRepository.group(groupId)?.let { TabsRepository.labelOf(it) } ?: "this group"}")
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
        Ui.toast(this, "Opened in ${TabsRepository.group(gid)?.let { TabsRepository.labelOf(it) } ?: "this group"}")
    }

    /**
     * 5.0 video downloader, 12.0 rewrite: saves the chosen quality as an .mp4 in Movies/Omni,
     * with progress toasts, and records it in the Downloads list. Any other container is
     * converted without re-encoding; when that is impossible the result says so.
     */
    private fun downloadVideo(url: String, name: String) {
        Ui.toast(this, "Downloading ${name}…")
        Thread {
            var lastToast = 0
            val result = MediaSaver.save(this, url, name) { percent ->
                if (percent >= lastToast + 25) {
                    lastToast = percent
                    runOnUiThread { Ui.toast(this, "$name · $percent%") }
                }
            }
            runOnUiThread {
                when (result) {
                    is MediaSaver.Result.Saved -> {
                        DownloadsRepository.addSaved(url, result.displayName, result.uri, result.sizeBytes)
                        Ui.toast(this, "Saved · ${result.location}/${result.displayName}. ${result.note}")
                    }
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

    /**
     * 7.2: the start page lives *inside* webContainer, as the first child, so a
     * pinned tab's WebView — which is created later and kept visible so it can keep
     * running — is drawn over it. That is why the home screen showed the pinned
     * page. Every path that shows the start page calls this, and every path that
     * pushes a tab view forward calls it too.
     */
    /**
     * 7.3: layer order.
     *
     * A pinned tab must keep running, so its WebView stays attached and VISIBLE — but
     * it used to sit in the same stack as the tab being read, which is how a pinned
     * page showed up in another tab (and, on pages with a transparent background,
     * showed *through* it). A pinned page that is not the active one is now parked
     * far outside the container: attached, visible to Chromium, invisible to you.
     */
    private fun applyLayerOrder(activeId: String?) {
        val pinnedIds = TabsRepository.pinnedTabs().map { it.id }.toHashSet()
        webViews.forEach { (id, view) ->
            val active = id == activeId
            val pinned = pinnedIds.contains(id)
            when {
                active -> {
                    view.visibility = View.VISIBLE
                    view.translationX = 0f
                    view.translationY = 0f
                }
                pinned -> {
                    // still "shown" for the WebView, parked off the visible area
                    view.visibility = View.VISIBLE
                    view.translationX = -100000f
                    view.translationY = -100000f
                }
                else -> {
                    view.visibility = View.GONE
                    view.translationX = 0f
                    view.translationY = 0f
                }
            }
        }
        webViews[activeId]?.bringToFront()
        keepHomeOnTop()
    }

    private fun keepHomeOnTop() {
        try {
            if (homePage.visibility == View.VISIBLE) homePage.bringToFront()
        } catch (t: Throwable) {
            // ignore
        }
    }

    /** Shows the start page on top of the current WebView without losing it. */
    private fun showHomeOverlay() {
        try {
            applyLayerOrder(null)
            homePage.visibility = View.VISIBLE
            homePage.refresh()
            keepHomeOnTop()
            isLoading = false
            progress.visibility = View.INVISIBLE
            btnReload.text = "⟳"
            updateChrome()
        } catch (t: Throwable) {
            android.util.Log.e("OmniHome", "could not show the start page", t)
        }
    }

    private fun openHomeTab() {
        openNewTab(SettingsRepository.homepage.ifBlank { SearchEngine.START_PAGE })
    }

    /**
     * 35.0: "New window" opens the app in another window, like Chrome does. The new window starts
     * with one new tab and none of this window's tabs or tab groups. Cookies and history are shared.
     */
    private fun openNewWindow(startUrl: String = "") {
        TabsRepository.saveWindow(windowId)
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_WINDOW_ID, TabsRepository.newWindowId())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        if (startUrl.startsWith("http")) intent.putExtra(EXTRA_START_URL, startUrl)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            Ui.toast(this, "Could not open a new window")
        }
    }

    private fun openIncognito() {
        val group = TabsRepository.groups.firstOrNull { it.incognito }
            ?: TabsRepository.createGroup("Incognito", 0xFF37474F.toInt(), incognito = true)
        val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "Incognito")
        TabsRepository.selectTab(tab.id)
        showTab(tab.id)
        Ui.toast(this, "Incognito: history is not saved and cookies are cleared when this group closes")
    }

    /** 14.0: a new group is named and coloured in a panel; an empty name shows the tab count. */
    private fun promptNewGroup() {
        GroupPanel.show(
            this,
            "New tab group",
            "",
            Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size],
            "Create"
        ) { name, color ->
            val group = TabsRepository.createGroup(name, color)
            val tab = TabsRepository.addTab(group.id, SearchEngine.START_PAGE, "New tab")
            TabsRepository.selectTab(tab.id)
            showTab(tab.id)
            Ui.toast(this, "Group “${TabsRepository.labelOf(group)}” created")
        }
    }

    private fun currentWebView(): WebView? = webViews[TabsRepository.activeTabId]

    /** Marks a tab as fetching (or done) and repaints only if it is on screen. */
    private fun setTabLoading(tabId: String, percent: Int) {
        if (percent >= 100 || percent < 0) {
            tabLoading.remove(tabId)
            tabProgress.remove(tabId)
        } else {
            tabLoading.add(tabId)
            tabProgress[tabId] = percent
            // 28.2: a watchdog re-reads the WebView while a page loads, so the bar cannot stay
            // on screen after the page has actually finished, even if a callback was missed.
            if (::progress.isInitialized) {
                progress.removeCallbacks(loadWatchdog)
                progress.postDelayed(loadWatchdog, 300L)
            }
        }
        if (tabId == TabsRepository.activeTabId) paintProgress(tabId)
    }

    private val loadWatchdog = Runnable { tickLoadWatchdog() }

    /** 28.2: repaints the active tab's bar; keeps ticking only while that tab is still loading. */
    private fun tickLoadWatchdog() {
        val id = TabsRepository.activeTabId
        paintProgress(id)
        if (tabLoading.contains(id) && ::progress.isInitialized) {
            progress.postDelayed(loadWatchdog, 300L)
        }
    }

    /**
     * 7.4: paints the progress bar from **[tabId]'s own** state.
     *
     * Called whenever a tab becomes visible and on every progress event, so the bar
     * always describes the page the reader is looking at.
     */
    private fun paintProgress(tabId: String) {
        val active = tabId == TabsRepository.activeTabId
        val percent = tabProgress[tabId] ?: 100
        // 27.0: a tab whose WebView has stopped (finished, replaced, or failed) cannot keep its bar
        val stillLoading = webViews[tabId]?.let { v -> runCatching { v.progress < 100 }.getOrDefault(false) } ?: false
        if (!stillLoading && tabLoading.contains(tabId)) {
            tabLoading.remove(tabId)
            tabProgress.remove(tabId)
        }
        val loading = active && tabLoading.contains(tabId)
        isLoading = loading
        try {
            progress.progress = if (percent in 0..100) percent else 0
            // INVISIBLE, not GONE: a 2dp strip appearing would resize the WebView.
            progress.visibility = if (loading) View.VISIBLE else View.INVISIBLE
        } catch (t: Throwable) {
            // the bar is cosmetic
        }
        btnReload.text = if (loading) "✕" else "⟳"
    }

    /** Forgets a closed tab's progress so its bar can never come back. */
    private fun dropTabProgress(tabId: String) {
        tabLoading.remove(tabId)
        tabProgress.remove(tabId)
        if (tabId == TabsRepository.activeTabId) paintProgress(tabId)
    }

    /**
     * 12.0: back and forward return the reader to where they were on that page, as browsers
     * do. Any other way of reaching a page starts at its top (see onPageFinished).
     */
    private fun goHistory(view: WebView, step: Int) {
        val id = view.tag as? String
        val list = view.copyBackForwardList()
        val target = list.currentIndex + step
        if (id != null && target >= 0 && target < list.size) {
            list.getItemAtIndex(target)?.url?.let { restoreOnNextLoad[id] = it }
        }
        if (step < 0) view.goBack() else view.goForward()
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
        // 31.2: a tab change does not end typing. Only Done/Go or closing the app hides the keyboard.
        if (SearchEngine.isStartPage(tab.url)) {
            // pinned tabs keep running, parked behind the start page
            applyLayerOrder(null)
            homePage.visibility = View.VISIBLE
            homePage.refresh()
            keepHomeOnTop()
            displayedTabId = tabId
            paintProgress(tabId)
            updateChrome()
            sleepOtherGroups()
            return
        }
        homePage.visibility = View.GONE
        homePage.closeKeyboard()
        dropStaleBlankView(tabId)
        var view = webViews[tabId]
        if (view == null) {
            // 31.0: a sleeping tab comes back with its saved page state; a tab with no state loads its address
            val saved = sleepingStates.remove(tabId)
            view = createTabWebView(tab, loadNow = saved == null)
            webViews[tabId] = view
            webContainer.addView(view)
            if (saved != null) {
                val restored = try {
                    view.restoreState(saved)
                } catch (t: Throwable) {
                    null
                }
                if (restored == null) view.loadUrl(tab.url)
            }
        }
        // 7.0: pinned tabs are never hidden — hiding a WebView is what stops its
        // page from running. They stay attached and visible, drawn behind the
        // active tab, and get the keep-alive script.
        val pinnedIds = TabsRepository.pinnedTabs().map { it.id }.toHashSet()
        applyLayerOrder(tabId)
        view.visibility = View.VISIBLE
        view.bringToFront()
        keepHomeOnTop()
        view.requestFocus()
        pinnedIds.forEach { id ->
            webViews[id]?.let { pinnedView ->
                try {
                    pinnedView.evaluateJavascript(KeepAliveScript.reapplyScript(), null)
                } catch (t: Throwable) {
                    // ignore
                }
            }
        }
        startKeepAlive()
        displayedTabId = tabId
        // the bar now belongs to the tab that just came on screen
        paintProgress(tabId)
        updateChrome()
        sleepOtherGroups()
    }

    /**
     * 31.0: the tabs of the other groups go to sleep: each one keeps its page state and its
     * WebView is released, so the memory of the groups the reader is not in goes back to Android.
     * The tab is restored in showTab when the reader comes back to it. Pinned tabs stay awake.
     */
    private fun sleepOtherGroups() {
        val activeGroup = TabsRepository.tab(displayedTabId ?: return)?.groupId ?: return
        TabsRepository.tabs
            .filter { it.groupId != activeGroup && !it.pinned && it.id != displayedTabId }
            .forEach { sleepTab(it.id) }
    }

    private fun sleepTab(tabId: String) {
        if (tabId == displayedTabId) return
        val view = webViews[tabId] ?: return
        if (TabsRepository.tab(tabId)?.pinned == true) return
        val state = Bundle()
        try {
            if (view.saveState(state) == null) return
        } catch (t: Throwable) {
            return
        }
        sleepingStates[tabId] = state
        webViews.remove(tabId)
        try {
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.destroy()
        } catch (t: Throwable) {
            // already gone
        }
    }

    /** 31.0: when Android is short of memory, every tab that is not on screen goes to sleep. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            TabsRepository.tabs
                .filter { !it.pinned && it.id != displayedTabId }
                .forEach { sleepTab(it.id) }
        }
    }

    private fun closeTab(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val url = tab.url
        dropTabProgress(tabId)
        lastSafeUrl.remove(tabId)
        popupOwner.remove(tabId)
        popupBornAt.remove(tabId)
        popupPending.remove(tabId)
        val error = TabsRepository.closeTab(tabId)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        if (url.startsWith("http")) {
            ClosedTabsRepository.add(url, tab.title, tab.groupId)
        }
        Thumbnails.drop(tabId)
        sleepingStates.remove(tabId)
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

    /**
     * 30.6: a private group with no tabs left is cleared. Only the cookies of sites visited in
     * private are removed, and never those of a signed-in site or of a site with an open normal
     * tab, so closing a private group does not sign the reader out of anything else.
     */
    private fun cleanupIncognito() {
        val groups = TabsRepository.groups.filter { it.incognito }
        if (groups.isEmpty()) return
        groups.forEach { group ->
            if (TabsRepository.tabsIn(group.id).isEmpty()) {
                try {
                    val keep = HashSet<String>()
                    keep.addAll(SignInRepository.sites())
                    TabsRepository.tabs
                        .filter { TabsRepository.group(it.groupId)?.incognito != true }
                        .mapNotNull { Ui.hostOf(it.url).takeIf { host -> host.isNotBlank() } }
                        .forEach { keep.add(SiteIdentity.siteOf(it)) }
                    incognitoHosts
                        .map { SiteIdentity.siteOf(it) }
                        .filter { it !in keep }
                        .distinct()
                        .forEach { SignInRepository.expireCookies(it) }
                    incognitoHosts.clear()
                    CookieManager.getInstance().flush()
                    webViews.values.forEach { view -> view.clearCache(true) }
                } catch (t: Throwable) {
                    // ignore
                }
            }
        }
    }

    /**
     * 14.0: the tab menu. A hold on a tab, or dragging a tab out of the strip, opens it.
     * Reload; add the tab to a new group; add it to another group in the background, so the
     * reader stays on the page; and the older actions (pin, duplicate, copy, close).
     */
    private fun tabLongPress(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val labels = ArrayList<String>()
        labels.add("Reload")
        labels.add("Add tab to new group")
        labels.add("Add tab to group…")
        labels.add(if (tab.pinned) "Unpin tab" else "Pin tab")
        labels.add("Duplicate tab")
        labels.add("Copy link")
        if (tab.groupId.isNotEmpty()) labels.add("Out of group")
        labels.add("Close tab")
        MaterialAlertDialogBuilder(this)
            .setTitle(tab.title.ifBlank { Ui.shortUrl(tab.url) })
            .setItems(labels.toTypedArray()) { _, which ->
                when (labels[which]) {
                    "Reload" -> reloadTab(tabId)
                    "Add tab to new group" -> addTabToNewGroup(tabId)
                    "Add tab to group…" -> chooseGroupForTab(tabId)
                    "Pin tab", "Unpin tab" -> togglePin(tabId)
                    "Duplicate tab" -> openNewTab(tab.url, tab.groupId)
                    "Copy link" -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("link", tab.url))
                        Ui.toast(this, "Link copied")
                    }
                    "Out of group" -> moveOutOfGroup(tabId)
                    "Close tab" -> closeTab(tabId)
                    else -> Unit
                }
            }
            .show()
    }

    /** 16.0: takes the tab out of its folder into the background; the page on screen does not change. */
    private fun moveOutOfGroup(tabId: String) {
        val error = TabsRepository.moveTabOutOfGroup(tabId)
        if (error != null) Ui.toast(this, error) else Ui.toast(this, "Moved out of the group")
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
    }

    /** 14.0: reloads a tab from its menu. The current tab reloads as ⟳ does; another reloads behind. */
    private fun reloadTab(tabId: String) {
        if (tabId == TabsRepository.activeTabId) {
            reloadOrStop()
            return
        }
        val tab = TabsRepository.tab(tabId) ?: return
        if (SearchEngine.isHomeUrl(tab.url)) return
        dropStaleBlankView(tabId)
        val view = webViews[tabId]
        if (view != null) {
            restoreOnNextLoad[tabId] = view.url ?: tab.url
            view.reload()
        } else {
            // a tab with no page loaded yet (after a restart): it loads now, behind the page on screen
            val created = createTabWebView(tab, loadNow = true)
            webViews[tabId] = created
            webContainer.addView(created)
        }
    }

    /** 14.0: moves [tabId] into a brand-new group as its first tab, after the panel names it. */
    private fun addTabToNewGroup(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val source = TabsRepository.group(tab.groupId)
        if (source?.locked == true) {
            Ui.toast(this, "“${TabsRepository.labelOf(source)}” is locked")
            return
        }
        GroupPanel.show(
            this,
            "New tab group",
            "",
            Ui.GROUP_COLORS[TabsRepository.groups.size % Ui.GROUP_COLORS.size],
            "Create"
        ) { name, color ->
            val group = TabsRepository.createGroup(name, color)
            val error = TabsRepository.moveTab(tabId, group.id)
            if (error != null) {
                Ui.toast(this, error)
            } else {
                TabsRepository.moveTabInGroup(tabId, 0)
                Ui.toast(this, "Added to “${TabsRepository.labelOf(group)}”")
            }
            ChangeBus.tabsChanged()
            tabStrip.refresh()
            updateChrome()
        }
    }

    /**
     * 14.0: lists the other groups and moves the tab into the one picked. It happens in the
     * background: the reader stays on the page they are reading. The tab's own group is not
     * offered; locked groups are not offered either.
     */
    private fun chooseGroupForTab(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        // every group but the tab's own (the group you are reading in is a valid target)
        val targets = TabsRepository.groups.filter { it.id != tab.groupId && !it.locked }
        if (targets.isEmpty()) {
            Ui.toast(this, "No other group to add it to. Use “Add tab to new group”.")
            return
        }
        val labels = targets.map { group ->
            TabsRepository.labelOf(group) + "  ·  " + TabsRepository.tabsIn(group.id).size + " tabs"
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Add tab to group")
            .setItems(labels) { _, which ->
                val target = targets[which]
                val error = TabsRepository.moveTab(tabId, target.id)
                if (error != null) {
                    Ui.toast(this, error)
                } else {
                    Ui.toast(this, "Added to “${TabsRepository.labelOf(target)}”")
                }
                ChangeBus.tabsChanged()
                tabStrip.refresh()
                updateChrome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * 15.0: the ad overlay guard runs before any page script, so a pop-up that loads from an ad
     * network is removed as soon as it appears, without a tap on its X.
     */
    /** 30.3: wraps a document-start script so it runs only when the site's blocking is not Off. */
    private fun siteGated(script: String): String =
        "try{if(localStorage.getItem('omni_block')!=='off'){\n" + script + "\n}}catch(e){}"

    private fun injectAdGuard(view: WebView) {
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                // 30.3: each document-start script first checks the site's flag and does nothing when
                // the reader turned blocking off for that site
                // 30.6: Screen Lock Focus runs before any page script (top frame only, see ScreenLock)
                WebViewCompat.addDocumentStartJavaScript(view, ScreenLock.SCRIPT, setOf("*"))
                WebViewCompat.addDocumentStartJavaScript(view, siteGated(AdOverlayGuard.SCRIPT), setOf("*"))
                // 19.0: skips the video ads (skip buttons, fast-forward of ad video)
                if (SettingsRepository.adBlockEnabled) {
                    WebViewCompat.addDocumentStartJavaScript(view, siteGated(VideoAdSkipper.SCRIPT), setOf("*"))
                }
            }
        } catch (t: Throwable) {
            // the guard is a help, never a reason for a page to fail
        }
    }

    /**
     * 14.0: a page that loads and paints nothing is loaded again once, from a clean start
     * (its saved scroll place is forgotten, and the cache for it is dropped). If it is still
     * blank, the reader is told, instead of being left with an empty tab.
     */
    private fun scheduleBlankCheck(view: WebView, tabId: String, url: String) {
        if (!url.startsWith("http")) return
        view.postDelayed(Runnable {
            if (view.url?.let { normalizeUrl(it) } != url) return@Runnable
            view.evaluateJavascript(BlankPageCheck.SCRIPT) { result ->
                val key = "$tabId|$url"
                if (result?.contains(BlankPageCheck.BLANK) != true) {
                    blankRetried.remove(key)
                    return@evaluateJavascript
                }
                if (blankRetried.add(key)) {
                    ScrollMemory.save(applicationContext, url, 0)
                    restoreOnNextLoad.remove(tabId)
                    view.loadUrl(url)
                } else {
                    Ui.toast(this, "This page came up empty. Tap ⟳ to try again, or open it in another browser.")
                }
            }
        }, 1500L)
    }

    private fun appVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (t: Throwable) {
        ""
    }

    /**
     * 7.0: pins or unpins a tab.
     *
     * An unpinned pinned tab goes back to being an ordinary tab. A pinned tab has
     * no WebView sleeping, no "close all" and no hiding, so its page keeps working
     * while you read something else — and it is loaded again when the app starts.
     */
    private fun togglePin(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        val pinned = !tab.pinned
        TabsRepository.setPinned(tabId, pinned)
        ChangeBus.tabsChanged()
        tabStrip.refresh()
        updateChrome()
        if (pinned) {
            // make sure a page exists and is running right now
            if (!webViews.containsKey(tabId) && !SearchEngine.isStartPage(tab.url) &&
                tab.url.startsWith("http")
            ) {
                val view = createTabWebView(tab, loadNow = true)
                webViews[tabId] = view
                webContainer.addView(view)
                applyLayerOrder(TabsRepository.activeTabId)
            }
            webViews[tabId]?.let { view ->
                try {
                    view.evaluateJavascript(KeepAliveScript.reapplyScript(), null)
                } catch (t: Throwable) {
                    // ignore
                }
            }
            startKeepAlive()
            Ui.toast(this, "Pinned — this tab keeps running in the background")
        } else {
            Ui.toast(this, "Unpinned")
        }
        showTab(TabsRepository.activeTabId)
    }

    // ---------------------------------------------------------- navigation

    private fun navigateToInput() {
        val input = urlInput.text.toString().trim()
        if (input.isEmpty()) {
            hideKeyboard()
            hideSuggestions()
            return
        }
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
        markUserLoad(tabId, url)
        if (SearchEngine.isStartPage(url)) {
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
            if (TabsRepository.activeGroup()?.incognito != true) SearchHistoryRepository.record(input)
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
            }
        } else {
            Panels.editBookmark(this, null, url) {
                ChangeBus.bookmarksChanged()
                homePage.refresh()
                updateChrome()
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

    /**
     * 6.2: zoom is a **whole-page** zoom, like Chrome's.
     *
     * The panel stores a percentage per site and this applies it to the live page
     * immediately — no reload, no loss of scroll position.
     */
    private fun showZoom() {
        val host = Ui.hostOf(activeUrl())
        Panels.zoom(
            this,
            host,
            ZoomRepository.get(host),
            ZoomRepository.getText(host),
            ZoomRepository.textOnly
        ) { page, text, textMode ->
            val view = currentWebView() ?: return@zoom
            // a private tab shows the chosen zoom but keeps nothing about it
            val incognito = TabsRepository.activeGroup()?.incognito == true
            if (!incognito && host.isNotBlank()) ZoomRepository.store(host, page, text, textMode)
            applyZoomLevels(view, page, text, textMode, announce = false)
            refreshZoomButton(host)
        }
    }

    /** The toolbar's zoom label: the level of the mode that is on; text only is marked "Aa". */
    private fun refreshZoomButton(host: String) {
        val level = ZoomRepository.active(host).toString() + "%"
        btnZoom.text = if (ZoomRepository.textOnly) "Aa $level" else level
    }

    /** The width of [view] in device-independent pixels (the screen width if it is not laid out yet). */
    private fun viewportDp(view: WebView): Float {
        val density = resources.displayMetrics.density
        val px = if (view.width > 0) view.width else resources.displayMetrics.widthPixels
        return px / density
    }

    /** Applies the zoom of the mode that is on, for the site [host], to the live page. */
    private fun applyZoomNow(view: WebView, host: String) {
        applyZoomLevels(
            view,
            ZoomRepository.get(host),
            ZoomRepository.getText(host),
            ZoomRepository.textOnly,
            announce = false
        )
    }

    /**
     * Applies one of the two zooms to a WebView.
     *
     * Whole page: the page's viewport is zoomed through [PageZoom] and the text is left at
     * 100 %, so the letters are not scaled twice. Text only: WebView scales the letters
     * ([WebSettings.setTextZoom]) and the page keeps its own size.
     */
    private fun applyZoomLevels(view: WebView, page: Int, text: Int, textMode: Boolean, announce: Boolean = true) {
        try {
            if (textMode) {
                val level = PageZoom.clamp(text)
                if (view.settings.textZoom != level) view.settings.textZoom = level
                view.evaluateJavascript(PageZoom.scriptWithRetry(100, viewportDp(view)), null)
                if (announce) Ui.toast(this, "Text zoom $level%")
            } else {
                val level = PageZoom.clamp(page)
                if (view.settings.textZoom != 100) view.settings.textZoom = 100
                view.evaluateJavascript(PageZoom.scriptWithRetry(level, viewportDp(view)), null)
                if (announce) Ui.toast(this, "Zoom $level%")
            }
        } catch (t: Throwable) {
            // a page that refuses scripts keeps its current size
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
        PageTranslator.translate(this, view, target, SettingsRepository.translateSource) { count, offline ->
            if (isFinishing || isDestroyed) return@translate
            val engine = if (offline) "on this phone" else "Google Translate"
            when {
                count == -2 -> Ui.toast(this, "This page is already in " + Translator.labelFor(target))
                count > 0 -> Ui.toast(this, "Translated $count parts · $engine · this tab stays the same")
                // 24.0: the phone's own translation failed; the network is not to blame
                count < 0 && offline -> Ui.toast(
                    this,
                    "This phone could not translate the page. Try again, or download the languages again from the translate button (hold it)"
                )
                count < 0 -> Ui.toast(
                    this,
                    if (Connectivity.online(this)) {
                        "Google Translate did not answer (" + PageTranslator.lastFailure.ifBlank { "no reply" } + "). Try again in a minute"
                    } else {
                        "No internet connection. Download the languages from the translate button (hold it) to translate without internet"
                    }
                )
                else -> Ui.toast(this, "Nothing to translate here — try again after the page loads")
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

    /**
     * 30.3: opens a downloaded file in the app that fits its type. When no app claims the stored
     * MIME type, the file is offered to every app that can view any file, like a file manager.
     */
    private fun openDownload(download: Panels.DownloadOpen) {
        val typed = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(download.uri, download.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(typed)
            return
        } catch (t: Throwable) {
            // no app claims this type: fall through to the chooser
        }
        try {
            val any = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(download.uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(any, download.fileName))
        } catch (t: Throwable) {
            Ui.toast(this, "No app can open ${download.fileName}")
        }
    }

    private fun showAbout() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "10.0"
        } catch (t: Throwable) {
            "2.0"
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Omni Browser $version")
            .setMessage(
                "One app, every tab.\n\n" +
                    "Omni keeps your tabs, groups, bookmarks, notes and element rules on this device. " +
                    "Nothing is uploaded. Pages run sandboxed from app data."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------------------------------------------------------- suggestions

    private var suggestionPopup: android.widget.PopupWindow? = null
    private var suggestionHolder: LinearLayout? = null

    /** 11.0: one row of the address bar's list. [onLong] is set on rows the reader can delete. */
    private class SuggestionRow(
        val text: String,
        val detail: String,
        val onTap: () -> Unit,
        val onLong: (() -> Unit)? = null,
        // 19.0: the arrow puts this text in the bar to be edited, without going there
        val fillable: Boolean = false
    )

    // Online suggestions are fetched on a background thread; a slow network never blocks typing.
    private val suggestExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val fetchSuggestionsLater = Runnable { requestRemoteSuggestions(urlInput.text.toString().trim()) }
    private var remoteQuery = ""
    private var remoteResults: List<String> = emptyList()
    // the answers of the last queries (engine + query), so a repeated query is shown at once
    private val suggestCache = object : java.util.LinkedHashMap<String, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean =
            size > 40
    }

    private fun setupSuggestions() {
        val holder = LinearLayout(this)
        holder.orientation = LinearLayout.VERTICAL
        holder.setBackgroundColor(ThemeManager.elevated())
        val scroll = android.widget.ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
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
                showSuggestions(urlInput.text.toString())
            } else {
                hideSuggestions()
            }
        }
    }

    /** Called on every change of the address text while the bar has focus. */
    private fun showSuggestions(query: String) {
        if (suggestionHolder == null || suggestionPopup == null) return
        if (!urlInput.hasFocus()) {
            hideSuggestions()
            return
        }
        val q = query.trim()
        mainHandler.removeCallbacks(fetchSuggestionsLater)
        if (q.isNotEmpty()) {
            mainHandler.postDelayed(fetchSuggestionsLater, 180L)
        }
        renderSuggestions(q)
    }

    /** Builds the list for [q]: recent searches, online suggestions, history, bookmarks. */
    private fun renderSuggestions(q: String) {
        val holder = suggestionHolder ?: return
        val popup = suggestionPopup ?: return
        val anchor = findViewById<View>(R.id.addressPill)
        if (anchor.width <= 0) return
        val sections = ArrayList<Pair<String, List<SuggestionRow>>>()
        val seen = HashSet<String>()

        // 19.0, like Chrome: the typed text comes first, as a search or as a site when it is an address
        if (q.isNotEmpty()) {
            val address = !q.contains(' ') && q.contains('.') && !q.endsWith('.')
            val detail = if (address) "Go to site" else "Search " + SettingsRepository.searchEngine().label
            seen.add(q.lowercase())
            sections.add("" to listOf(SuggestionRow(text = q, detail = detail, onTap = { openSuggestion(q) })))
        }

        // then the engine's own suggestions, above the older searches
        if (q.isNotEmpty() && remoteQuery == q) {
            val online = remoteResults.filter { seen.add(it.lowercase()) }.take(8)
            if (online.isNotEmpty()) {
                sections.add("Suggestions" to online.map { text ->
                    SuggestionRow(text = text, detail = "", onTap = { openSuggestion(text) }, fillable = true)
                })
            }
        }

        val searches = SearchHistoryRepository.matching(q, 4).filter { seen.add(it.lowercase()) }
        if (searches.isNotEmpty()) {
            sections.add(
                "Recent searches" to searches.map { query ->
                    SuggestionRow(
                        text = query,
                        detail = "",
                        onTap = { openSuggestion(query) },
                        onLong = {
                            SearchHistoryRepository.delete(query)
                            renderSuggestions(urlInput.text.toString().trim())
                        }
                    )
                }
            )
        }

        val history = HistoryRepository.search(q, 60)
            .filter { seen.add(it.url) }
            .take(if (q.isEmpty()) 3 else 5)
        if (history.isNotEmpty()) {
            sections.add("History" to history.map { entry ->
                SuggestionRow(
                    text = entry.title.ifBlank { Ui.shortUrl(entry.url) },
                    detail = Ui.shortUrl(entry.url),
                    onTap = { openSuggestion(entry.url) }
                )
            })
        }

        if (q.isNotEmpty()) {
            val marks = BookmarksRepository.search(q)
                .filter { seen.add(it.url) }
                .take(3)
            if (marks.isNotEmpty()) {
                sections.add("Bookmarks" to marks.map { mark ->
                    SuggestionRow(
                        text = mark.title.ifBlank { Ui.shortUrl(mark.url) },
                        detail = Ui.shortUrl(mark.url),
                        onTap = { openSuggestion(mark.url) }
                    )
                })
            }
        }

        if (sections.isEmpty()) {
            hideSuggestions()
            return
        }

        holder.removeAllViews()
        sections.forEach { (title, rows) ->
            if (title.isNotEmpty()) holder.addView(suggestionHeader(title))
            rows.forEach { row -> holder.addView(suggestionView(row, q)) }
        }

        // the list is as tall as its rows, and never taller than 60 % of the screen
        val width = anchor.width
        holder.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val height = minOf(holder.measuredHeight, (resources.displayMetrics.heightPixels * 0.6f).toInt())
        try {
            if (popup.isShowing) {
                popup.update(anchor, 0, Ui.dp(this, 4f), width, height)
            } else {
                popup.width = width
                popup.height = height
                popup.showAsDropDown(anchor, 0, Ui.dp(this, 4f))
            }
        } catch (t: Throwable) {
            // A popup failure must never block typing
        }
    }

    private fun suggestionHeader(title: String): View = TextView(this).apply {
        text = title.uppercase()
        textSize = 10f
        letterSpacing = 0.12f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        setTextColor(ThemeManager.accentColor())
        setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 2f))
    }

    private fun suggestionView(row: SuggestionRow, q: String): View {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            isClickable = true
            setBackgroundResource(android.R.drawable.list_selector_background)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f))
        }
        val main = TextView(this).apply {
            text = highlightMatch(row.text, q)
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(ThemeManager.text())
        }
        container.addView(main)
        if (row.detail.isNotBlank()) {
            val detail = TextView(this).apply {
                text = row.detail
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(ThemeManager.muted())
            }
            container.addView(detail)
        }
        outer.addView(container, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (row.fillable) {
            val fill = android.widget.ImageView(this).apply {
                setImageResource(android.R.drawable.ic_menu_edit)
                setColorFilter(ThemeManager.muted())
                contentDescription = "Use in the address bar"
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f))
                isClickable = true
                setOnClickListener {
                    urlInput.setText(row.text)
                    urlInput.setSelection(row.text.length)
                }
            }
            outer.addView(fill, LinearLayout.LayoutParams(Ui.dp(this, 44f), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        outer.setOnClickListener { row.onTap() }
        row.onLong?.let { onLong ->
            outer.setOnLongClickListener {
                onLong()
                true
            }
        }
        return outer
    }

    /** The part of [text] that matches [query] is bold. */
    private fun highlightMatch(text: String, query: String): CharSequence {
        if (query.isEmpty()) return text
        val at = text.indexOf(query, ignoreCase = true)
        if (at < 0) return text
        return android.text.SpannableString(text).apply {
            setSpan(
                android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                at,
                at + query.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    /** Puts the chosen text in the address bar and goes there (a search or an address). */
    private fun openSuggestion(text: String) {
        urlInput.setText(text)
        urlInput.setSelection(text.length)
        hideSuggestions()
        navigateToInput()
    }

    private fun requestRemoteSuggestions(q: String) {
        if (q.isEmpty() || !urlInput.hasFocus()) return
        val engine = SettingsRepository.searchEngine().id
        val key = engine + "|" + q.lowercase()
        val cached = suggestCache[key]
        if (cached != null) {
            remoteQuery = q
            remoteResults = cached
            renderSuggestions(q)
            return
        }
        // 29.0: a late keystroke after the activity has stopped must not throw
        if (suggestExecutor.isShutdown) return
        suggestExecutor.execute {
            val result = SearchSuggest.fetch(engine, q)
            mainHandler.post {
                suggestCache[key] = result
                // only an answer for what is still typed is shown
                if (urlInput.hasFocus() && urlInput.text.toString().trim() == q) {
                    remoteQuery = q
                    remoteResults = result
                    renderSuggestions(q)
                }
            }
        }
    }

    private fun hideSuggestions() {
        mainHandler.removeCallbacks(fetchSuggestionsLater)
        try {
            if (suggestionPopup?.isShowing == true) suggestionPopup?.dismiss()
        } catch (t: Throwable) {
            // ignore
        }
    }

    // ------------------------------------------------------------- find bar


    private fun findAll(query: String) {
        val view = currentWebView() ?: return
        if (query.isBlank()) {
            view.clearMatches()
            findCount.text = ""
            return
        }
        allowPageMove()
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
        val view = PinchWebView(this)
        // 30.6: the page's renderer keeps its priority in the background, so Android is less likely to end it
        try {
            view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        } catch (t: Throwable) {
            // older WebView: the default policy applies
        }
        view.tag = tab.id
        injectAdGuard(view)
        // 31.0: the page is held still from the first finger of a pinch until the zoom is back at its
        // opening scale (zoomed in = held; zoomed out to the opening scale = free again)
        // 33.0: a zoomed-in page stays locked after the fingers lift. It is released only when the
        // reader zooms back to the opening scale (PinchWebView reports that as zoomed out).
        view.onPinchStarted = { view.evaluateJavascript(PinchFreeze.callScript(true), null) }
        view.onPinchEnded = { on ->
            view.evaluateJavascript(PinchFreeze.callScript(on), null)
            view.evaluateJavascript("window.__omniScreenLockZoom && window.__omniScreenLockZoom($on);", null)
        }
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
            textZoom = 100
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // 28.2: Safe Browsing stays on, as chosen: known phishing and malware sites keep the browser's warning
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
                    touchSerial++
                    touchDownX = event.x
                    touchDownY = event.y
                    webView.removeCallbacks(longPressRunnable)
                    webView.postDelayed(longPressRunnable, longPressDelayMs())
                    // 33.0: while the address box is being typed in, the page does not take the focus
                    if (!(urlInput.hasFocus() && !typingEnded)) {
                        try {
                            webView.requestFocusFromTouch()
                        } catch (t: Throwable) {
                            // ignore
                        }
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(event.x - touchDownX) > touchSlopPx() ||
                        Math.abs(event.y - touchDownY) > touchSlopPx()
                    ) {
                        webView.removeCallbacks(longPressRunnable)
                    }
                }

                MotionEvent.ACTION_UP -> {
                    webView.removeCallbacks(longPressRunnable)
                    // 16.0: the word menu follows the selection once the handles have settled
                    webView.postDelayed({ (webView as? WebView)?.let { wv -> refreshWordMenu(wv) } }, 200L)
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
        // 7.7: when the WebView loses focus, the page's focused element is released too,
        // so the next focus restore has nothing to scroll to (see PageGuard.RELEASE_FOCUS).
        view.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                try {
                    view.evaluateJavascript(PageGuard.RELEASE_FOCUS, null)
                } catch (t: Throwable) {
                    // the tab is gone
                }
            }
        }
        attachStealth(view)
        attachBridge(view)
        if (loadNow) loadInto(view, tab.url)
        return view
    }

    /** 22.0: the host the reader asked for in each tab, by typing it, a bookmark, history or a new tab. */
    private val userAskedHost = HashMap<String, String>()

    private fun markUserLoad(tabId: String, url: String) {
        val host = Ui.hostOf(url)
        if (tabId.isNotEmpty() && host.isNotBlank()) userAskedHost[tabId] = host
    }

    /** 22.0: a navigation to the host the reader asked for is the reader's own choice. */
    private fun isUserAsked(view: WebView, target: String): Boolean {
        val tabId = view.tag as? String ?: return false
        val asked = userAskedHost[tabId] ?: return false
        val host = Ui.hostOf(target)
        if (host.isBlank()) return false
        return host == asked || host.endsWith("." + asked) || asked.endsWith("." + host)
    }

    /**
     * 22.0: is this main-frame navigation an ad? An ad network on the known list is always refused,
     * except a tapped shortener. The heuristic families (free TLDs, bare IP addresses, ad-like
     * subdomains, tracker paths) are refused only when the page moved by itself: a link the reader
     * tapped and an address the reader typed always open.
     */
    private fun isAdNavigation(view: WebView, target: String, isRedirect: Boolean): Boolean {
        // 28.2: the reader asked to browse any site. A page's own redirect to an ad network is
        // no longer refused in the main frame; auto popups are still closed (see onCreateWindow
        // and the popup rescue in onPageStarted), and ads inside a page are still blocked.
        return false
    }

    /** 30.3: true when the page that opened popup [popupId] has ad blocking on (not Off). */
    private fun popupBlockingOn(popupId: String): Boolean {
        val owner = popupOwner[popupId] ?: return true
        return blockLevelOf(openPageUrl[owner]) != BlockLevel.OFF
    }

    /** 30.6: a find or a similar action moves the page on purpose, so the screen lock lets it through. */
    private fun allowPageMove() {
        currentWebView()?.evaluateJavascript("window.__omniAllowScroll && window.__omniAllowScroll(1500)", null)
    }

    /** 27.0: the page a tab shows, read without touching the WebView (the network thread asks too). */
    private fun pageUrlOf(view: WebView): String? = (view.tag as? String)?.let { openPageUrl[it] }

    /**
     * 27.0: a navigation a page started by itself (a redirect, or a script with no link tapped behind it)
     * to an ad network is refused. An address the reader typed, and a link the reader tapped, load.
     * A tap that is not on a link cannot send the reader to an ad network: that is how overlays hijack taps.
     */
    private fun refusesPageNavigation(view: WebView, target: String, isRedirect: Boolean): Boolean {
        if (isUserAsked(view, target)) return false
        if (lastTouchWasAnchor && lastTouchAt > 0L && System.currentTimeMillis() - lastTouchAt <= 1500) return false
        // with no page open, a navigation from the start page or the address bar is the reader's own
        val pageOpen = (view.tag as? String)?.let { openPageUrl[it] }?.startsWith("http") == true
        return pageOpen || isRedirect
    }

    private fun loadInto(view: WebView, url: String) {
        (view.tag as? String)?.let { markUserLoad(it, url) }
        if (SearchEngine.isHomeUrl(url)) {
            view.loadUrl("about:blank")
        } else {
            view.loadUrl(url)
        }
    }

    /**
     * 22.0: a page that cannot be opened shows a plain explanation with a Try again button,
     * instead of a short toast and a blank tab.
     */
    private fun showErrorPage(view: WebView, failing: String, code: Int, description: String) {
        val host = escapeHtml(Ui.hostOf(failing).ifBlank { failing })
        // 25.0: whether the site was already tried over secure DNS (the reasons say so)
        val overSecure = SecureDns.usesSecureDns(Ui.hostOf(failing))
        val reason = when (code) {
            WebViewClient.ERROR_HOST_LOOKUP ->
                if (overSecure) {
                    "Secure DNS could not find this address either. Check the spelling. The network may be blocking the site."
                } else {
                    "The address could not be found. Check the spelling, or the network and DNS setting."
                }
            WebViewClient.ERROR_CONNECT ->
                if (overSecure) {
                    "The site refused the connection, even over secure DNS. It may be down, or blocked by the network."
                } else {
                    "The site refused the connection, or the phone could not reach it."
                }
            WebViewClient.ERROR_TIMEOUT ->
                if (overSecure) {
                    "The site did not answer, even over secure DNS. Try again later."
                } else {
                    "The site took too long to answer. Try again."
                }
            WebViewClient.ERROR_IO -> "The connection dropped while the page was loading."
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE ->
                "A secure connection could not be made to this site."
            WebViewClient.ERROR_BAD_URL -> "The address is not valid."
            WebViewClient.ERROR_UNSUPPORTED_SCHEME -> "This kind of address cannot be opened here."
            WebViewClient.ERROR_FILE_NOT_FOUND -> "The page was not found."
            WebViewClient.ERROR_TOO_MANY_REQUESTS -> "The site asked the browser to wait. Try again in a moment."
            WebViewClient.ERROR_REDIRECT_LOOP -> "The site sends the browser around in a loop."
            else -> "The page could not be loaded." + if (description.isNotBlank()) " (" + escapeHtml(description) + ")" else ""
        }
        val link = escapeHtml(failing)
        // 25.0: the other way in when the phone's DNS is the problem
        val secureButton = if (overSecure) {
            ""
        } else {
            "<a class=\"btn\" style=\"margin-left:8px;background:#5f6368\" href=\"omni://secure-dns?u=" +
                java.net.URLEncoder.encode(failing, "UTF-8") + "\">Open with secure DNS</a>"
        }
        val html = """<!doctype html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
body{font-family:sans-serif;margin:0;padding:32px 22px;background:#fff;color:#202124}
h1{font-size:20px;margin:0 0 12px}
p{color:#5f6368;line-height:1.5;font-size:15px;margin:8px 0}
.host{font-size:14px;word-break:break-all;color:#202124;font-weight:600}
a.btn{display:inline-block;margin-top:20px;padding:12px 20px;border-radius:6px;background:#1a73e8;color:#fff;text-decoration:none;font-weight:600}
@media (prefers-color-scheme: dark){body{background:#202124;color:#e8eaed}p{color:#9aa0a6}.host{color:#e8eaed}}
</style></head><body>
<h1>This page can't be opened</h1>
<p class="host">$host</p>
<p>$reason</p>
<a class="btn" href="$link">Try again</a>$secureButton
</body></html>"""
        try {
            view.loadDataWithBaseURL(failing, html, "text/html", "utf-8", failing)
        } catch (t: Throwable) {
            Ui.toast(this, "Could not load page")
        }
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private val omniWebViewClient = object : WebViewClient() {
        // 14.0: a pinch that changes the page's scale is seen here (WebView has no such callback)
        override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
            super.onScaleChanged(view, oldScale, newScale)
            (view as? PinchWebView)?.onPageScaleChanged()
        }


        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val target = request.url.toString()

            // 25.0: the "Open with secure DNS" button of the error page
            if (target.startsWith("omni://secure-dns")) {
                val wanted = android.net.Uri.parse(target).getQueryParameter("u").orEmpty()
                if (wanted.startsWith("http")) {
                    SecureDns.force(Ui.hostOf(wanted))
                    Ui.toast(this@MainActivity, "Opening with secure DNS…")
                    loadInto(view, wanted)
                }
                return true
            }

            // 7.0: "an ad trashed my tab". Three separate guards, in order of how
            // certain they are:
            //   1. a known ad network / ad API path is never a destination;
            //   2. a burn-domain host reached without a tap (or through a chain of
            //      redirects) is an ad;
            //   3. a popup that just repeats the page you are already on is the
            //      duplicate-tab trick.
            if (request.isForMainFrame && isDuplicatePopup(view, target)) return true

            // a link the reader really tapped may pass through a shortener, but
            // nothing else gets to open an ad destination — not even on a tap, which
            // is exactly how a popunder is born.
            if (request.isForMainFrame && isAdNavigation(view, target, request.isRedirect)) {
                blockAdNavigation(view, target)
                return true
            }
            // 9.0: a new window that goes to another page of the same site ("next page",
            // "My library") is that page in the tab the reader is on, not a new tab.
            if (request.isForMainFrame && isSameSitePopup(view, target)) return true
            // 7.1: this popup is loading its first real page — now it earns a place
            // on screen. Everything above (ads, duplicates) never gets this far, so
            // an ad popup is closed by its timer instead of being shown and undone.
            val popupId = view.tag as? String
            if (request.isForMainFrame && target.startsWith("http") && popupId != null &&
                popupPending.remove(popupId)
            ) {
                mainHandler.post {
                    TabsRepository.selectTab(popupId)
                    showTab(popupId)
                }
            }
            return openExternallyIfNeeded(target)
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest
        ): WebResourceResponse? {
            if (request.isForMainFrame) {
                // 30.2: every main-frame request is a visit, redirect hops included. The request
                // comes in on the network thread, so the record is made on the UI thread, where
                // the popup and tab state live.
                val visitTab = view.tag as? String
                val visitUrl = request.url.toString()
                if (visitTab != null && visitUrl.startsWith("http")) {
                    mainHandler.post {
                        if (!popupPending.contains(visitTab)) recordHistory(visitTab, visitUrl, "")
                    }
                }
                // 28.2: every main-frame page loads, whatever its host (the reader asked to browse
                // any site). Popups are still closed by their own checks.
                // 24.0: the page itself is fetched over the chosen DNS (null = the WebView loads it)
                return secureFetch(view, request)
            }
            // 12.0: remember the video files this page asks for, from the network itself
            (view.tag as? String)?.let { id ->
                MediaSniffer.record(id, request.url.toString(), request.requestHeaders?.get("Accept"))
            }
            return try {
                if (Blocker.isAdRequest(request.url.toString(), pageUrlOf(view), blockLevelOf(pageUrlOf(view)))) {
                    WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                } else {
                    secureFetch(view, request)
                }
            } catch (t: Throwable) {
                null
            }
        }

        /** 24.0: a page or file fetched over the chosen DNS; any failure leaves it to the WebView. */
        private fun secureFetch(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            return try {
                SecureDns.intercept(request, view.settings.userAgentString, pageUrlOf(view))
            } catch (t: Throwable) {
                null
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            super.onPageStarted(view, url, favicon)
            // 30.6: Screen Lock Focus is on or off for this page, as set in Settings
            view.evaluateJavascript("window.__omniScreenLockOn = ${SettingsRepository.screenLockFocus};", null)
            (view.tag as? String)?.let { openPageUrl[it] = url }
            // 14.0: a new page is not frozen, whatever the last one was
            (view as? PinchWebView)?.resetForNewPage()
            // 12.0: the video list belongs to this page only
            (view.tag as? String)?.let { MediaSniffer.pageStarted(it, url) }
            // 12.0: a pending restore only belongs to the address it was asked for
            (view.tag as? String)?.let { id ->
                val expected = restoreOnNextLoad[id]
                if (expected != null && ScrollMemory.keyOf(expected) != ScrollMemory.keyOf(url)) {
                    restoreOnNextLoad.remove(id)
                }
            }

            // 7.0: a last-chance rescue. Some ads navigate with history tricks or a
            // meta refresh, which never reach shouldOverrideUrlLoading. If the tab
            // is now sitting on an ad destination, put the last good page back.
            val rescueId = view.tag as? String
            if (rescueId != null && url.startsWith("http") &&
                (popupPending.contains(rescueId) || popupOwner.containsKey(rescueId)) &&
                (Blocker.isHardAdHost(url) || (Blocker.isAdDestination(url) && !userPopups.contains(rescueId)) ||
                    (AbuseList.matches(url) && popupBlockingOn(rescueId)))
            ) {
                userPopups.remove(rescueId)
                // an ad popup that slipped through: it never becomes a visible tab
                popupPending.remove(rescueId)
                popupOwner.remove(rescueId)
                popupBornAt.remove(rescueId)
                try {
                    view.stopLoading()
                } catch (t: Throwable) {
                    // ignore
                }
                mainHandler.post { discardPopupTab(rescueId) }
                return
            }
            if (rescueId != null && url.startsWith("http") && isAdNavigation(view, url, false) &&
                System.currentTimeMillis() - lastTouchAt > 900 && !lastTouchWasAnchor
            ) {
                val safe = lastSafeUrl[rescueId]
                if (safe != null && safe != url) {
                    try {
                        view.stopLoading()
                        view.loadUrl(safe)
                    } catch (t: Throwable) {
                        // ignore
                    }
                    Ui.toast(this@MainActivity, "Rescued this tab from an ad page")
                    return
                }
            }
            try {
                view.evaluateJavascript(StealthScript.SCRIPT, null)
            } catch (t: Throwable) {
                // older WebView: the document-start hook is not available either
            }
            val tabId = view.tag as? String ?: return
            val clean = normalizeUrl(url)
            // The blank "go home" page belongs to the start page — but a popup tab
            // is born at about:blank too, and that one is not the start page.
            val wasStartPage = SearchEngine.isStartPage(TabsRepository.tab(tabId)?.url.orEmpty())
            val storedUrl = if (clean == BLANK_PAGE && wasStartPage) SearchEngine.START_PAGE else clean
            TabsRepository.updateTab(tabId, url = storedUrl, touch = true)
            // 7.4: every tab records its own load, on screen or not, so the bar can
            // follow the tab the reader is actually looking at.
            setTabLoading(tabId, 0)
            if (TabsRepository.activeTabId == tabId) {
                if (!SearchEngine.isHomeUrl(clean) && clean != BLANK_PAGE &&
                    homePage.visibility == View.VISIBLE
                ) {
                    // a real page is taking over: hide the start page overlay
                    homePage.visibility = View.GONE
                    homePage.closeKeyboard()
                    view.visibility = View.VISIBLE
                }
                paintProgress(tabId)
                if (!urlInput.hasFocus()) {
                    urlInput.setText(if (SearchEngine.isHomeUrl(clean)) "" else clean)
                }
                updateChrome()
            }
            injectForPage(view, clean, "start")
        }

        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            // 14.0: the page's opening scale; a pinch above it counts as zoomed in
            (view as? PinchWebView)?.markBaseScale()
            val tabId = view.tag as? String ?: return
            // 27.0: a finished page is no longer loading, so the progress line cannot stay on screen
            setTabLoading(tabId, 100)
            val clean = normalizeUrl(url)
            // 30.6: a normal tab that is signed in to a site remembers it; a private tab's host is tracked
            if (url.startsWith("http")) {
                if (TabsRepository.group(TabsRepository.tab(tabId)?.groupId ?: "")?.incognito == true) {
                    Ui.hostOf(url).takeIf { it.isNotBlank() }?.let { incognitoHosts.add(it) }
                } else {
                    SignInRepository.noteFrom(url)
                }
            }
            // 30.3: a bookmarked page keeps a picture for the bookmark manager, taken once it has settled
            if (url.startsWith("http") && BookmarksRepository.isBookmarked(url) &&
                TabsRepository.group(TabsRepository.tab(tabId)?.groupId ?: "")?.incognito != true
            ) {
                mainHandler.postDelayed({
                    val live = webViews[tabId]
                    if (live != null && TabsRepository.tab(tabId) != null) {
                        Thumbnails.saveForUrl(this@MainActivity, url, live)
                    }
                }, 900L)
            }
            // 6.0: the blank page used by "go home" belongs to the start page
            if (clean == BLANK_PAGE) {
                // 6.2: a popup tab also starts at about:blank. Only a tab that really
                // is the start page may paint the speed dial, otherwise the start
                // page was drawn on top of a video (YouTube's "open in new tab").
                val tabUrl = TabsRepository.tab(tabId)?.url.orEmpty()
                if (!SearchEngine.isStartPage(tabUrl)) {
                    TabsRepository.updateTab(tabId, url = BLANK_PAGE, touch = false)
                    return
                }
                TabsRepository.updateTab(tabId, url = SearchEngine.START_PAGE)
                if (TabsRepository.activeTabId == tabId) showHomeOverlay()
                return
            }
            TabsRepository.updateTab(tabId, url = clean)
            if (!Blocker.isHardAdHost(clean)) lastSafeUrl[tabId] = clean
            applyZoom(view, clean)
            injectForPage(view, clean, "end")
            // 7.10 / 12.0: the reader's place comes back after a reload or an app restart of
            // the same address. Every other page (a link, a next-page button, a typed address,
            // a page change) starts at its top, as a new tab does, and no scroll lock carries
            // over to it. This applies to every site.
            if (clean.startsWith("http")) {
                view.evaluateJavascript(ScrollMemory.SCRIPT, null)
                val expected = restoreOnNextLoad.remove(tabId)
                val saved = if (expected != null && ScrollMemory.keyOf(expected) == ScrollMemory.keyOf(url)) {
                    ScrollMemory.savedY(applicationContext, url)
                } else {
                    null
                }
                if (saved != null) {
                    view.evaluateJavascript(ScrollMemory.restoreCall(saved), null)
                } else {
                    ScrollMemory.save(applicationContext, url, 0)
                    view.evaluateJavascript(ScrollMemory.startAtTopCall(), null)
                }
            } else {
                restoreOnNextLoad.remove(tabId)
            }
            // 11.0 / 31.0: infinite feeds are read in pages of 10 (a page without a feed is left alone)
            if (clean.startsWith("http") && SettingsRepository.feedPagingFor(Ui.hostOf(clean))) {
                view.evaluateJavascript(FeedPager.enableScript(), null)
            }
            // 7.0: a pinned tab starts its keep-alive as soon as it has a document,
            // even while another tab is the one on screen.
            if (TabsRepository.tab(tabId)?.pinned == true) {
                try {
                    view.evaluateJavascript(KeepAliveScript.reapplyScript(), null)
                } catch (t: Throwable) {
                    // ignore
                }
            }
            setHistoryTitle(tabId, clean, view.title ?: "")
            setTabLoading(tabId, 100)
            if (TabsRepository.activeTabId == tabId) {
                paintProgress(tabId)
                updateChrome()
                maybeHighlight(view)
            }
            scheduleBlankCheck(view, tabId, clean)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            val tabId = view.tag as? String ?: return
            if (url == BLANK_PAGE) {
                val tabUrl = TabsRepository.tab(tabId)?.url.orEmpty()
                val target = if (SearchEngine.isStartPage(tabUrl)) SearchEngine.START_PAGE else BLANK_PAGE
                TabsRepository.updateTab(tabId, url = target, touch = false)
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
            if (!request.isForMainFrame) return
            (view.tag as? String)?.let { setTabLoading(it, 100) }
            val failing = request.url.toString()
            if (!failing.startsWith("http")) return
            // a page the reader stopped on purpose is not an error
            val text = error.description?.toString().orEmpty()
            if (text.contains("ERR_ABORTED")) return
            // 25.0: the phone's own DNS could not reach the site: once, the site is opened over secure DNS
            val host = Ui.hostOf(failing)
            val dnsTrouble = error.errorCode == WebViewClient.ERROR_HOST_LOOKUP ||
                error.errorCode == WebViewClient.ERROR_CONNECT ||
                error.errorCode == WebViewClient.ERROR_TIMEOUT
            if (dnsTrouble && host.isNotEmpty() && !SecureDns.usesSecureDns(host)) {
                SecureDns.force(host, remember = false)
                Ui.toast(this@MainActivity, "Opening $host with secure DNS…")
                loadInto(view, failing)
                return
            }
            showErrorPage(view, failing, error.errorCode, text)
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: android.webkit.RenderProcessGoneDetail
        ): Boolean {
            val tabId = view.tag as? String
            // 31.2: the reloaded page goes back to the place the reader had reached
            if (tabId != null) {
                val lastUrl = try {
                    view.url
                } catch (t: Throwable) {
                    null
                }
                restoreOnNextLoad[tabId] = lastUrl ?: TabsRepository.tab(tabId)?.url.orEmpty()
            }
            webViews.remove(tabId)
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
            if (tabId != null) {
                Ui.toast(this@MainActivity, "This page ran out of memory — reloading it at the same place")
                mainHandler.post { if (TabsRepository.tab(tabId) != null) showTab(tabId) }
            }
            return true
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: android.net.http.SslError
        ) {
            val errorHost = Ui.hostOf(error.url.orEmpty())
            val tabId = view.tag as? String
            val asked = tabId?.let { userAskedHost[it] }
            val isPage = errorHost.isNotBlank() &&
                (errorHost == Ui.hostOf(view.url.orEmpty()) || errorHost == asked)
            if (!isPage || isFinishing || isDestroyed) {
                // a picture or script from a site with a broken certificate is refused and the page goes on
                handler.cancel()
                return
            }
            val why = when (error.primaryError) {
                android.net.http.SslError.SSL_EXPIRED -> "the certificate has expired"
                android.net.http.SslError.SSL_IDMISMATCH -> "the certificate is for a different site"
                android.net.http.SslError.SSL_NOTYETVALID -> "the certificate is not valid yet"
                android.net.http.SslError.SSL_DATE_INVALID -> "the phone's date or time is wrong"
                else -> "the certificate is not trusted"
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("This connection is not private")
                .setMessage("$errorHost: $why. Continue only if you trust this site and this network.")
                .setNegativeButton("Go back") { _, _ -> handler.cancel() }
                .setPositiveButton("Continue anyway") { _, _ -> handler.proceed() }
                .setOnCancelListener { handler.cancel() }
                .show()
        }
    }

    private val omniChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            // 7.4: the event is recorded for *its own* tab. A background tab that is
            // half way through a page never touches the bar of the tab on screen.
            val tabId = view.tag as? String ?: return
            setTabLoading(tabId, newProgress)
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
            val ownerTabId = view.tag as? String
            val group = TabsRepository.activeGroupId.ifBlank {
                TabsRepository.ensureDefaultGroup().id
            }
            val tab = TabsRepository.insertTab(group, ownerTabId ?: "", "about:blank", "New tab")
            if (isUserGesture) userPopups.add(tab.id)
            val popupView = createTabWebView(tab, loadNow = false)
            webViews[tab.id] = popupView
            webContainer.addView(popupView)
            // 7.0: remember who opened this tab — a popup that repeats the page it
            // came from is an ad, not a new tab (see isDuplicatePopup).
            if (ownerTabId != null) popupOwner[tab.id] = ownerTabId
            popupBornAt[tab.id] = System.currentTimeMillis()
            popupPending.add(tab.id)
            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popupView
            resultMsg.sendToTarget()
            // 7.1: the tab is created in the background. The reader keeps the page
            // they were on; when the popup really loads something, shouldOverride
            // UrlLoading brings it to the front. A popup that never navigates is
            // closed here, so a blocked ad leaves no empty tab behind.
            ChangeBus.tabsChanged()
            tabStrip.refresh()
            mainHandler.postDelayed({
                val userTap = userPopups.remove(tab.id)
                if (!popupPending.remove(tab.id)) return@postDelayed
                // a popup that wrote its own document (a payment window, an OAuth
                // box) still counts as content; only an empty one is closed again
                val popupNow = webViews[tab.id]
                val landed = popupNow?.url.orEmpty()
                if (popupNow != null && landed.startsWith("http") &&
                    !Blocker.isHardAdHost(landed) && (userTap || !Blocker.isAdDestination(landed))
                ) {
                    TabsRepository.selectTab(tab.id)
                    showTab(tab.id)
                } else {
                    discardPopupTab(tab.id)
                }
            }, 6000L)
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
     * 6.2: the per-site zoom is applied when a page finishes loading.
     *
     * It no longer touches `textZoom` (which relayouts the whole page and used to
     * throw the reader back to the top); the CSS zoom is injected instead and it
     * keeps the scroll position by itself.
     */
    private fun applyZoom(view: WebView, url: String) {
        try {
            val host = Ui.hostOf(url)
            if (host.isEmpty()) return
            if (ZoomRepository.textOnly) {
                // the text size is a WebView setting that survives navigation: set it to this site's
                val text = ZoomRepository.getText(host)
                if (view.settings.textZoom != text) view.settings.textZoom = text
            } else {
                if (view.settings.textZoom != 100) view.settings.textZoom = 100
                val target = ZoomRepository.get(host)
                if (target != 100) applyZoomLevels(view, target, 100, false, announce = false)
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

    /** 30.2: the title of a finished page goes onto its visit. Incognito tabs are never recorded. */
    private fun setHistoryTitle(tabId: String, url: String, title: String) {
        if (!url.startsWith("http")) return
        val group = TabsRepository.group(TabsRepository.tab(tabId)?.groupId ?: "")
        if (group?.incognito == true) return
        HistoryRepository.setTitle(url, title)
    }

    /**
     * 7.1: the page scrubber is [PageGuard] now — one script that hides the
     * site's skip-navigation links (the blue "Skip to content" square in the
     * corner) without moving the layout, and removes any overlay an older
     * element-editor or a rule preview left behind. 7.5: it never scrolls the page.
     */
    private val pageHygieneScript: String get() = PageGuard.SCRIPT

    private fun injectForPage(view: WebView, url: String, phase: String) {
        if (!url.startsWith("http")) return
        if (phase == "start") {
            view.evaluateJavascript(pageHygieneScript, null)
            applyBlockerCss(view, url)
            applyRules(view, url)
            if (SettingsRepository.capitalizeWords) {
                view.evaluateJavascript(CapitalizeScript.enable(), null)
            }
        } else {
            applyRules(view, url)
            applyBlockerCss(view, url)
            view.evaluateJavascript(pageHygieneScript, null)
            view.evaluateJavascript(ContextScript.SCRIPT, null)
            if (SettingsRepository.capitalizeWords) {
                view.evaluateJavascript(CapitalizeScript.enable(), null)
            }
            if (blockLevelOf(url).atLeast(BlockLevel.STRONG)) {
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

    /** 30.3: the ad-blocking level that applies to the page at [pageUrl]. */
    private fun blockLevelOf(pageUrl: String?): BlockLevel {
        if (!SettingsRepository.adBlockEnabled) return BlockLevel.OFF
        val host = Ui.hostOf(pageUrl.orEmpty())
        if (host.isBlank()) return BlockLevel.DEFAULT
        return SettingsRepository.blockLevelFor(SiteIdentity.siteOf(host))
    }

    /** 30.3: the shield in the address bar: shows the level of the site on screen. */
    private fun paintShield() {
        if (!::btnShield.isInitialized) return
        val level = blockLevelOf(TabsRepository.activeTab()?.url)
        btnShield.alpha = if (level == BlockLevel.OFF) 0.4f else 1f
        btnShield.setTextColor(if (level == BlockLevel.OFF) ThemeManager.muted() else ThemeManager.accentColor())
        btnShield.contentDescription = "Ad blocking: ${level.label}"
    }

    /** 30.3: the level sheet for the site on screen. A change applies when the page loads again. */
    private fun openBlockLevel() {
        val url = TabsRepository.activeTab()?.url.orEmpty()
        val site = SiteIdentity.siteOf(Ui.hostOf(url))
        if (site.isBlank() || !url.startsWith("http")) {
            Ui.toast(this, "Open a site first")
            return
        }
        Panels.blockLevel(this, site, SettingsRepository.blockLevelFor(site)) { level ->
            SettingsRepository.setBlockLevel(site, level)
            // the page's own scripts read this flag before they run, so it is kept on the site
            currentWebView()?.evaluateJavascript(
                "try{if(${if (level == BlockLevel.OFF) "true" else "false"}){" +
                    "localStorage.setItem('omni_block','off')}else{localStorage.removeItem('omni_block')}}catch(e){}",
                null
            )
            paintShield()
            currentWebView()?.reload()
            Ui.toast(this, "$site: ${level.label}")
        }
    }

    private fun applyBlockerCss(view: WebView, url: String) {
        try {
            if (!blockLevelOf(url).atLeast(BlockLevel.STRONG)) return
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

    // ------------------------------------------------------------ rule preview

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
            val listener = androidx.webkit.WebViewCompat.WebMessageListener { webView, message, sourceOrigin, _, _ ->
                onBridgeMessage(webView, message.data ?: "", sourceOrigin)
            }
            androidx.webkit.WebViewCompat.addWebMessageListener(view, "OmniBridge", setOf("*"), listener)
        } catch (t: Throwable) {
            // Older WebView builds: the page scroll memory stays off, nothing else changes.
        }
    }

    private fun onBridgeMessage(
        view: WebView,
        raw: String,
        origin: Uri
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
            // 7.6: the page-side recorder reports an upward jump nobody caused
            "scroll-jump" -> ScrollDiagnostics.record(json, Ui.hostOf(currentUrl))
            // 7.10: the page's reader position, kept so a reload or restart returns to it
            "scroll-memory" -> if (json.has("y")) {
                ScrollMemory.save(applicationContext, currentUrl, json.optInt("y"))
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


    /** One line of text for a header: spaces collapsed, cut to the header length. */
    private fun String.oneLine(): String =
        replace(Regex("\\s+"), " ").trim().take(SiteIdentity.HEADER_MAX)

    /**
     * 6.1: the long-press menu is Chrome's bottom sheet now.
     *
     * Same actions as before, but grouped the way Chrome groups them ("Open",
     * "Copy & share", "Image", "Video", "Selection"), each row with an icon tile,
     * and a header that shows the site icon, the text you pressed and its address.
     */
    /** 37.0: the window a task belongs to, from the intent it was started with. Null when unknown. */
    private fun taskWindowId(base: Intent?): String? {
        if (base == null) return null
        val id = base.getStringExtra(EXTRA_WINDOW_ID)
        return when {
            !id.isNullOrEmpty() -> id
            base.action == Intent.ACTION_MAIN -> TabsRepository.MAIN_WINDOW
            else -> null
        }
    }

    /**
     * 37.0: the window ids that have a live task of this app (Recents included). Null when the list
     * cannot be read completely, which is before Android 10 or when a task has an unknown origin.
     * Nothing is decided from a partial list.
     */
    private fun liveWindowIds(): Set<String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
        val ids = HashSet<String>()
        for (task in am.appTasks) {
            ids.add(taskWindowId(task.taskInfo?.baseIntent) ?: return null)
        }
        return ids
    }

    /** 37.0: brings the task of another window to the front. */
    private fun switchToWindow(id: String) {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val task = am.appTasks.firstOrNull { taskWindowId(it.taskInfo?.baseIntent) == id }
        if (task == null) {
            Ui.toast(this, "That window is no longer open")
            return
        }
        try {
            task.moveToFront()
        } catch (t: Throwable) {
            Ui.toast(this, "Could not switch to that window")
        }
    }

    /**
     * 37.0: the window list. Every open window shows its active tab and its tab count. Tapping
     * another window brings it forward; a "New window" can be closed from here.
     */
    private fun showWindows() {
        drawerLayout.closeDrawers()
        val openIds = (liveWindowIds() ?: emptySet()) + windowId
        val ids = openIds.sortedWith(compareBy<String>({ it != TabsRepository.MAIN_WINDOW }, { it }))
        val rows = ids.map { id ->
            val summary = TabsRepository.windowSummary(id)
            val kind = when (id) {
                windowId -> "This window"
                TabsRepository.MAIN_WINDOW -> "Main window"
                else -> "Other window"
            }
            val count = if (summary.tabCount == 1) "1 tab" else "${summary.tabCount} tabs"
            com.omni.browser.ui.ChromeMenuSheet.Row(
                if (id == windowId) "▣" else "⧉",
                summary.title.oneLine().take(60),
                "$kind · $count"
            ) {
                if (id != windowId) switchToWindow(id)
            }
        }
        val sections = arrayListOf(
            com.omni.browser.ui.ChromeMenuSheet.Section("Windows · ${ids.size} open", rows)
        )
        if (windowId != TabsRepository.MAIN_WINDOW) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "This window",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("✕", "Close this window", "Its tabs are closed too") {
                            finish()
                        }
                    )
                )
            )
        }
        com.omni.browser.ui.ChromeMenuSheet.show(this, "Windows", "${ids.size} open", null, sections)
    }

    /**
     * 37.0: the name this window has in Recents: "Omni · page title". A private group shows only
     * "Omni · Incognito", so a private page title is never shown there.
     */
    private fun refreshTaskLabel() {
        val label = when {
            TabsRepository.activeGroup()?.incognito == true -> "Omni · Incognito"
            else -> {
                val tab = TabsRepository.activeTab()
                val title = tab?.let { t -> t.title.ifBlank { Ui.shortUrl(t.url) } }?.oneLine()?.take(60)
                if (title.isNullOrBlank()) "Omni" else "Omni · $title"
            }
        }
        try {
            setTaskDescription(ActivityManager.TaskDescription(label))
        } catch (t: Throwable) {
            // the Recents name stays as it was
        }
    }

    /**
     * 36.0: bookmarks a link in Speed dial. A link already saved is not saved twice.
     */
    private fun bookmarkLink(url: String, title: String) {
        if (!url.startsWith("http")) {
            Ui.toast(this, "Only web addresses can be bookmarked")
            return
        }
        if (BookmarksRepository.isBookmarked(url)) {
            Ui.toast(this, "Already bookmarked")
            return
        }
        BookmarksRepository.add(url, title.oneLine().ifBlank { Ui.shortUrl(url) })
        Ui.toast(this, "Bookmarked")
    }

    /**
     * 36.0: opens a picture in Google Lens, which finds where else it appears. Lens reads a picture
     * from a web address, so a picture that only exists on the device cannot be sent.
     */
    private fun searchImageWithLens(image: String) {
        if (!image.startsWith("http")) {
            Ui.toast(this, "Lens needs a web picture address")
            return
        }
        openUrlInNewTab("https://lens.google.com/uploadbyurl?url=" + java.net.URLEncoder.encode(image, "UTF-8"))
    }

    /**
     * 36.0: the selected text becomes a note. The first line is the title, the whole text is the body,
     * and the page it came from is kept as the note's link.
     */
    private fun saveSelectionToNotes(text: String, pageUrl: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        val firstLine = body.lineSequence().first().trim().take(60)
        NotesRepository.upsert(
            NoteEntry(
                title = firstLine,
                body = body,
                linkUrl = if (pageUrl.startsWith("http")) pageUrl else ""
            )
        )
        Ui.toast(this, "Saved to notes")
    }

    /**
     * 36.0: copies the page as a Markdown link, [Title](address), ready to paste into notes or chat.
     * Brackets in the title are escaped so the link keeps its shape.
     */
    private fun copyPageAsMarkdown(title: String, url: String) {
        val label = title.oneLine().ifBlank { Ui.hostOf(url) }
            .replace("[", "\\[").replace("]", "\\]")
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("page", "[$label]($url)"))
        Ui.toast(this, "Copied as a Markdown link")
    }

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

        fun copyText(label: String, value: String) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            Ui.toast(this, Ui.shortUrl(value).ifBlank { "Copied" } + " copied")
        }

        val sections = ArrayList<com.omni.browser.ui.ChromeMenuSheet.Section>()
        // 9.0: the header names the element that was pressed: the link, else the video,
        // else the picture, else the page. Its own address is the second line.
        val pageUrl = payload.optString("pageUrl").ifBlank { activeUrl() }
        val pageTitle = payload.optString("pageTitle")
        val alt = payload.optString("alt")
        val videoTitle = payload.optString("videoTitle")
        val isVideo = video.isNotBlank() || payload.optBoolean("isVideo")
        val headerText: String
        val headerSub: String
        when {
            link.isNotBlank() -> {
                headerText = linkText.ifBlank { alt }.ifBlank { Ui.hostOf(link) }.oneLine()
                headerSub = SiteIdentity.headerUrl(link)
            }
            isVideo -> {
                headerText = videoTitle.ifBlank { pageTitle }.ifBlank { "Video" }.oneLine()
                headerSub = SiteIdentity.headerUrl(if (video.startsWith("http")) video else pageUrl)
            }
            isImage && image.isNotBlank() -> {
                headerText = alt.ifBlank { "Image" }.oneLine()
                headerSub = SiteIdentity.headerUrl(image)
            }
            else -> {
                headerText = selection.ifBlank { pageTitle }.ifBlank { "Page" }.oneLine()
                headerSub = SiteIdentity.headerUrl(pageUrl)
            }
        }

        if (link.isNotBlank()) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Open",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⧉", "Open in new tab", "In the background · no folder, single tab") {
                            openInBackgroundLooseTab(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("▤", "Open in new tab in group", currentGroupName()) {
                            openInBackgroundInGroup(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("◐", "Open in incognito tab") {
                            openInIncognitoTab(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("◉", "Preview page", "Read it here without leaving the tab") {
                            openPreview(link)
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("⊞", "Open in new window", "Its own window · only this link") {
                            openNewWindow(link)
                        }
                    )
                )
            )
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Save",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("★", "Bookmark link", "Saved in Speed dial · not twice") {
                            bookmarkLink(link, linkText.ifBlank { alt })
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
                                Ui.startSafely(this, Intent.createChooser(send, "Share link"))
                            } catch (t: Throwable) {
                                Ui.toast(this, "Nothing to share with")
                            }
                        }
                    )
                )
            )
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
                        com.omni.browser.ui.ChromeMenuSheet.Row("⌖", "Search image with Google Lens", "Find where else this picture appears") {
                            searchImageWithLens(image)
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
                        },
                        com.omni.browser.ui.ChromeMenuSheet.Row("✎", "Save to notes", "Keeps the text and this page's address") {
                            saveSelectionToNotes(selection, pageUrl)
                        }
                    )
                )
            )
        }

        // 36.0: a press on plain page text (no link, picture, video or selection) offers the page itself
        if (sections.isEmpty() && pageUrl.startsWith("http")) {
            sections.add(
                com.omni.browser.ui.ChromeMenuSheet.Section(
                    "Page",
                    listOf(
                        com.omni.browser.ui.ChromeMenuSheet.Row("⎘", "Copy title and link", "As a Markdown link · [Title](address)") {
                            copyPageAsMarkdown(pageTitle, pageUrl)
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
            headerText,
            headerSub,
            if (link.isNotBlank()) link else activeUrl(),
            sections
        )
    }

    /** Name of the group the current tab lives in, for the "in group" row. */
    private fun currentGroupName(): String {
        val group = TabsRepository.activeGroup()
        return if (group == null) "This group" else "In “${TabsRepository.labelOf(group)}”"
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
        if (longPressServedFor == touchSerial) return
        longPressServedFor = touchSerial
        val scale = try {
            view.scale.takeIf { it > 0f } ?: 1f
        } catch (t: Throwable) {
            1f
        }
        // 9.0: the touch is in view pixels and the page wants viewport CSS pixels. The
        // page scroll is NOT added: elementFromPoint already works in viewport terms
        // (adding it aimed the press at the wrong element once the page was scrolled).
        val pointX = (touchDownX / scale).toInt()
        val pointY = (touchDownY / scale).toInt()
        val script = LongPressScript.build(pointX, pointY)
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
            // 13.0: a long press on a word (no link, picture or video under the finger) selects
            // and copies it, and opens its search results in a sheet.
            val word = payload.optString("word")
            // 15.0: the word is highlighted on the page and a small menu opens at the finger:
            // Copy, Select All, Look Up.
            if (word.isNotBlank() && !payload.has("href") && !payload.has("src") && !payload.optBoolean("isImage") &&
                !payload.optBoolean("isVideo") && payload.optString("video").isBlank()
            ) {
                showWordMenu(view, word)
                return@evaluateJavascript
            }
            if (payload.length() == 0) return@evaluateJavascript
            showContextMenu(payload)
        }
    }

    /**
     * 16.0: the tiny menu for a long-pressed word. It sits just above the selection (below it when
     * there is no room above), so the word and its blue handles stay visible.
     */
    private var wordMenu: android.widget.PopupWindow? = null
    private var wordMenuWord = ""
    private var wordMenuView: WebView? = null

    /** 17.x: the most text a Look Up sends to the search engine. */
    private val lookUpMaxChars = 300

    private fun showWordMenu(view: WebView, word: String) {
        dismissWordMenu()
        wordMenuWord = word
        val box = android.widget.LinearLayout(this)
        box.orientation = android.widget.LinearLayout.HORIZONTAL
        val pad = Ui.dp(this, 6f)
        box.setPadding(pad, pad, pad, pad)
        box.background = Ui.rounded(0xEE202124.toInt(), Ui.dp(this, 10f).toFloat())
        box.addView(wordMenuItem("Copy") { copyWordSelection(view, word) })
        box.addView(wordMenuItem("Select All") {
            try {
                view.evaluateJavascript("document.execCommand('selectAll')", null)
            } catch (t: Throwable) {
                // the page is gone
            }
        })
        box.addView(wordMenuItem("Look Up") {
            lookUpSelection(view, word)
        })
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val popup = android.widget.PopupWindow(box, box.measuredWidth, box.measuredHeight, false)
        // 17.0: a tap outside does not close it; the menu lives as long as the selection does
        popup.isOutsideTouchable = false
        popup.isFocusable = false
        popup.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        popup.setOnDismissListener { if (wordMenu === popup) dismissWordMenu() }
        wordMenu = popup
        wordMenuView = view
        (view as? PinchWebView)?.selectionActive = true
        placeWordMenu(view, popup)
    }

    private fun wordMenuItem(label: String, action: () -> Unit): android.widget.TextView {
        val item = android.widget.TextView(this)
        item.text = label
        item.textSize = 14f
        item.setTextColor(android.graphics.Color.WHITE)
        val side = Ui.dp(this, 14f)
        val top = Ui.dp(this, 12f)
        item.minHeight = Ui.dp(this, 48f)
        item.gravity = android.view.Gravity.CENTER
        item.setPadding(side, top, side, top)
        item.setOnClickListener { action() }
        return item
    }

    /** 16.0: asks the page where the selection is, then moves the menu just clear of it. */
    private fun placeWordMenu(view: WebView, popup: android.widget.PopupWindow) {
        val scale = try {
            view.scale.takeIf { it > 0f } ?: 1f
        } catch (t: Throwable) {
            1f
        }
        view.evaluateJavascript(WORD_RECT_SCRIPT) { result ->
            if (wordMenu !== popup) return@evaluateJavascript
            val rect = decodeJsPayload(result)
            if (!rect.has("l")) {
                dismissWordMenu()
                return@evaluateJavascript
            }
            val left = rect.optDouble("l") * scale
            val top = rect.optDouble("t") * scale
            val right = rect.optDouble("r") * scale
            val bottom = rect.optDouble("b") * scale
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            val width = popup.contentView.measuredWidth
            val height = popup.contentView.measuredHeight
            val gap = Ui.dp(this, 24f)
            val screen = resources.displayMetrics.widthPixels
            val x = (loc[0] + (left + right) / 2 - width / 2).toInt()
                .coerceIn(0, (screen - width).coerceAtLeast(0))
            val above = loc[1] + top - height - gap
            val edge = Ui.dp(this, 4f)
            val screenHeight = resources.displayMetrics.heightPixels
            val wanted = if (above >= edge) above.toInt() else (loc[1] + bottom + gap).toInt()
            val y = wanted.coerceIn(edge, (screenHeight - height - edge).coerceAtLeast(edge))
            if (popup.isShowing) {
                popup.update(x, y, width, height)
            } else {
                popup.showAtLocation(view, android.view.Gravity.TOP or android.view.Gravity.START, x, y)
            }
        }
    }

    /** 17.0: the system's long-press time, a little later, so the word is already selected by the WebView. */
    private fun longPressDelayMs(): Long =
        android.view.ViewConfiguration.getLongPressTimeout().toLong() + 60L

    /** 17.0: the system's touch slop: the finger may wobble this far before a press counts as a scroll. */
    private fun touchSlopPx(): Int =
        android.view.ViewConfiguration.get(this).scaledTouchSlop

    /** 16.0: after a touch the menu follows the selection, so moved handles do not leave it behind. */
    private fun refreshWordMenu(view: WebView) {
        val popup = wordMenu ?: return
        placeWordMenu(view, popup)
    }

    private fun dismissWordMenu() {
        val popup = wordMenu
        val owner = wordMenuView
        wordMenu = null
        wordMenuView = null
        (owner as? PinchWebView)?.selectionActive = false
        try {
            popup?.dismiss()
        } catch (t: Throwable) {
            // already gone
        }
    }

    /** 17.x: looks up the whole selection (a word or a sentence), not only the word under the finger. */
    private fun lookUpSelection(view: WebView, word: String) {
        view.evaluateJavascript("(window.getSelection && String(window.getSelection())) || ''") { raw ->
            val picked = decodeJsPayloadString(raw).trim().take(lookUpMaxChars).ifBlank { word }
            dismissWordMenu()
            lookUpWord(picked)
        }
    }

    private fun copyWordSelection(view: WebView, word: String) {
        view.evaluateJavascript("(window.getSelection && String(window.getSelection())) || ''") { raw ->
            val picked = decodeJsPayloadString(raw).ifBlank { word }
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("word", picked))
            Ui.toast(this, "Copied “$picked”")
        }
        dismissWordMenu()
    }

    /** 16.0: reads the selection rectangle in CSS pixels; empty when nothing is selected. */
    private val WORD_RECT_SCRIPT = """
(function () {
  try {
    var s = window.getSelection();
    if (!s || s.rangeCount === 0 || !String(s).trim()) { return '{}'; }
    var r = s.getRangeAt(0).getBoundingClientRect();
    return JSON.stringify({ l: r.left, t: r.top, r: r.right, b: r.bottom });
  } catch (e) { return '{}'; }
})()
"""

    private fun decodeJsPayloadString(result: String?): String {
        if (result.isNullOrBlank() || result == "null") return ""
        return try {
            JSONTokener(result).nextValue() as? String ?: ""
        } catch (t: Throwable) {
            ""
        }
    }

    /** 13.0: opens the word's search results in a draggable sheet. Copying is in the menu. */
    private fun lookUpWord(word: String) {
        wordLookup?.close()
        val sheet = com.omni.browser.ui.WordLookupSheet(
            this,
            word,
            SettingsRepository.searchEngine()
        ) { target -> openUrlInNewTab(target) }
        wordLookup = sheet
        sheet.show()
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

    // ------------------------------------------------- 7.0 tab rescue & popups

    /**
     * Refuses a main-frame navigation to an ad destination and leaves the tab
     * exactly where it was, instead of turning it into an ad page.
     */
    private fun blockAdNavigation(view: WebView, target: String) {
        val tabId = view.tag as? String
        // a popup that goes straight to an ad is closed where it stands: the tab
        // you were reading is never switched away from, and no empty tab is left
        if (tabId != null && (popupPending.contains(tabId) || popupOwner.containsKey(tabId))) {
            popupPending.remove(tabId)
            popupOwner.remove(tabId)
            popupBornAt.remove(tabId)
            mainHandler.post { discardPopupTab(tabId) }
            Ui.toast(this, "Closed an ad popup")
            return
        }
        val safe = if (tabId != null) lastSafeUrl[tabId] else null
        val current = view.url ?: ""
        val tabIsBlank = current.isBlank() || current.startsWith("about:") ||
            current == BLANK_PAGE
        if (!tabIsBlank) {
            // the page the reader is on is still loaded: just refuse the new one
            Ui.toast(this, "Blocked an ad page: " + Ui.hostOf(target))
            return
        }
        // the tab was already emptied by the ad — put the last good page back
        if (safe != null && safe != target) {
            try {
                view.stopLoading()
                view.loadUrl(safe)
            } catch (t: Throwable) {
                // ignore
            }
            Ui.toast(this, "Blocked an ad and kept your page")
            return
        }
        try {
            view.stopLoading()
            goHistory(view, -1)
        } catch (t: Throwable) {
            // ignore
        }
        Ui.toast(this, "Blocked an ad page: " + Ui.hostOf(target))
    }

    /**
     * 7.0: kills the duplicate-tab trick.
     *
     * A popunder calls `window.open(location.href)` (or an ad frame re-opens the
     * current chapter). That creates a real second tab with exactly the same URL
     * you are already reading — the "another tab appeared" bug. A popup tab whose
     * very first navigation repeats the page (or any other open tab) is closed
     * again instead of being loaded.
     */
    private fun isDuplicatePopup(view: WebView, target: String): Boolean {
        if (!target.startsWith("http")) return false
        val tabId = view.tag as? String ?: return false
        val owner = popupOwner[tabId] ?: return false
        val born = popupBornAt[tabId] ?: 0L
        if (System.currentTimeMillis() - born > 8000L) return false
        // the very page the popup came from already has a tab — use it instead of
        // opening a second copy of it (the wtr-lab "another identical tab" bug)
        val existing = TabsRepository.tabs.firstOrNull { it.id != tabId && sameDocument(it.url, target) }
        if (existing == null) return false
        popupOwner.remove(tabId)
        popupBornAt.remove(tabId)
        mainHandler.post {
            discardPopupTab(tabId)
            TabsRepository.tab(existing.id)?.let { showTab(it.id) }
        }
        return true
    }

    /**
     * 9.0: a popup that goes to another page of the site it was opened from is loaded
     * into the reader's own tab, and the popup tab is closed. A popup to another site
     * keeps the new-tab behaviour.
     */
    private fun isSameSitePopup(view: WebView, target: String): Boolean {
        if (!target.startsWith("http")) return false
        val popupId = view.tag as? String ?: return false
        val ownerId = popupOwner[popupId] ?: return false
        val born = popupBornAt[popupId] ?: 0L
        if (System.currentTimeMillis() - born > 8000L) return false
        val owner = TabsRepository.tab(ownerId) ?: return false
        // the live address first: the stored one lags until the owner finishes loading
        val ownerUrl = webViews[ownerId]?.url?.takeIf { it.startsWith("http") } ?: owner.url
        if (!SiteIdentity.sameSite(ownerUrl, target)) return false
        popupOwner.remove(popupId)
        popupBornAt.remove(popupId)
        mainHandler.post {
            discardPopupTab(popupId)
            if (TabsRepository.tab(ownerId) != null) {
                TabsRepository.selectTab(ownerId)
                showTab(ownerId)
                webViews[ownerId]?.loadUrl(target)
            }
        }
        return true
    }

    /** Closes a tab that was opened by an ad, without touching the reader's tabs. */
    private fun discardPopupTab(tabId: String) {
        val view = webViews.remove(tabId)
        if (view != null) {
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.stopLoading()
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
        }
        Thumbnails.drop(tabId)
        popupPending.remove(tabId)
        popupOwner.remove(tabId)
        popupBornAt.remove(tabId)
        lastSafeUrl.remove(tabId)
        TabsRepository.closeTab(tabId)
        if (TabsRepository.activeTabId == tabId || TabsRepository.activeTab() == null) {
            val fallback = TabsRepository.activeTabId
                .takeIf { it.isNotBlank() && it != tabId && TabsRepository.tab(it) != null }
                ?: TabsRepository.tabs.firstOrNull()?.id
            if (fallback != null) showTab(fallback)
        }
        ChangeBus.tabsChanged()
        updateChrome()
    }

    /** Compares two URLs ignoring the fragment and a trailing slash. */
    private fun sameDocument(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val left = a.substringBefore('#').trimEnd('/')
        val right = b.substringBefore('#').trimEnd('/')
        return left.equals(right, true)
    }

    // ------------------------------------------- 7.0 pinned tabs keep working

    /**
     * Keeps a pinned tab's page alive: the WebView stays attached and visible (it
     * is drawn behind the active tab), and the page is told it is visible so its
     * timers, sockets and requestAnimationFrame loops keep advancing.
     */
    private fun keepAlivePinned() {
        TabsRepository.pinnedTabs().forEach { tab ->
            val view = webViews[tab.id] ?: return@forEach
            try {
                view.evaluateJavascript(KeepAliveScript.reapplyScript(), null)
            } catch (t: Throwable) {
                // the tab was destroyed meanwhile
            }
        }
    }

    private val keepAliveTick = object : Runnable {
        override fun run() {
            keepAlivePinned()
            mainHandler.postDelayed(this, 20_000L)
        }
    }

    private fun startKeepAlive() {
        mainHandler.removeCallbacks(keepAliveTick)
        mainHandler.postDelayed(keepAliveTick, 20_000L)
    }

    /** Loads the pages of pinned tabs so they are running from the start. */
    private fun restorePinnedTabs() {
        TabsRepository.pinnedTabs().forEach { tab ->
            if (webViews.containsKey(tab.id)) return@forEach
            if (SearchEngine.isStartPage(tab.url) || !tab.url.startsWith("http")) return@forEach
            try {
                val view = createTabWebView(tab, loadNow = true)
                webViews[tab.id] = view
                webContainer.addView(view)
                view.visibility = View.VISIBLE
            } catch (t: Throwable) {
                android.util.Log.e("OmniPins", "could not restore pinned tab", t)
            }
        }
        // the active tab must stay on top after the pinned ones were restored
        applyLayerOrder(TabsRepository.activeTabId)
    }

    private fun handleLongPress(view: WebView): Boolean {
        // 9.0: one path builds the menu. A long press on a link, a picture or a video asks
        // the page what is under the finger (longPressAt), so the header and the rows
        // always describe the same element.
        val type = view.hitTestResult?.type ?: return false
        return when (type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE,
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
            WebView.HitTestResult.IMAGE_TYPE -> {
                longPressAt(view)
                true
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
