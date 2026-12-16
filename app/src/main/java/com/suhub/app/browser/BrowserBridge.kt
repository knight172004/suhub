package com.suhub.app.browser

import android.webkit.JavascriptInterface

/** The only thing the page can reach: media URLs, the reader payload and an offline snapshot. */
class BrowserBridge(
    private val onMedia: (String) -> Unit,
    private val onReader: (String) -> Unit = {},
    private val onSnapshot: (String) -> Unit = {},
    private val onMeta: (String) -> Unit = {}
) {
    @JavascriptInterface
    fun media(url: String?) {
        if (!url.isNullOrBlank() && url.length < 2048) onMedia(url)
    }

    @JavascriptInterface
    fun meta(json: String?) {
        if (!json.isNullOrBlank() && json.length < 200_000) onMeta(json)
    }

    @JavascriptInterface
    fun reader(json: String?) {
        if (!json.isNullOrBlank() && json.length < 16_000_000) onReader(json)
    }

    @JavascriptInterface
    fun snapshot(json: String?) {
        if (!json.isNullOrBlank() && json.length < 16_000_000) onSnapshot(json)
    }
}
