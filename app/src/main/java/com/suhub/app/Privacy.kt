package com.suhub.app

import android.content.Context
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.CookieTools
import com.suhub.app.browser.OfflineStore

/** What the private-data snapshot counted, before anything is cleared. */
data class WipeInput(
    val historyEntries: Int,
    val cookieHosts: Int,
    val cacheBytes: Long,
    val offlinePages: Int,
    val offlineBytes: Long,
    val errorLines: Int
)

/** One row of the wipe decision list: what it is, what clearing it removes, and whether it will clear. */
data class WipeItem(
    val id: String,
    val label: String,
    val detail: String,
    val clears: Boolean
)

/**
 * One-tap private data wipe: the pure decision list lives here so it can be tested, and the
 * Android half reads counts and clears the matching stores.
 */
object Privacy {
    const val ID_HISTORY = "history"
    const val ID_COOKIES = "cookies"
    const val ID_CACHE = "cache"
    const val ID_OFFLINE = "offline"
    const val ID_ERROR_LOG = "error_log"

    private fun count(n: Int, one: String, many: String): String =
        n.toString() + " " + (if (n == 1) one else many)

    /** The decision list, with everything that has something to clear first. */
    fun items(input: WipeInput): List<WipeItem> {
        val all = listOf(
            WipeItem(
                id = ID_HISTORY,
                label = "Browser history",
                detail = if (input.historyEntries <= 0) "Nothing to clear" else count(input.historyEntries, "entry", "entries"),
                clears = input.historyEntries > 0
            ),
            WipeItem(
                id = ID_COOKIES,
                label = "Cookies",
                detail = if (input.cookieHosts <= 0) "Nothing to clear" else "Cookies for " + count(input.cookieHosts, "site", "sites"),
                clears = input.cookieHosts > 0
            ),
            WipeItem(
                id = ID_CACHE,
                label = "Cache",
                detail = if (input.cacheBytes <= 0L) "Nothing to clear" else Files.human(input.cacheBytes),
                clears = input.cacheBytes > 0L
            ),
            WipeItem(
                id = ID_OFFLINE,
                label = "Saved offline pages",
                detail = if (input.offlinePages <= 0) "Nothing to clear"
                else count(input.offlinePages, "page", "pages") + " · " + Files.human(input.offlineBytes),
                clears = input.offlinePages > 0
            ),
            WipeItem(
                id = ID_ERROR_LOG,
                label = "Error log",
                detail = if (input.errorLines <= 0) "Nothing to clear" else count(input.errorLines, "line", "lines"),
                clears = input.errorLines > 0
            )
        )
        return all.filter { it.clears } + all.filterNot { it.clears }
    }

    /** Only the rows that will actually remove something, in decision order. */
    fun toClear(input: WipeInput): List<WipeItem> = items(input).filter { it.clears }

    fun totalBytes(input: WipeInput): Long = input.cacheBytes + input.offlineBytes

    fun snapshot(context: Context): WipeInput {
        val app = context.applicationContext
        val history = BrowserStore.history(app).size
        val cookieHosts = try {
            CookieTools.knownHosts(app, null).count { host -> CookieTools.header(host).isNotBlank() }
        } catch (_: Throwable) {
            0
        }
        val pages = OfflineStore.list(app)
        return WipeInput(
            historyEntries = history,
            cookieHosts = cookieHosts,
            cacheBytes = Files.cacheSize(app),
            offlinePages = pages.size,
            offlineBytes = pages.sumOf { it.size },
            errorLines = ErrorLog.read(app).size
        )
    }

    /** Clears history, cookies, cache, offline pages and the error log; returns what was there. */
    fun wipe(context: Context): WipeInput {
        val app = context.applicationContext
        val before = snapshot(app)
        try {
            BrowserStore.clearHistory(app)
        } catch (_: Throwable) {
        }
        try {
            CookieTools.clearAll()
        } catch (_: Throwable) {
        }
        try {
            Files.clearCache(app)
        } catch (_: Throwable) {
        }
        try {
            OfflineStore.clearAll(app)
        } catch (_: Throwable) {
        }
        try {
            ErrorLog.clear(app)
        } catch (_: Throwable) {
        }
        return before
    }
}
