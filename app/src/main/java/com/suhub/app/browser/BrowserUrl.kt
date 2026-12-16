package com.suhub.app.browser

import java.util.Locale

/** Pure URL handling for the browser: input normalising, tidy display and host extraction. */
object BrowserUrl {

    fun isHttp(url: String?): Boolean {
        val s = url?.trim()?.lowercase(Locale.US) ?: return false
        return s.startsWith("http://") || s.startsWith("https://")
    }

    fun hostOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        val scheme = s.indexOf("://")
        if (scheme >= 0) s = s.substring(scheme + 3) else if (s.startsWith("//")) s = s.substring(2)
        var cut = s.length
        val slash = s.indexOf('/')
        val query = s.indexOf('?')
        valhash = s.indexOf('#')