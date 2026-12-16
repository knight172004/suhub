package com.suhub.app.browser

import android.content.Context
import com.suhub.app.Vault
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class HistoryEntry(val url: String, val title: String, val time: Long)

data class BookmarkEntry(val url: String, val title: String, val time: Long)

data class FrequentSite(val host: String, val url: String, val title: String, val count: Int)

data class SessionTab(val url: String, val title: String)

/** History, bookmarks and the tab session, all stored as one small JSON file. */
object BrowserStore {
    const val MAX_HISTORY = 1000
    const val MAX_TABS = 8
    private const val FILE = "browser.json"

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    private fun load(context: Context): JSONObject = try {
        val f = file(context)
        val raw = if (f.isFile) Vault.readText(f) else null
        if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
    } catch (_: Throwable) {
        JSONObject()
    }

    private fun save(context: Context, root: JSONObject) {
        try {
            val f = file(context)
            val tmp = File(f.parentFile, FILE + ".tmp")
            Vault.writeText(tmp, root.toString())
            if (!tmp.renameTo(f)) {
                Vault.writeText(f, root.toString())
                tmp.delete()
            }
        } catch (_: Throwable) {
        }
    }

    private fun parseHistory(root: JSONObject): MutableList<HistoryEntry> {
        val out = ArrayList<HistoryEntry>()
        val arr = root.optJSONArray("history") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (url.isEmpty()) continue
            out.add(
                HistoryEntry(
                    url = url,
                    title = o.optString("title", ""),
                    time = o.optLong("time", 0L)
                )
            )
        }
        return out
    }

    private fun encodeHistory(root: JSONObject, list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.forEach { entry ->
            val o = JSONObject()
            o.put("url", entry.url)
            o.put("title", entry.title)
            o.put("time", entry.time)
            arr.put(o)
        }
        root.put("history", arr)
    }

    @Synchronized
    fun history(context: Context): List<HistoryEntry> = parseHistory(load(context)).asReversed()

    @Synchronized
    fun recent(context: Context, limit: Int): List<HistoryEntry> = history(context).take(limit)

    @Synchronized
    fun addHistory(context: Context, url: String, title: String) {
        if (!BrowserUrl.isHttp(url)) return
        val root = load(context)
        val list = parseHistory(root)
        val cleanTitle = title.trim().ifBlank { BrowserUrl.displayUrl(url) }
        list.removeAll { it.url == url }
        list.add(HistoryEntry(url, cleanTitle, System.currentTimeMillis()))
        while (list.size > MAX_HISTORY) list.removeAt(0)
        encodeHistory(root, list)
        save(context, root)
    }

    @Synchronized
    fun clearHistory(context: Context) {
        val root = load(context)
        encodeHistory(root, emptyList())
        save(context, root)
    }

    @Synchronized
    fun removeHistory(context: Context, url: String) {
        val root = load(context)
        val list = parseHistory(root)
        list.removeAll { it.url == url }
        encodeHistory(root, list)
        save(context, root)
    }

    @Synchronized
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

    private fun parseBookmarks(root: JSONObject): MutableList<BookmarkEntry> {
        val out = ArrayList<BookmarkEntry>()
        val arr = root.optJSONArray("bookmarks") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (url.isEmpty()) continue
            out.add(
                BookmarkEntry(
                    url = url,
                    title = o.optString("title", ""),
                    time = o.optLong("time", 0L)
                )
            )
        }
        return out
    }

    private fun encodeBookmarks(root: JSONObject, list: List<BookmarkEntry>) {
        val arr = JSONArray()
        list.forEach { entry ->
            val o = JSONObject()
            o.put("url", entry.url)
            o.put("title", entry.title)
            o.put("time", entry.time)
            arr.put(o)
        }
        root.put("bookmarks", arr)
    }

    @Synchronized
    fun bookmarks(context: Context): List<BookmarkEntry> =
        parseBookmarks(load(context)).sortedByDescending { it.time }

    @Synchronized
    fun isBookmarked(context: Context, url: String): Boolean =
        parseBookmarks(load(context)).any { it.url == url }

    /** Adds the bookmark and returns true, or removes it and returns false. */
    @Synchronized
    fun toggleBookmark(context: Context, url: String, title: String): Boolean {
        if (!BrowserUrl.isHttp(url)) return false
        val root = load(context)
        val list = parseBookmarks(root)
        val existing = list.firstOrNull { it.url == url }
        if (existing != null) {
            list.removeAll { it.url == url }
            encodeBookmarks(root, list)
            save(context, root)
            return false
        }
        list.add(
            BookmarkEntry(
                url = url,
                title = title.trim().ifBlank { BrowserUrl.displayUrl(url) },
                time = System.currentTimeMillis()
            )
        )
        encodeBookmarks(root, list)
        save(context, root)
        return true
    }

    @Synchronized
    fun removeBookmark(context: Context, url: String) {
        val root = load(context)
        val list = parseBookmarks(root)
        list.removeAll { it.url == url }
        encodeBookmarks(root, list)
        save(context, root)
    }

    @Synchronized
    fun session(context: Context): List<SessionTab> {
        val out = ArrayList<SessionTab>()
        val arr = load(context).optJSONArray("session") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (!BrowserUrl.isHttp(url)) continue
            out.add(SessionTab(url, o.optString("title", "")))
            if (out.size >= MAX_TABS) break
        }
        return out
    }

    @Synchronized
    fun saveSession(context: Context, tabs: List<SessionTab>) {
        val root = load(context)
        val arr = JSONArray()
        tabs.filter { BrowserUrl.isHttp(it.url) }.take(MAX_TABS).forEach { tab ->
            val o = JSONObject()
            o.put("url", tab.url)
            o.put("title", tab.title)
            arr.put(o)
        }
        root.put("session", arr)
        save(context, root)
    }

    @Synchronized
    fun sites(context: Context): List<String> {
        val out = ArrayList<String>()
        val arr = load(context).optJSONArray("sites") ?: return out
        for (i in 0 until arr.length()) {
            val h = arr.optString(i, "").trim().lowercase(Locale.US)
            if (h.isNotEmpty()) out.add(h)
        }
        return out
    }

    @Synchronized
    fun addSite(context: Context, host: String) {
        val clean = host.trim().lowercase(Locale.US).trimEnd('.')
        if (clean.isEmpty()) return
        val root = load(context)
        val list = ArrayList<String>()
        val arr = root.optJSONArray("sites")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val h = arr.optString(i, "")
                if (h.isNotEmpty() && h != clean && !list.contains(h)) list.add(h)
            }
        }
        list.add(clean)
        while (list.size > 200) list.removeAt(0)
        val out = JSONArray()
        list.forEach { out.put(it) }
        root.put("sites", out)
        save(context, root)
    }

    fun hostKey(url: String): String = BrowserUrl.hostOf(url).lowercase(Locale.US)
}
