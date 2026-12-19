package com.suhub.app

import android.content.Context

/**
 * Remembers the application context once so the filename helpers can read the restrict file
 * names switch without every call passing a context along.
 */
object Restrict {
    @Volatile
    private var app: Context? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun enabled(): Boolean {
        val ctx = app ?: return false
        return AppSettings.restrictFilenames(ctx)
    }
}
