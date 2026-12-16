package com.suhub.app.browser

import android.content.Context
import android.webkit.CookieManager

/** Cookie listing and removal on top of the WebView CookieManager. */
object CookieTools {
    fun names(header: String?): List<String> {
        if (header.isNullOrBlank()) return emptyList()
        return header.split(';').mapNotNull { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) null else trimmed.substring(0, eq).trim().takeIf { it.isNotEmpty() }
        }
    }

    fun count(header: String?): Int = names(header).size

    fun header(host: String): String {
        if (host.isBlank()) return ""
        return try {
            CookieManager.getInstance().getCookie("https://$host/") ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun deleteSite(host: String): Int {
        if (host.isBlank()) return 0
        val names = names(header(host))
        if (names.isEmpty()) return 0
        val cm = CookieManager.getInstance()
        val https = "https://$host/"
        val http = "http://$host/"
        names.forEach { name ->
            val expired = "$name=; Max-Age=0; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/"
            try { cm.setCookie(https, expired) } catch (_: Throwable) {}
            try { cm.setCookie(http, expired) } catch (_: Throwable) {}
        }
        try { cm.flush() } catch (_: Throwable) {}
        return names.size
    }

    fun clearAll() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        } catch (_: Throwable) {
        }
    }

    fun knownHosts(context: Context, activeUrl: String?): List<String> {
        val set = LinkedHashSet<String>()
        val activeHost = BrowserUrl.hostOf(activeUrl)
        if (activeHost.isNotEmpty()) set.add(activeHost)
        BrowserStore.sites(context).forEach { if (it.isNotBlank()) set.add(it) }
        BrowserStore.history(context).forEach { entry ->
            val host = BrowserUrl.hostOf(entry.url)
            if (host.isNotEmpty()) set.add(host)
        }
        BrowserStore.bookmarks(context).forEach { entry ->
            val host = BrowserUrl.hostOf(entry.url)
            if (host.isNotEmpty()) set.add(host)
        }
        return set.toList()
    }
}
