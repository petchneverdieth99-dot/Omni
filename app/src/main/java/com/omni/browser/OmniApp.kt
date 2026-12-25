package com.omni.browser

import android.app.Application
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.Store
import com.omni.browser.util.CrashLog
import com.omni.browser.util.ThemeManager

class OmniApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        SettingsRepository.load()
        CrashLog.install(this)
        CrashLog.keepMainLooperAlive(this)
        ThemeManager.applyNightMode()
        purgeExtensionLeftovers()
    }

    /**
     * The extension system is gone: its files (the unpacked extensions, their storage and
     * their index) are removed once, so no orphaned data stays on the device.
     */
    private fun purgeExtensionLeftovers() {
        try {
            val marker = Store.file("extensions_removed.flag")
            if (marker.exists()) return
            listOf("extensions", "ext_storage", "extensions_index.json").forEach { name ->
                val file = Store.file(name)
                if (file.isDirectory) Store.deleteDir(name) else Store.delete(name)
            }
            Store.write("extensions_removed.flag", "1")
        } catch (t: Throwable) {
            // leftovers are harmless; the next launch tries again
        }
    }
}
