package com.omni.browser

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.omni.browser.data.SettingsRepository
import com.omni.browser.data.Store
import com.omni.browser.util.Scanlines
import com.omni.browser.util.ThemeManager

/** Every screen inherits from here so the chosen accent theme is applied first. */
open class BaseActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        Store.init(this)
        SettingsRepository.load()
        setTheme(ThemeManager.accent().styleRes)
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        syncScanlines()
    }

    /**
     * 25.0: the scanlines of the cyberpunk theme sit over every screen while the theme is on, and
     * are taken away when it is off. They are added after the screen is built, so every activity
     * gets them the same way.
     */
    private fun syncScanlines() {
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val existing = content.findViewWithTag<View>(SCANLINE_TAG)
        if (ThemeManager.cyberpunk()) {
            if (existing == null) {
                content.addView(
                    Scanlines(this).apply { tag = SCANLINE_TAG },
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
            }
        } else if (existing != null) {
            content.removeView(existing)
        }
    }

    private companion object {
        const val SCANLINE_TAG = "omni-scanlines"
    }
}
