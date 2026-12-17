package com.suhub.app.browser

import org.json.JSONArray
import org.json.JSONObject

/** One restored tab: its current page, title and the back/forward history that belongs to it. */
data class SessionTab(
    val url: String,
    val title: String,
    val history: List<String> = emptyList(),
    val historyIndex: Int = -1
)

/** The last browser session: tab order and which tab was selected. */
data class BrowserSession(
    val tabs: List<SessionTab> = emptyList(),
    val selected: Int = 0
)

/** Pure JSON codec for the browser session so order, selected tab and per-tab history survive a kill. */
object SessionCodec {

    fun encode(session: BrowserSession): String {
        val root = JSONObject()
        root.put("selected", session.selected)
        val arr = JSONArray()
        for (tab in session.tabs.take(BrowserStore.MAX_TABS)) {
            val o = JSONObject()
            o.put("url", tab.url)
            o.put("title", tab.title)
            val hist = JSONArray()
            for (u in tab.history) hist.put(u)
            o.put("history", hist)
            o.put("historyIndex", tab.historyIndex)
            arr.put(o)
        }
        root.put("tabs", arr)
        return root.toString()
    }

    fun decode(raw: String?): BrowserSession {
        if (raw.isNullOrBlank()) return BrowserSession()
        return try {
            val root = JSONObject(raw)
            val selected = root.optInt("selected", 0)
            val arr = root.optJSONArray("tabs") ?: JSONArray()
            val tabs = ArrayList<SessionTab>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "")
                if (!BrowserUrl.isHttp(url)) continue
                val history = ArrayList<String>()
                val hist = o.optJSONArray("history")
                if (hist != null) {
                    for (j in 0 until hist.length()) {
                        val u = hist.optString(j, "")
                        if (BrowserUrl.isHttp(u) && (history.isEmpty() || history.last() != u)) history.add(u)
                    }
                }
                if (history.isEmpty()) history.add(url)
                var idx = o.optInt("historyIndex", -1)
                if (idx !in history.indices) idx = history.indexOf(url)
                if (idx < 0) {
                    history.add(url)
                    idx = history.size - 1
                } else if (history[idx] != url) {
                    history.add(url)
                    idx = history.size - 1
                }
                tabs.add(SessionTab(url, o.optString("title", ""), history, idx))
            }
            val clamped = if (tabs.isEmpty()) 0 else selected.coerceIn(0, tabs.size - 1)
            BrowserSession(tabs, clamped)
        } catch (_: Throwable) {
            BrowserSession()
        }
    }
}
