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
        ThemeManager.applyNightMode()
    }
}
