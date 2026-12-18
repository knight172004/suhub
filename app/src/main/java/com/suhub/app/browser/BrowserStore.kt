package com.suhub.app.browser

import android.content.Context
import com.suhub.app.db.BrowserRepository
import com.suhub.app.db.SuhubDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.util.Locale

data class HistoryEntry(val url: String, val title: String, val time: Long)

data class BookmarkEntry(val url: String, val title: String, val time: Long)

data class FrequentSite(val host: String, val url: String, val title: String, val count: Int)

/** History, bookmarks, visited sites and the tab session, stored as rows in the Room database. */
object BrowserStore {
    const val MAX_HISTORY = 1000
    const val MAX_TABS = TabsModel.MAX_TABS

    private fun repo(context: Context): BrowserRepository =
        BrowserRepository(SuhubDb.get(context.applicationContext))

    private fun <T> read(context: Context, fallback: T, block: suspend (BrowserRepository) -> T): T {
        return try {
            runBlocking(Dispatchers.IO) { block(repo(context)) }
        } catch (_: Throwable) {
            fallback
        }
    }

    private fun write(context: Context, block: suspend (BrowserRepository) -> Unit) {
        try {
            runBlocking(Dispatchers.IO) { block(repo(context)) }
        } catch (_: Throwable) {
        }
    }

    fun history(context: Context): List<HistoryEntry> =
        read(context, emptyList<HistoryEntry>()) { it.history() }

    fun recent(context: Context, limit: Int): List<HistoryEntry> =
        read(context, emptyList<HistoryEntry>()) { it.recent(limit) }

    fun addHistory(context: Context, url: String, title: String) =
        write(context) { it.addHistory(url, title) }

    fun clearHistory(context: Context) = write(context) { it.clearHistory() }

    fun removeHistory(context: Context, url: String) = write(context) { it.removeHistory(url) }

    fun frequentSites(context: Context, limit: Int): List<FrequentSite> {
        val entries = history(context)
        val counts = LinkedHashMap<String, Int>()
        val latest = LinkedHashMap<String, HistoryEntry>()
        entries.forEach { entry ->
            val host = BrowserUrl.hostOf(entry.url)
            if (host.isEmpty()) return@forEach
            counts[host] = (counts[host] ?: 0) + 1
            if (!latest.containsKey(host)) latest[host] = entry
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { latest[it.key]?.time ?: 0L })
            .take(limit)
            .map { entry ->
                val top = latest[entry.key]
                FrequentSite(
                    host = entry.key,
                    url = top?.url ?: "",
                    title = top?.title?.ifBlank { null } ?: entry.key,
                    count = entry.value
                )
            }
    }

    fun bookmarks(context: Context): List<BookmarkEntry> =
        read(context, emptyList<BookmarkEntry>()) { it.bookmarks() }

    fun isBookmarked(context: Context, url: String): Boolean =
        read(context, false) { it.isBookmarked(url) }

    /** Adds the bookmark and returns true, or removes it and returns false. */
    fun toggleBookmark(context: Context, url: String, title: String): Boolean =
        read(context, false) { it.toggleBookmark(url, title) }

    fun removeBookmark(context: Context, url: String) = write(context) { it.removeBookmark(url) }

    fun session(context: Context): BrowserSession =
        read(context, BrowserSession()) { repo ->
            val saved = repo.sessionMeta()
            if (saved.isNullOrBlank()) repo.session() else SessionCodec.decode(saved)
        }

    fun saveSession(context: Context, session: BrowserSession) =
        write(context) { it.saveSession(session) }

    fun sites(context: Context): List<String> =
        read(context, emptyList<String>()) { it.sites() }

    fun addSite(context: Context, host: String) = write(context) { it.addSite(host) }

    fun hostKey(url: String): String = BrowserUrl.hostOf(url).lowercase(Locale.US)
}
