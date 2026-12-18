package com.suhub.app.browser

/** One tab as the manager sees it; kept free of Android and Compose types so it can be unit tested. */
data class TabEntry(
    val id: String,
    val title: String,
    val url: String?,
    val isPrivate: Boolean
)

data class TabGroupSection(val label: String, val tabs: List<TabEntry>)

/** Pure tab manager rules: limit, grouping by site, search, close others and simple labels. */
object TabsModel {
    const val MAX_TABS = 500
    const val LIVE_VIEWS = 4
    const val NEW_TABS_LABEL = "New tabs"
    const val PRIVATE_LABEL = "Private"
    const val UNDO_KEEP = 20

    fun label(tab: TabEntry): String {
        if (tab.title.isNotBlank()) return tab.title
        val u = tab.url ?: return "New tab"
        return BrowserUrl.displayUrl(u).ifBlank { u }
    }

    fun groupLabel(tab: TabEntry): String {
        if (tab.isPrivate) return PRIVATE_LABEL
        val host = BrowserUrl.hostOf(tab.url)
        return host.ifBlank { NEW_TABS_LABEL }
    }

    private fun matches(tab: TabEntry, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        if (tab.title.lowercase().contains(q)) return true
        val url = tab.url ?: return false
        return url.lowercase().contains(q) || BrowserUrl.hostOf(url).lowercase().contains(q)
    }

    fun search(tabs: List<TabEntry>, query: String): List<TabEntry> =
        tabs.filter { matches(it, query) }

    /** Tabs grouped by site, groups ordered by their first tab so open order is kept inside each group. */
    fun grouped(tabs: List<TabEntry>, query: String = "", bySite: Boolean = true): List<TabGroupSection> {
        val found = search(tabs, query)
        if (!bySite) return if (found.isEmpty()) emptyList() else listOf(TabGroupSection("", found))
        val order = ArrayList<String>()
        val map = HashMap<String, ArrayList<TabEntry>>()
        for (tab in found) {
            val g = groupLabel(tab)
            if (!map.containsKey(g)) {
                order.add(g)
                map[g] = ArrayList()
            }
            map[g]?.add(tab)
        }
        return order.map { g -> TabGroupSection(g, map[g] ?: emptyList()) }
    }

    fun closeOthers(ids: List<String>, keepId: String): List<String> =
        ids.filter { it != keepId }

    fun heading(count: Int): String = if (count == 1) "1 tab" else "$count tabs"
}
