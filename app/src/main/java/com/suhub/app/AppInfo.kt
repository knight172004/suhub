package com.suhub.app

import android.content.Context

/**
 * The app's own version, read once from the package manager so About and the ad blocker's
 * user agent always match the build instead of a hardcoded string.
 */
object AppInfo {
    @Volatile
    private var cached: String = ""

    @Volatile
    private var agent: String = "Suhub"

    fun init(context: Context) {
        versionName(context)
    }

    fun versionName(context: Context): String {
        val hit = cached
        if (hit.isNotEmpty()) return hit
        val found = try {
            val app = context.applicationContext
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            info.versionName.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (found.isNotEmpty()) {
            cached = found
            agent = "Suhub/" + found
        }
        return found
    }

    fun userAgent(): String = agent
}
