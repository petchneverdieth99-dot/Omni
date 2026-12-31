package com.omni.browser.ui

import com.omni.browser.BaseActivity
import com.omni.browser.BuildConfig
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.omni.browser.MainActivity
import com.omni.browser.browser.Blocker
import com.omni.browser.data.BackupManager
import com.omni.browser.data.BookmarksRepository
import com.omni.browser.data.ChangeBus
import com.omni.browser.data.RulesRepository
import com.omni.browser.data.SearchEngine
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.SignInRepository
import com.omni.browser.data.Store
import com.omni.browser.data.TabsRepository
import com.omni.browser.databinding.ActivitySettingsBinding
import com.omni.browser.util.CrashLog
import com.omni.browser.util.OfflineTranslation
import com.omni.browser.util.ThemeManager
import com.omni.browser.util.Translator
import com.omni.browser.util.Ui

class SettingsActivity : BaseActivity() {

    private lateinit var binding: ActivitySettingsBinding

    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) exportBackup(uri)
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmImport(uri)
    }

    /** 5.0: SAF tree picker, so backups land in a folder the phone can see. */
    private val backupFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (t: Throwable) {
                // some providers refuse persistence; the folder still works this session
            }
            SettingsRepository.backupFolderUri = uri.toString()
            SettingsRepository.backupFolderLabel = labelForTree(uri)
            SettingsRepository.save()
            val pushed = BackupManager.pushNewestToPickedFolder(this)
            Ui.toast(
                this,
                if (pushed) "Backups will also be written to ${SettingsRepository.backupFolderLabel}"
                else "Folder saved — the next backup will be copied there"
            )
            rebuild()
        }

    private fun labelForTree(uri: Uri): String {
        val fallback = "Picked folder"
        return try {
            val doc = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, uri)
            val name = doc?.name
            val id = uri.lastPathSegment ?: ""
            val onInternal = id.contains("primary:")
            when {
                name.isNullOrBlank() -> fallback
                onInternal -> "Internal storage/$name"
                else -> name
            }
        } catch (t: Throwable) {
            fallback
        }
    }

    private var homeImageCallback: ((Uri) -> Unit)? = null

    private val homeImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val callback = homeImageCallback
        homeImageCallback = null
        if (callback != null && uri != null) callback(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        SettingsRepository.load()
        TabsRepository.load()
        BookmarksRepository.load()
        RulesRepository.load()
        Blocker.load(this)
        rebuild()
    }

    override fun onResume() {
        super.onResume()
        rebuild()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    // -------------------------------------------------------------- sections

    private fun rebuild() {
        val content = binding.content
        content.removeAllViews()

        content.addView(header("Appearance"))
        content.addView(switchRow(
            "Cyberpunk 2077 theme",
            "Night City blacks with neon yellow, cyan and magenta",
            SettingsRepository.cyberpunkTheme
        ) { checked ->
            SettingsRepository.cyberpunkTheme = checked
            SettingsRepository.save()
            ThemeManager.applyNightMode()
            recreate()
        })
        if (!SettingsRepository.cyberpunkTheme) {
            content.addView(row(
                "Theme",
                when (SettingsRepository.themeMode) {
                    1 -> "Light"
                    2 -> "Dark"
                    else -> "Follow system"
                }
            ) {
                SettingsRepository.themeMode = (SettingsRepository.themeMode + 1) % 3
                SettingsRepository.save()
                ThemeManager.applyNightMode()
                recreate()
            })
        }
        content.addView(row("Neon accent", ThemeManager.accent().label) {
            val names = ThemeManager.ACCENTS.map { it.label }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("Accent colour")
                .setItems(names) { _, which ->
                    SettingsRepository.accentId = ThemeManager.ACCENTS[which].id
                    SettingsRepository.save()
                    recreate()
                }
                .show()
        })
        content.addView(row(
            "Homepage theme & background",
            "${SettingsRepository.homeBackgroundType} · dim ${SettingsRepository.homeBackgroundDim}%"
        ) {
            Panels.customizeHome(
                this,
                { callback ->
                    homeImageCallback = callback
                    homeImageLauncher.launch("image/*")
                },
                { },
                { recreate() }
            )
        })

        content.addView(header("Search"))
        content.addView(row("Search engine", SettingsRepository.searchEngine().label) {
            chooseSearchEngine()
        })
        content.addView(row("Home page", SettingsRepository.homepage.ifBlank { "Omni start page" }) {
            Ui.input(this, "Home page", SettingsRepository.homepage, "https://example.com or omni://start") { value ->
                SettingsRepository.homepage = value.trim()
                SettingsRepository.save()
                rebuild()
            }
        })

        content.addView(header("Browser"))
        content.addView(switchRow(
            "JavaScript",
            "Applies to pages loaded after this change",
            SettingsRepository.javascriptEnabled
        ) { checked ->
            SettingsRepository.javascriptEnabled = checked
            SettingsRepository.save()
            Ui.toast(this, if (checked) "JavaScript enabled" else "JavaScript disabled for new page loads")
        })
        content.addView(switchRow(
            "Third-party cookies",
            "Needed by some logins, blocked by others for privacy",
            SettingsRepository.thirdPartyCookies
        ) { checked ->
            SettingsRepository.thirdPartyCookies = checked
            SettingsRepository.save()
        })
        content.addView(switchRow(
            "Request desktop site",
            "Override the mobile user agent",
            SettingsRepository.desktopMode
        ) { checked ->
            SettingsRepository.desktopMode = checked
            SettingsRepository.save()
        })

        content.addView(switchRow(
            "Screen Lock Focus",
            "The page does not move on its own while you read, scroll or zoom. Your own scrolling, taps and zoom still work.",
            SettingsRepository.screenLockFocus
        ) { checked ->
            SettingsRepository.screenLockFocus = checked
            SettingsRepository.save()
        })

        content.addView(header("Safety"))
        content.addView(switchRow(
            "Block popups",
            "Popups only open when they come from a real tap",
            SettingsRepository.blockPopups
        ) { checked ->
            SettingsRepository.blockPopups = checked
            SettingsRepository.save()
        })

        content.addView(row(
            "Saved sign-ins",
            "${SignInRepository.count()} site(s) stay signed in when cookies are cleared"
        ) { Panels.signIns(this) })

        content.addView(header("Translate"))
        content.addView(row("Target language", Translator.labelFor(SettingsRepository.translateTarget)) {
            val languages = OfflineTranslation.languages()
            val codes = languages.map { it.first }.toTypedArray()
            val names = languages.map { it.second }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("Translate into")
                .setItems(names) { _, which ->
                    SettingsRepository.translateTarget = codes[which]
                    SettingsRepository.save()
                    rebuild()
                }
                .show()
        })
        content.addView(row("Translate from", Translator.sourceLabel(SettingsRepository.translateSource)) {
            val languages = listOf("" to "Auto detect") + OfflineTranslation.languages()
            MaterialAlertDialogBuilder(this)
                .setTitle("Translate from")
                .setItems(languages.map { it.second }.toTypedArray()) { _, which ->
                    SettingsRepository.translateSource = languages[which].first
                    SettingsRepository.save()
                    rebuild()
                }
                .show()
        })
        content.addView(row(
            "Offline languages",
            "Download languages to translate pages without internet"
        ) { showOfflineLanguages() })
        content.addView(switchRow(
            "Auto-translate pages",
            "Foreign pages open through the translator",
            SettingsRepository.autoTranslatePages
        ) { checked ->
            SettingsRepository.autoTranslatePages = checked
            SettingsRepository.save()
        })
        content.addView(switchRow(
            "Translate selected text",
            "Select a word or a paragraph on a page: a card shows its translation. Applies to pages opened after the change.",
            SettingsRepository.selectionTranslate
        ) { checked ->
            SettingsRepository.selectionTranslate = checked
            SettingsRepository.save()
        })
        content.addView(switchRow(
            "Bookmark bar on the homepage",
            "Show a compact bookmark row under the search box",
            SettingsRepository.bookmarkBarVisible
        ) { checked ->
            SettingsRepository.bookmarkBarVisible = checked
            SettingsRepository.save()
        })

        content.addView(header("Blocking"))
        content.addView(row(
            "Ad & tracker filters",
            "${Blocker.lists.size} list(s) · ${if (SettingsRepository.adBlockEnabled) "on" else "off"}"
        ) { startActivity(Intent(this, FiltersActivity::class.java)) })
        content.addView(row(
            "Element rules",
            "${RulesRepository.rules.size} rule(s) saved"
        ) { startActivity(Intent(this, RulesActivity::class.java)) })

        content.addView(header("Backup & restore"))
        content.addView(switchRow(
            "Automatic local backup",
            "Writes a backup every hour, keeps the newest 24",
            SettingsRepository.autoBackup
        ) { checked ->
            SettingsRepository.autoBackup = checked
            SettingsRepository.save()
        })
        content.addView(row(
            "Backup folder",
            if (SettingsRepository.backupFolderUri.isBlank()) {
                "App storage only — pick a folder the phone can see"
            } else {
                SettingsRepository.backupFolderLabel.ifBlank { "Picked folder" }
            }
        ) { backupFolderLauncher.launch(null) })
        if (SettingsRepository.backupFolderUri.isNotBlank()) {
            content.addView(button("Copy the newest backup there now") {
                val ok = BackupManager.pushNewestToPickedFolder(this)
                Ui.toast(
                    this,
                    if (ok) "Copied to ${SettingsRepository.backupFolderLabel.ifBlank { "the picked folder" }}"
                    else "Could not write there — pick the folder again"
                )
            })
            content.addView(button("Stop copying to that folder") {
                SettingsRepository.backupFolderUri = ""
                SettingsRepository.backupFolderLabel = ""
                SettingsRepository.save()
                rebuild()
                Ui.toast(this, "Backups stay in app storage")
            })
        }
        content.addView(button("Export backup to a file…") {
            createBackup.launch(BackupManager.suggestedFileName())
        })
        content.addView(button("Import backup from a file…") {
            openBackup.launch(arrayOf("application/json", "text/plain", "*/*"))
        })
        content.addView(row(
            "Create local backup now",
            "Last backup: ${Ui.whenText(SettingsRepository.lastBackupAt)}"
        ) {
            // 29.0: the snapshot is written on a background thread; the result is shown on the UI thread
            val appContext = applicationContext
            Thread {
                val file = BackupManager.createLocalBackup(appContext)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (file == null) {
                        Ui.toast(this, "Backup failed")
                    } else {
                        Ui.toast(this, "Saved ${file.name} (${file.length() / 1024} KB)")
                        rebuild()
                    }
                }
            }.start()
        })
        content.addView(row(
            "Local backups",
            "${BackupManager.localBackups().size} in app storage"
        ) { showLocalBackups() })
        content.addView(note(
            "Backups contain everything Omni keeps locally: tabs and groups, bookmarks, " +
                "saved groups, element rules, filter lists and settings. " +
                "They are plain JSON so you can inspect them with any text editor. With a " +
                "picked folder, every hourly backup is copied there too."
        ))

        content.addView(header("Local data"))
        content.addView(row("Storage used", "${Store.totalSizeBytes() / 1024} KB") { })
        content.addView(row(
            "Last crash log",
            if (CrashLog.has()) "Tap to view or copy the report" else "No crashes recorded"
        ) { showCrashLog() })
        content.addView(row("Clear cookies and cache", "Saved sign-ins are kept") {
            Ui.confirm(this, "Clear cookies and cache?", "You will be signed out of websites, except the sites in Saved sign-ins.", "Clear") {
                clearBrowsingData()
            }
        })
        content.addView(row("Reset all app data", "Keeps your backup files so you can restore") {
            Ui.confirm(
                this,
                "Reset everything?",
                "Tabs, groups, bookmarks, saved groups, element rules, filter lists and " +
                    "settings will be deleted. Local backup files are kept.",
                "Reset"
            ) { resetAllData() }
        })

        content.addView(header("About"))
        content.addView(note(
            "Omni Browser ${BuildConfig.VERSION_NAME} · package $packageName\n\n" +
                "Everything you save stays in this app's private storage on this device. " +
                "Web pages are treated as untrusted: page scripts cannot read your tabs, " +
                "bookmarks, rules or backups."
        ))
    }

    // ---------------------------------------------------------------- actions

    private fun chooseSearchEngine() {
        val engines = SearchEngine.ALL
        val labels = engines.map { it.label }.toTypedArray()
        val current = engines.indexOfFirst { it.id == SettingsRepository.searchEngineId }
        MaterialAlertDialogBuilder(this)
            .setTitle("Search engine")
            .setSingleChoiceItems(labels, current) { dialog, which ->
                SettingsRepository.searchEngineId = engines[which].id
                SettingsRepository.save()
                dialog.dismiss()
                rebuild()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun exportBackup(uri: Uri) {
        try {
            val text = BackupManager.exportToUri(this, uri)
            Ui.toast(this, "Backup written (${text.length / 1024} KB)")
            rebuild()
        } catch (t: Throwable) {
            Ui.toast(this, "Export failed: ${t.message ?: "unknown error"}")
        }
    }

    private fun confirmImport(uri: Uri) {
        Ui.confirm(
            this,
            "Restore this backup?",
            "Your current tabs, groups, bookmarks, rules and settings will be replaced by the backup content.",
            "Restore"
        ) {
            try {
                val message = BackupManager.importFromUri(this, uri)
                Ui.toast(this, message)
                rebuild()
            } catch (t: Throwable) {
                Ui.toast(this, "Restore failed: ${t.message ?: "not a valid Omni backup"}")
            }
        }
    }

    private fun showLocalBackups() {
        val files = BackupManager.localBackups()
        if (files.isEmpty()) {
            Ui.toast(this, "No local backups yet")
            return
        }
        val labels = files.map { it.name + "\n" + BackupManager.describe(it) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Local backups")
            .setItems(labels) { _, which ->
                val file = files[which]
                Ui.confirm(
                    this,
                    "Restore ${file.name}?",
                    "This replaces your current data with the backup content.",
                    "Restore"
                ) {
                    try {
                        Ui.toast(this, BackupManager.restoreLocal(this, file))
                        rebuild()
                    } catch (t: Throwable) {
                        Ui.toast(this, "Restore failed: ${t.message}")
                    }
                }
            }
            .setNeutralButton("Delete all") { _, _ ->
                Ui.confirm(this, "Delete all local backups?", "This cannot be undone.", "Delete") {
                    files.forEach { BackupManager.deleteLocal(it) }
                    rebuild()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun clearBrowsingData() {
        try {
            // 30.6: saved sign-ins keep their cookies: the latest are copied into the sign-in store,
            // the browser's cookies are cleared, and the saved ones are put back once that is done
            SignInRepository.snapshot()
            CookieManager.getInstance().removeAllCookies { _ ->
                SignInRepository.restoreMissing()
            }
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            WebViewDatabase.getInstance(this).clearFormData()
            val cacheView = WebView(this)
            cacheView.clearCache(true)
            cacheView.destroy()
            Ui.toast(this, "Cookies and cache cleared")
        } catch (t: Throwable) {
            Ui.toast(this, "Could not clear everything: ${t.message}")
        }
    }

    private fun resetAllData() {
        try {
            listOf(
                "settings.json", "tabs.json", "bookmarks.json", "rules.json",
                "history.json", "search_history.json", "closed_tabs.json", "notes.json", "downloads.json",
                "zoom.json", "site_apps.json", "uiprefs.json", "crash.log",
                "favicons", "notes", "share", "home", "lists"
            ).forEach { name ->
                val file = Store.file(name)
                if (file.isDirectory) Store.deleteDir(name) else Store.delete(name)
            }
            BackupManager.applyRestoredData(this)
            ChangeBus.rulesChanged()
            ChangeBus.filtersChanged()
            ChangeBus.bookmarksChanged()
            Ui.toast(this, "All app data reset")
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            finish()
        } catch (t: Throwable) {
            Ui.toast(this, "Reset failed: ${t.message}")
        }
    }

    private fun showCrashLog() {
        val log = CrashLog.read()
        if (log.isBlank()) {
            Ui.toast(this, "No crashes recorded")
            return
        }
        val view = android.widget.TextView(this).apply {
            text = log
            textSize = 10f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(
                Ui.dp(this@SettingsActivity, 16f), Ui.dp(this@SettingsActivity, 8f),
                Ui.dp(this@SettingsActivity, 16f), Ui.dp(this@SettingsActivity, 8f)
            )
        }
        val scroll = android.widget.ScrollView(this).apply { addView(view) }
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Last crash log")
            .setView(scroll)
            .setPositiveButton("Copy") { _, _ ->
                try {
                    val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("Omni crash log", log)
                    )
                    Ui.toast(this, "Crash log copied")
                } catch (t: Throwable) {
                    Ui.toast(this, "Could not copy the log")
                }
            }
            .setNeutralButton("Clear") { _, _ ->
                CrashLog.clear()
                Ui.toast(this, "Crash log cleared")
                rebuild()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    // ------------------------------------------------------------------ views

    private fun header(text: String): TextView {
        val view = TextView(this)
        view.text = text.uppercase()
        view.textSize = 11.5f
        view.typeface = ThemeManager.headingTypeface()
        view.setTextColor(ThemeManager.accentColor())
        try {
            view.letterSpacing = 0.18f
        } catch (t: Throwable) {
            // cosmetic only
        }
        view.setPadding(0, Ui.dp(this, 20f), 0, Ui.dp(this, 4f))
        return view
    }

    private fun note(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 12f
        view.setPadding(0, Ui.dp(this, 10f), 0, Ui.dp(this, 10f))
        return view
    }

    /**
     * 23.0: the languages kept on the phone for translating without internet. A ticked language is
     * downloaded, an unticked one is removed. A page needs its own language and the target ticked.
     */
    private fun showOfflineLanguages() {
        Ui.toast(this, "Loading languages…")
        Thread {
            val have = OfflineTranslation.downloaded()
            val all = OfflineTranslation.languages()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val state = BooleanArray(all.size) { have.contains(all[it].first) }
                val names = all.map { it.second }.toTypedArray()
                MaterialAlertDialogBuilder(this)
                    .setTitle("Offline languages")
                    .setMessage(
                        "Ticked languages stay on this phone. A page translates on the phone when its language " +
                            "and the target language are both ticked. Each download can be large, so use Wi-Fi."
                    )
                    .setMultiChoiceItems(names, state) { _, which, checked -> state[which] = checked }
                    .setPositiveButton("Apply") { _, _ ->
                        val add = all.indices.filter { state[it] && !have.contains(all[it].first) }.map { all[it].first }
                        val remove = all.indices.filter { !state[it] && have.contains(all[it].first) }.map { all[it].first }
                        if (add.isEmpty() && remove.isEmpty()) return@setPositiveButton
                        Ui.toast(this, "Updating offline languages…")
                        Thread {
                            var failed = 0
                            remove.forEach { code -> if (!OfflineTranslation.delete(code)) failed++ }
                            add.forEach { code -> if (!OfflineTranslation.download(code)) failed++ }
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                Ui.toast(
                                    this,
                                    if (failed == 0) "Offline languages updated"
                                    else "$failed language(s) could not be updated. Check the connection and try again"
                                )
                            }
                        }.start()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }.start()
    }

    private fun row(title: String, subtitle: String, onClick: () -> Unit): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, Ui.dp(this, 10f), 0, Ui.dp(this, 10f))
        row.isClickable = true
        val typed = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, typed, true)
        if (typed.resourceId != 0) row.setBackgroundResource(typed.resourceId)
        row.setOnClickListener { onClick() }

        val titleView = TextView(this)
        titleView.text = title
        titleView.textSize = 15f
        titleView.setTextColor(ThemeManager.text())
        row.addView(titleView)

        if (subtitle.isNotBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.textSize = 11f
            sub.setTextColor(ThemeManager.muted())
            row.addView(sub)
        }
        return row
    }

    private fun switchRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(0, Ui.dp(this, 8f), 0, Ui.dp(this, 4f))

        val switch = MaterialSwitch(this)
        switch.text = title
        switch.textSize = 15f
        switch.isChecked = checked
        switch.setOnCheckedChangeListener { _, value -> onChange(value) }
        row.addView(switch)

        if (subtitle.isNotBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.textSize = 11f
            sub.setTextColor(ThemeManager.muted())
            sub.setPadding(Ui.dp(this, 4f), 0, 0, 0)
            row.addView(sub)
        }
        return row
    }

    private fun button(text: String, onClick: () -> Unit): MaterialButton {
        val view = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        view.text = text
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = Ui.dp(this@SettingsActivity, 6f) }
        view.setOnClickListener { onClick() }
        return view
    }
}
