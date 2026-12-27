package com.omni.browser.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** 24.0: whether the phone has a network with internet, so a message can tell the two causes apart. */
object Connectivity {

    fun online(context: Context): Boolean {
        return try {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            // when the answer is unknown, the translation service decides
            true
        }
    }
}
