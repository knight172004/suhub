package com.suhub.app

import java.util.Locale

data class SearchFile(val id: String, val name: String, val title: String)

data class SearchLink(val url: String, val title: String)

data class SearchTool(val id: String, val title: String, val subtitle: String)

enum class SearchKind(val label: String) {
    FILE("Download"),
    BOOKMARK("Bookmark"),
    HISTORY("History"),
    TOOL("Tool")
}

data class SearchHit(
    val kind: SearchKind,
    val id: String,
    val title: String,
    val subtitle: String,
    val score: Int,
    val url: String = "",
    val fileName: String = ""
)

/** Matching for the global search over downloads, bookmarks, history and tools. Pure JVM, testable. */
object GlobalSearch {
    const val LIMIT = 40

    private fun terms(query: String): List<String> =
        query.trim().lowercase(Locale.US).split(' ', '\t', '\n').filter { it.isNotEmpty() }

    private fun words(lower: String): List<String> =
        lower.split(' ', '\t', '\n', '/', '\\', '.', ',', '_', '-', ':', ';', '?', '&', '=', '%', '#', '@', '(', ')', '[', ']', '{', '}', '|', '·')
            .filter { it.isNotEmpty() }

    /** 0 when any term is missing; otherwise higher for exact, word-start and prefix matches. */
    fun scoreText(query: String, text: String): Int {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty() || text.isBlank()) return 0
        val hay = text.lowercase(Locale.US)
        val list = words(hay)
        var total = 0
        for (term in terms(q)) {
            if (!hay.contains(term)) return 0
            total += when {
                hay == term -> 100
                list.any { it == term } -> 80
                list.any { it.startsWith(term) } -> 60
                hay.startsWith(term) -> 50
                else -> 30
            }
        }
        return total + if (hay.startsWith(q)) 20 else 0
    }

    private fun shortUrl(url: String): String {
        val clean = url.trim()
        val noScheme = if (clean.contains("://")) clean.substringAfter("://") else clean
        return noScheme.substringBefore('#').take(80)
    }

    fun search(
        query: String,
        files: List<SearchFile> = emptyList(),
        bookmarks: List<SearchLink> = emptyList(),
        history: List<SearchLink> = emptyList(),
        tools: List<SearchTool> = emptyList(),
        limit: Int = LIMIT
    ): List<SearchHit> {
        if (query.isBlank() || limit <= 0) return emptyList()
        val hits = ArrayList<SearchHit>()
        files.forEach { file ->
            val score = maxOf(scoreText(query, file.name), scoreText(query, file.title))
            if (score > 0) {
                hits.add(
                    SearchHit(
                        kind = SearchKind.FILE,
                        id = file.id,
                        title = file.name.ifBlank { file.title }.ifBlank { "Download" },
                        subtitle = if (file.title.isNotBlank() && file.title != file.name) file.title else "Downloaded file",
                        score = score,
                        fileName = file.name
                    )
                )
            }
        }
        bookmarks.forEachIndexed { index, mark ->
            val score = maxOf(scoreText(query, mark.title), scoreText(query, mark.url))
            if (score > 0) {
                hits.add(
                    SearchHit(
                        kind = SearchKind.BOOKMARK,
                        id = mark.url.ifBlank { "bookmark_" + index },
                        title = mark.title.ifBlank { shortUrl(mark.url) },
                        subtitle = shortUrl(mark.url),
                        score = score,
                        url = mark.url
                    )
                )
            }
        }
        history.forEachIndexed { index, entry ->
            val score = maxOf(scoreText(query, entry.title), scoreText(query, entry.url))
            if (score > 0) {
                hits.add(
                    SearchHit(
                        kind = SearchKind.HISTORY,
                        id = entry.url.ifBlank { "history_" + index },
                        title = entry.title.ifBlank { shortUrl(entry.url) },
                        subtitle = shortUrl(entry.url),
                        score = score,
                        url = entry.url
                    )
                )
            }
        }
        tools.forEach { tool ->
            val score = maxOf(scoreText(query, tool.title), scoreText(query, tool.subtitle))
            if (score > 0) {
                hits.add(
                    SearchHit(
                        kind = SearchKind.TOOL,
                        id = tool.id,
                        title = tool.title,
                        subtitle = tool.subtitle,
                        score = score
                    )
                )
            }
        }
        return hits
            .sortedWith(
                compareByDescending<SearchHit> { it.score }
                    .thenBy { it.kind.ordinal }
                    .thenBy { it.title.lowercase(Locale.US) }
                    .thenBy { it.id }
            )
            .distinctBy { it.kind.name + ":" + it.id }
            .take(limit)
    }
}
