package com.omni.browser

import android.app.Application
import com.omni.browser.data.Store

class OmniApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}
