package com.suhub.app

/**
 * The Wi-Fi wait rule, free of Android types: a worker waiting for Wi-Fi resumes on the first
 * callback that reports a Wi-Fi or Ethernet link and never again for the same wait, so a second
 * callback cannot resume it twice.
 */
class WifiGate {
    private var resumed = false

    @Synchronized
    fun offer(onWifi: Boolean): Boolean {
        if (resumed || !onWifi) return false
        resumed = true
        return true
    }

    @Synchronized
    fun hasResumed(): Boolean = resumed
}

object WifiRule {
    /** True when the worker should wait for a link instead of claiming work. */
    fun shouldWait(wifiOnly: Boolean, onWifi: Boolean, queued: Int): Boolean =
        wifiOnly && !onWifi && queued > 0
}
