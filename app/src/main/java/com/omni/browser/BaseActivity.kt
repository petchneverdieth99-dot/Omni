package com.omni.browser

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.Store
import com.omni.browser.util.ThemeManager

/** Every screen inherits from here so the chosen accent theme is applied first. */
open class BaseActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        Store.init(this)
        SettingsRepository.load()
        setTheme(ThemeManager.accent().styleRes)
        super.onCreate(savedInstanceState)
    }
}
