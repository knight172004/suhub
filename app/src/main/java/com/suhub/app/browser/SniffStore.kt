package com.suhub.app.browser

/** What the browser sniffed on each page, so a failed yt-dlp row can offer the found file. */
object SniffStore {
    private const val MAX_PAGES = 80

    private val pages = object : LinkedHashMap<String, List<MediaItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?): Boolean =
            size > MAX_PAGES
    }

    @Synchronized
    fun record(pageUrl: String, item: MediaItem) {
        val key = BrowserUrl.pageKey(pageUrl)
        if (key.isEmpty()) return
        val current = pages[key] ?: emptyList()
        pages[key] = MediaClassifier.addMedia(current, item)
    }

    @Synchronized
    fun list(pageUrl: String): List<MediaItem> {
        val key = BrowserUrl.pageKey(pageUrl)
        if (key.isEmpty()) return emptyList()
        return pages[key] ?: emptyList()
    }

    @Synchronized
    fun bestFallback(pageUrl: String): MediaItem? {
        val found = list(pageUrl)
        return found.firstOrNull {
            it.kind == MediaKind.MP4 || it.kind == MediaKind.WEBM || it.kind == MediaKind.HLS || it.kind == MediaKind.DASH
        } ?: found.firstOrNull()
    }

    @Synchronized
    fun clear() = pages.clear()
}
