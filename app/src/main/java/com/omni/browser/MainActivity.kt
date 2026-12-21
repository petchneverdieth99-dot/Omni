package com.omni.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.JsPromptResult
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
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.omni.browser.browser.Blocker
import com.omni.browser.browser.ExtensionsRepository
import com.omni.browser.browser.PickerScript
import com.omni.browser.browser.RuleScript
import com.omni.browser.browser.StartPage
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.BackupManager
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.SiteRule
import com.omni.browser.data.Store
import com.omni.browser.data.TabsRepository
import com.omni.browser.databinding.ActivityMainBinding
import com.omni.browser.databinding.SheetElementBinding
import com.omni.browser.ui.BookmarksActivity
import com.omni.browser.ui.ExtensionsActivity
import com.omni.browser.ui.FiltersActivity
import com.omni.browser.ui.RuleEditorActivity
import com.omni.browser.ui.RulesActivity
import com.omni.browser.ui.SettingsActivity
import com.omni.browser.ui.TabsActivity
import com.omni.browser.util.Ui
import org.json.JSONObject
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PREVIEW_RULE = "preview_rule"
        const val EXTRA_ARM_PICK = "arm_pick"
        private const val REQUEST_STORAGE_PERMISSION = 4401
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/125.0.0.0 Safari/537.36"

        private data class StableHint(val label: String, val matchType: String, val value: String)
    }

    private lateinit var binding: ActivityMainBinding

    private val webViews = HashMap<String, WebView>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var desktopMode = false
    private var pickArmed = false
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingDownloadUrl: String? = null
    private var pendingHighlightRuleId: String? = null
    private var seenRulesVersion = ChangeBus.rulesVersion
    private var seenFiltersVersion = ChangeBus.filtersVersion
    private var seenExtensionsVersion = ChangeBus.extensionsVersion
    private var displayedTabId: String? = null

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = pendingFileCallback
            pendingFileCallback = null
            if (callback != null) {
                val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
                callback.onReceiveValue(uris)
            }
        }

    // ------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        SettingsRepository.load()
        TabsRepository.load()
        RulesRepository.load()
        BookmarksRepository.load()
        ExtensionsRepository.load()
        Blocker.load(this)
        Blocker.enabled = SettingsRepository.adBlockEnabled
        Blocker.cosmeticEnabled = SettingsRepository.cosmeticFilterEnabled
        desktopMode = SettingsRepository.desktopMode

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        setupUi()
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
            currentWebView()?.let { view ->
                if (desktopMode) view.settings.userAgentString = DESKTOP_UA else view.settings.userAgentString = null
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
        TabsRepository.save()
        BackupManager.maybeAutoBackup(this)
    }

    override fun onDestroy() {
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

    // ------------------------------------------------------------------- ui

    private fun setupUi() {
        binding.urlInput.setOnEditorActionListener { _, _, _ ->
            navigateToInput()
            true
        }
        binding.btnReload.setOnClickListener { currentWebView()?.let { if (it.canGoBack() || it.url != null) it.reload() } }
        binding.btnBack.setOnClickListener {
            currentWebView()?.let { if (it.canGoBack()) it.goBack() else Ui.toast(this, "No page to go back to") }
        }
        binding.btnForward.setOnClickListener {
            currentWebView()?.let { if (it.canGoForward()) it.goForward() else Ui.toast(this, "No page to go forward to") }
        }
        binding.btnHome.setOnClickListener { openHomeTab() }
        binding.btnTabs.setOnClickListener { startActivity(Intent(this, TabsActivity::class.java)) }
        binding.btnBookmarks.setOnClickListener { startActivity(Intent(this, BookmarksActivity::class.java)) }
        binding.btnRules.setOnClickListener { startActivity(Intent(this, RulesActivity::class.java)) }
        binding.btnPick.setOnClickListener { armPicker() }
        binding.btnMore.setOnClickListener { showOverflowMenu() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.urlInput.hasFocus()) {
                    binding.urlInput.clearFocus()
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

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return handleAction(item.itemId) || super.onOptionsItemSelected(item)
    }

    private fun showOverflowMenu() {
        val popup = androidx.appcompat.widget.PopupMenu(this, binding.btnMore)
        popup.menuInflater.inflate(R.menu.main, popup.menu)
        popup.setOnMenuItemClickListener { item -> handleAction(item.itemId) }
        popup.show()
    }

    private fun handleAction(id: Int): Boolean {
        when (id) {
            R.id.action_new_tab -> openNewTab(SettingsRepository.startUrl())
            R.id.action_new_group -> promptNewGroup()
            R.id.action_tabs -> startActivity(Intent(this, TabsActivity::class.java))
            R.id.action_bookmarks -> startActivity(Intent(this, BookmarksActivity::class.java))
            R.id.action_rules -> startActivity(Intent(this, RulesActivity::class.java))
            R.id.action_pick -> armPicker()
            R.id.action_extensions -> startActivity(Intent(this, ExtensionsActivity::class.java))
            R.id.action_filters -> startActivity(Intent(this, FiltersActivity::class.java))
            R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
            R.id.action_desktop -> toggleDesktopMode()
            R.id.action_close_tab -> closeCurrentTab()
            R.id.action_copy_url -> copyCurrentUrl()
            R.id.action_bookmark_page -> toggleBookmarkForCurrentPage()
            R.id.action_reload -> currentWebView()?.reload()
            else -> return false
        }
        return true
    }

    private fun updateChrome() {
        val tab = TabsRepository.activeTab()
        if (!binding.urlInput.hasFocus()) {
            val url = tab?.url ?: ""
            binding.urlInput.setText(if (url == SearchEngine.START_PAGE || url.startsWith("about:")) "" else url)
        }
        val view = currentWebView()
        binding.btnBack.isEnabled = view?.canGoBack() == true
        binding.btnForward.isEnabled = view?.canGoForward() == true
        binding.tabBadge.text = TabsRepository.tabCount().toString()
        supportActionBar?.title = "Omni"
        supportActionBar?.subtitle = TabsRepository.activeGroup()?.name ?: "No group"
    }

    // --------------------------------------------------------------- session

    private fun openSession() {
        val group = TabsRepository.ensureDefaultGroup()
        if (TabsRepository.tabs.isEmpty()) {
            val tab = TabsRepository.addTab(group.id, SettingsRepository.startUrl(), "New tab")
            TabsRepository.selectTab(tab.id)
        }
        val active = TabsRepository.activeTab() ?: TabsRepository.tabs.first()
        showTab(active.id)
    }

    private fun openNewTab(url: String): String {
        val groupId = TabsRepository.activeGroupId.ifBlank {
            TabsRepository.ensureDefaultGroup().id
        }
        val tab = TabsRepository.addTab(groupId, url, "New tab")
        TabsRepository.selectTab(tab.id)
        showTab(tab.id)
        return tab.id
    }

    private fun openUrlInNewTab(url: String) {
        val active = TabsRepository.activeTab()
        if (TabsRepository.tabs.size == 1 && active != null && active.url == SearchEngine.START_PAGE) {
            TabsRepository.updateTab(active.id, url = url, touch = true)
            val view = webViews[active.id]
            if (view != null) {
                view.loadUrl(url)
                showTab(active.id)
                return
            }
        }
        openNewTab(url)
    }

    private fun openHomeTab() {
        openNewTab(SearchEngine.START_PAGE)
    }

    private fun promptNewGroup() {
        Ui.input(this, "New tab group", "", "Group name") { name ->
            val group = TabsRepository.createGroup(name, Ui.GROUP_COLORS[0])
            val tab = TabsRepository.addTab(group.id, SettingsRepository.startUrl(), "New tab")
            TabsRepository.selectTab(tab.id)
            showTab(tab.id)
            Ui.toast(this, "Group “${group.name}” created")
        }
    }

    private fun currentWebView(): WebView? = webViews[TabsRepository.activeTabId]

    private fun showTab(tabId: String) {
        val tab = TabsRepository.tab(tabId) ?: return
        if (!TabsRepository.selectTab(tabId)) return
        val view = webViews[tabId] ?: createTabWebView(tab, loadNow = true).also { webViews[tabId] = it }
        binding.webContainer.removeAllViews()
        (view.parent as? ViewGroup)?.removeView(view)
        binding.webContainer.addView(view)
        view.requestFocus()
        pickArmed = false
        displayedTabId = tabId
        updateChrome()
    }

    private fun closeCurrentTab() {
        val tabId = TabsRepository.activeTabId
        if (tabId.isEmpty()) return
        val error = TabsRepository.closeTab(tabId)
        if (error != null) {
            Ui.toast(this, error)
            return
        }
        webViews.remove(tabId)?.let { view ->
            binding.webContainer.removeView(view)
            try {
                view.stopLoading()
                view.destroy()
            } catch (t: Throwable) {
                // ignore
            }
        }
        if (TabsRepository.tabs.isEmpty()) {
            val group = TabsRepository.ensureDefaultGroup()
            val tab = TabsRepository.addTab(group.id, SettingsRepository.startUrl(), "New tab")
            TabsRepository.selectTab(tab.id)
        }
        showTab(TabsRepository.activeTabId)
    }

    // --------------------------------------------------------------- webview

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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            if (desktopMode) userAgentString = DESKTOP_UA
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, SettingsRepository.thirdPartyCookies)

        view.webViewClient = omniWebViewClient
        view.webChromeClient = omniChromeClient
        view.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            startDownload(url, userAgent, contentDisposition, mimeType)
        }
        view.setOnLongClickListener { handleLongPress(view) }
        attachBridge(view)
        if (loadNow) loadInto(view, tab.url)
        return view
    }

    private fun loadInto(view: WebView, url: String) {
        if (url.isBlank() || url == SearchEngine.START_PAGE) {
            view.loadDataWithBaseURL(
                null,
                StartPage.html(
                    SettingsRepository.searchEngine(),
                    BookmarksRepository.bookmarks,
                    TabsRepository.tabCount(),
                    RulesRepository.rules.size
                ),
                "text/html",
                "utf-8",
                null
            )
        } else {
            view.loadUrl(url)
        }
    }

    private val omniWebViewClient = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            return openExternallyIfNeeded(request.url.toString())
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
            val tabId = view.tag as? String ?: return
            pickArmed = false
            val clean = normalizeUrl(url)
            TabsRepository.updateTab(tabId, url = clean, touch = true)
            if (TabsRepository.activeTabId == tabId) {
                binding.progress.visibility = View.VISIBLE
                binding.progress.progress = 0
                if (!binding.urlInput.hasFocus()) {
                    binding.urlInput.setText(if (clean == SearchEngine.START_PAGE) "" else clean)
                }
            }
            injectForPage(view, clean, "start")
        }

        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            val tabId = view.tag as? String ?: return
            val clean = normalizeUrl(url)
            TabsRepository.updateTab(tabId, url = clean)
            injectForPage(view, clean, "end")
            if (TabsRepository.activeTabId == tabId) {
                binding.progress.visibility = View.GONE
                updateChrome()
                maybeHighlight(view)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            val tabId = view.tag as? String ?: return
            if (!url.startsWith("about:")) {
                TabsRepository.updateTab(tabId, url = url, touch = false)
            }
            if (TabsRepository.activeTabId == tabId) {
                if (!binding.urlInput.hasFocus()) {
                    binding.urlInput.setText(if (url.startsWith("about:")) "" else url)
                }
                binding.btnBack.isEnabled = view.canGoBack()
                binding.btnForward.isEnabled = view.canGoForward()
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
                .setMessage("The certificate for ${error.url} is not trusted (error ${error.primaryError}). Continue only if you trust this network.")
                .setNegativeButton("Cancel") { _, _ -> handler.cancel() }
                .setPositiveButton("Continue anyway") { _, _ -> handler.proceed() }
                .show()
        }
    }

    private val omniChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (view.tag != TabsRepository.activeTabId) return
            binding.progress.progress = newProgress
            binding.progress.visibility =
                if (newProgress in 1..99) View.VISIBLE else View.GONE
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
            request.deny()
            Ui.toast(this@MainActivity, "Camera and microphone access is blocked in Omni 0.1")
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message
        ): Boolean {
            val groupId = TabsRepository.activeGroupId.ifBlank {
                TabsRepository.ensureDefaultGroup().id
            }
            val tab = TabsRepository.addTab(groupId, "about:blank", "New tab")
            val popupView = createTabWebView(tab, loadNow = false)
            webViews[tab.id] = popupView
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
            val input = android.widget.EditText(this@MainActivity)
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

    // ---------------------------------------------------------- navigation

    private fun hideKeyboard() {
        try {
            val manager = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            manager.hideSoftInputFromWindow(binding.urlInput.windowToken, 0)
        } catch (t: Throwable) {
            // ignore
        }
    }

    private fun navigateToInput() {
        val input = binding.urlInput.text.toString().trim()
        if (input.isEmpty()) return
        binding.urlInput.clearFocus()
        hideKeyboard()
        val view = currentWebView() ?: return
        val url = toUrl(input)
        if (url == SearchEngine.START_PAGE) {
            binding.urlInput.setText("")
            loadInto(view, url)
        } else {
            binding.urlInput.setText(url)
            view.loadUrl(url)
        }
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

    private fun toggleDesktopMode() {
        desktopMode = !desktopMode
        SettingsRepository.desktopMode = desktopMode
        SettingsRepository.save()
        val view = currentWebView() ?: return
        view.settings.userAgentString = if (desktopMode) DESKTOP_UA else null
        view.reload()
        Ui.toast(this, if (desktopMode) "Desktop site requested" else "Mobile site requested")
    }

    private fun toggleBookmarkForCurrentPage() {
        val tab = TabsRepository.activeTab() ?: return
        val url = tab.url
        if (url.isBlank() || url == SearchEngine.START_PAGE || !url.startsWith("http")) {
            Ui.toast(this, "Open a website first")
            return
        }
        if (BookmarksRepository.isBookmarked(url)) {
            BookmarksRepository.deleteByUrl(url)
            Ui.toast(this, "Bookmark removed")
        } else {
            BookmarksRepository.add(url, tab.title)
            Ui.toast(this, "Bookmarked")
        }
        ChangeBus.bookmarksChanged()
    }

    private fun copyCurrentUrl() {
        val url = TabsRepository.activeTab()?.url ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
        Ui.toast(this, "Link copied")
    }

    // -------------------------------------------------------------- blocking

    private fun injectForPage(view: WebView, url: String, phase: String) {
        if (!url.startsWith("http")) return
        if (phase == "start") {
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

    // ---------------------------------------------------------------- picker

    private fun armPicker() {
        val view = currentWebView() ?: return
        val url = view.url ?: ""
        if (!url.startsWith("http")) {
            Ui.toast(this, "Open a website first, then pick an element")
            return
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            Ui.toast(this, "Element picker needs Android System WebView 88 or newer")
            return
        }
        pickArmed = true
        view.evaluateJavascript(PickerScript.build()) { result ->
            if (result != "true") {
                pickArmed = false
                Ui.toast(this, "The picker could not start on this page")
            }
        }
        Ui.toast(this, "Tap the element you want to change")
    }

    private fun attachBridge(view: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        try {
            val listener = WebViewCompat.WebMessageListener { webView, message, sourceOrigin, _, replyProxy ->
                onBridgeMessage(webView, message.data ?: "", sourceOrigin, replyProxy)
            }
            WebViewCompat.addWebMessageListener(view, "OmniBridge", setOf("*"), listener)
        } catch (t: Throwable) {
            // Older WebView builds: extensions and picker stay disabled safely.
        }
    }

    private fun onBridgeMessage(
        view: WebView,
        raw: String,
        origin: Uri,
        replyProxy: JavaScriptReplyProxy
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
            "pick" -> {
                if (!pickArmed) return
                pickArmed = false
                val payload = json.optJSONObject("payload") ?: return
                mainHandler.post { showElementSheet(payload) }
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

    private fun showElementSheet(payload: JSONObject) {
        val host = payload.optString("host")
        if (host.isEmpty()) {
            Ui.toast(this, "Could not read that element")
            return
        }
        val sheet = SheetElementBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(this)
        dialog.setContentView(sheet.root)

        val tag = payload.optString("tag")
        val id = payload.optString("id")
        sheet.elementTitle.text = if (id.isNotEmpty()) "<$tag>  #$id" else "<$tag>"
        sheet.elementSubtitle.text =
            "${payload.optString("selector")}\n${payload.optInt("width")} × ${payload.optInt("height")} px · $host"
        val text = payload.optString("text")
        sheet.elementText.text = text.ifBlank { "(no readable text)" }

        val hint = stableHint(payload)
        if (hint != null) {
            sheet.switchStable.visibility = View.VISIBLE
            sheet.switchStable.text = "Use stable id · ${hint.label} = ${hint.value}"
            sheet.switchStable.isChecked = true
        } else {
            sheet.switchStable.visibility = View.GONE
        }

        sheet.btnHide.setOnClickListener {
            dialog.dismiss()
            quickRule(payload, sheet.switchStable.isChecked, hide = true)
        }
        sheet.btnRemove.setOnClickListener {
            dialog.dismiss()
            quickRule(payload, sheet.switchStable.isChecked, remove = true)
        }
        sheet.btnCustomize.setOnClickListener {
            dialog.dismiss()
            openRuleEditor(payload, sheet.switchStable.isChecked)
        }
        sheet.btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun stableHint(payload: JSONObject): StableHint? {
        val youtube = payload.optString("youtubeVideo")
        if (youtube.isNotEmpty()) return StableHint("YouTube video", SiteRule.MATCH_YOUTUBE_VIDEO, youtube)
        val danbooru = payload.optString("danbooruPost")
        if (danbooru.isNotEmpty()) return StableHint("Danbooru post", SiteRule.MATCH_DANBOORU_POST, danbooru)
        val reddit = payload.optString("redditPost")
        if (reddit.isNotEmpty()) return StableHint("Reddit post", SiteRule.MATCH_REDDIT_POST, reddit)
        val wtr = payload.optString("wtrlabItem")
        if (wtr.isNotEmpty()) return StableHint("WTR-Lab item", SiteRule.MATCH_WTRLAB_ITEM, wtr)
        return null
    }

    private fun labelFor(payload: JSONObject, verb: String): String {
        val text = payload.optString("text").replace('\n', ' ').trim()
        val tag = payload.optString("tag")
        return if (text.isNotEmpty()) {
            "$verb: ${text.take(40)}"
        } else {
            "$verb <$tag>"
        }
    }

    private fun buildRule(payload: JSONObject, useStable: Boolean, verb: String): SiteRule {
        val hint = if (useStable) stableHint(payload) else null
        return SiteRule(
            site = payload.optString("host"),
            label = labelFor(payload, verb),
            matchType = hint?.matchType ?: SiteRule.MATCH_CSS,
            targetId = hint?.value ?: "",
            selector = if (hint != null) "" else payload.optString("selector"),
            sourceUrl = payload.optString("pageUrl"),
            createdAt = System.currentTimeMillis()
        )
    }

    private fun quickRule(payload: JSONObject, useStable: Boolean, hide: Boolean = false, remove: Boolean = false) {
        val rule = buildRule(payload, useStable, if (hide) "Hide" else "Remove")
        rule.hide = hide
        rule.remove = remove
        val saved = RulesRepository.upsert(rule)
        ChangeBus.rulesChanged()
        applyRulesNow()
        Ui.toast(this, "Rule saved for ${saved.site}. Undo or edit it in Element rules.")
    }

    private fun openRuleEditor(payload: JSONObject, useStable: Boolean) {
        val rule = buildRule(payload, useStable, "Customize")
        val intent = Intent(this, RuleEditorActivity::class.java)
        intent.putExtra(RuleEditorActivity.EXTRA_PREFILL, rule.toJson().toString())
        intent.putExtra(RuleEditorActivity.EXTRA_IS_NEW, true)
        startActivity(intent)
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

    // -------------------------------------------------------------- download

    private fun startDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            Ui.toast(this, "This page generated the file in memory — long-press the link to open it first")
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
            manager.enqueue(request)
            Ui.toast(this, "Download started: $fileName")
        } catch (t: Throwable) {
            Ui.toast(this, "Download failed: ${t.message}")
        }
    }

    // ------------------------------------------------------------ long press

    private fun handleLongPress(view: WebView): Boolean {
        val result = view.hitTestResult ?: return false
        val extra = result.extra
        return when (result.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE,
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                if (extra.isNullOrBlank()) false else {
                    showLinkMenu(extra)
                    true
                }
            }
            else -> false
        }
    }

    private fun showLinkMenu(url: String) {
        val options = arrayOf("Open in new tab", "Copy link", "Open in another app")
        MaterialAlertDialogBuilder(this)
            .setTitle(Ui.shortUrl(url))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openUrlInNewTab(url)
                    1 -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("link", url))
                        Ui.toast(this, "Link copied")
                    }
                    2 -> {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (t: Throwable) {
                            Ui.toast(this, "No app can open this link")
                        }
                    }
                }
            }
            .show()
    }

    // ------------------------------------------------------------- intents

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_ARM_PICK, false)) {
            intent.removeExtra(EXTRA_ARM_PICK)
            intent.data = null
            mainHandler.postDelayed({ armPicker() }, 400)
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
