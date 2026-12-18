package com.suhub.app.browser

/** Small, local search suggestions built from the user's own history and bookmarks. */
object SearchSuggest {
    data class Item(val title: String, val url: String)

    /** Matching history and bookmark entries for the typed text, newest first, no duplicates. */
    fun filter(query: String, items: List<Item>, limit: Int = 5): List<Item> {
        val q = query.trim().lowercase()
        if (q.isEmpty() || limit <= 0) return emptyList()
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        for (item in items) {
            val url = item.url.trim()
            if (url.isEmpty() || !seen.add(url)) continue
            val title = item.title.trim()
            if (title.lowercase().contains(q) || url.lowercase().contains(q)) {
                out.add(Item(title.ifEmpty { url }, url))
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** The final suggestion row: hand the raw text to the chosen search engine. */
    fun searchRow(query: String, engineLabel: String): String {
        val q = query.trim()
        return if (q.isEmpty()) "" else "Search $engineLabel for \"$q\""
    }
}
