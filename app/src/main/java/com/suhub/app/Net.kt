package com.suhub.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Network check for the Wi-Fi-only download setting. */
object Net {
    fun isWifi(context: Context): Boolean = try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            true
        } else {
            val network = cm.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
        }
    } catch (_: Throwable) {
        true
    }
}
