package com.suhub.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Network checks for the Wi-Fi-only download setting. */
object Net {
    fun isWifi(context: Context): Boolean = try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            true
        } else {
            val network = cm.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            isWifiCaps(caps)
        }
    } catch (_: Throwable) {
        true
    }

    private fun isWifiCaps(caps: NetworkCapabilities?): Boolean = try {
        caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    } catch (_: Throwable) {
        false
    }

    /** True when the active network is a VPN or has no transports: a Wi-Fi-only gate must not stall on it. */
    fun isVpnOrUnknown(context: Context): Boolean = try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (cm != null && network != null) cm.getNetworkCapabilities(network) else null
        caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    } catch (_: Throwable) {
        true
    }

    /**
     * Suspends until a Wi-Fi or Ethernet link is the active network. The first callback resumes
     * the caller once and later callbacks are ignored. Returns true at once when Wi-Fi is already
     * up, and when the system has no connectivity service to watch.
     */
    suspend fun awaitWifi(context: Context): Boolean {
        val app = context.applicationContext
        val cm = try {
            app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (_: Throwable) {
            null
        } ?: return true
        if (isWifi(app)) return true
        return suspendCancellableCoroutine { cont ->
            val gate = WifiGate()
            val callback = object : ConnectivityManager.NetworkCallback() {
                private fun check(caps: NetworkCapabilities?) {
                    if (!gate.offer(isWifiCaps(caps))) return
                    try {
                        cm.unregisterNetworkCallback(this)
                    } catch (_: Throwable) {
                    }
                    if (cont.isActive) cont.resume(true)
                }

                override fun onAvailable(network: Network) {
                    try {
                        check(cm.getNetworkCapabilities(network))
                    } catch (_: Throwable) {
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    try {
                        check(networkCapabilities)
                    } catch (_: Throwable) {
                    }
                }

                override fun onLost(network: Network) {
                    try {
                        if (isVpnOrUnknown(app)) check(true)
                    } catch (_: Throwable) {
                    }
                }
            }
            try {
                cm.registerDefaultNetworkCallback(callback)
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(isWifi(app))
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (_: Throwable) {
                }
            }
        }
    }
}
