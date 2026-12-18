package com.suhub.app.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One browser tab: its page state and what the browser found on this page. */
class BrowserTab(
    val id: String,
    val isPrivate: Boolean,
    startUrl: String? = null
) {
    var url by mutableStateOf(startUrl)
    var title by mutableStateOf("")
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var progress by mutableStateOf(0)
    var blocked by mutableStateOf(0)
    var blockedRedirects by mutableStateOf(0)
    var blockedPopups by mutableStateOf(0)
    var media by mutableStateOf<List<MediaItem>>(emptyList())
    var showHome by mutableStateOf(false)
    /** True when the tab has no live WebView and should load its URL again when selected. */
    var needsReload by mutableStateOf(false)
    var lastUsed: Long = 0L
    /** Per-tab back/forward history (URLs) used for restore and for history beyond the WebView list. */
    val history: MutableList<String> = ArrayList()
    var historyIndex: Int = -1

    val isStart: Boolean get() = url == null
}
