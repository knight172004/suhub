package com.suhub.app.browser

import org.json.JSONObject
import java.util.Locale

/** Reads the arrays of the old browser.json file; the Room migration imports them once. */
object BrowserCodec {

    fun parseHistory(root: JSONObject): List<HistoryEntry> {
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

    fun parseBookmarks(root: JSONObject): List<BookmarkEntry> {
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

    fun parseSession(root: JSONObject): List<SessionTab> {
        val out = ArrayList<SessionTab>()
        val arr = root.optJSONArray("session") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (!BrowserUrl.isHttp(url)) continue
            out.add(SessionTab(url, o.optString("title", "")))
            if (out.size >= BrowserStore.MAX_TABS) break
        }
        return out
    }

    fun parseSites(root: JSONObject): List<String> {
        val out = ArrayList<String>()
        val arr = root.optJSONArray("sites") ?: return out
        for (i in 0 until arr.length()) {
            val h = arr.optString(i, "").trim().lowercase(Locale.US)
            if (h.isNotEmpty()) out.add(h)
        }
        return out
    }
}
