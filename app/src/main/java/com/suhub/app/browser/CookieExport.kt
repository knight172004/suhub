package com.suhub.app.browser

import android.content.Context
import android.webkit.CookieManager
import java.io.File

/**
 * Exports the live WebView cookies for a page host and its parent domains into a Netscape
 * cookies.txt file in app storage, so yt-dlp can sign in with the same session the browser has.
 */
object CookieExport {

    /** Cookie headers for the target host, its parents, the page host and its parents. */
    fun headersFor(url: String, pageUrl: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val seen = HashSet<String>()
        try {
            val cm = CookieManager.getInstance()
            for (host in NetscapeCookies.hostsFor(url, pageUrl)) {
                val header = cm.getCookie("https://" + host + "/").orEmpty()
                if (header.isNotBlank() && seen.add(host)) out.add(host to header)
            }
            val exact = listOf(BrowserUrl.hostOf(url) to url, BrowserUrl.hostOf(pageUrl) to pageUrl)
            for ((host, link) in exact) {
                if (host.isEmpty() || !BrowserUrl.isHttp(link)) continue
                val header = cm.getCookie(link).orEmpty()
                if (header.isNotBlank() && seen.add(host + "|" + BrowserUrl.pageKey(link))) out.add(host to header)
            }
        } catch (_: Throwable) {
        }
        return out
    }

    /** Writes the jar into app storage under [name] and returns its path, or "" when there are no cookies. */
    fun writeJar(app: Context, name: String, url: String, pageUrl: String): String {
        val body = NetscapeCookies.build(headersFor(url, pageUrl))
        if (body.isBlank()) return ""
        return try {
            val dir = File(app.filesDir, "cookies")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, name)
            file.writeText(body)
            file.absolutePath
        } catch (_: Throwable) {
            ""
        }
    }

    fun clearJar(app: Context, name: String) {
        try {
            File(File(app.filesDir, "cookies"), name).delete()
        } catch (_: Throwable) {
        }
    }
}
