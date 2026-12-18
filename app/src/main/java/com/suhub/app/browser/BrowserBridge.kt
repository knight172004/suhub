package com.suhub.app.browser

import android.webkit.JavascriptInterface

/** The only thing the page can reach: media URLs, reader payload, offline snapshot and guard signals. */
class BrowserBridge(
    private val onMedia: (String) -> Unit,
    private val onReader: (String) -> Unit = {},
    private val onSnapshot: (String) -> Unit = {},
    private val onMeta: (String) -> Unit = {},
    private val onTap: (String) -> Unit = {},
    private val onPopup: (String, Boolean) -> Unit = { _, _ -> },
    private val onMetaRefresh: (String) -> Unit = {},
    private val onPicked: (String) -> Unit = {},
    private val onImages: (String) -> Unit = {}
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

    @JavascriptInterface
    fun tap(url: String?) {
        if (!url.isNullOrBlank() && url.length < 2048) onTap(url)
    }

    @JavascriptInterface
    fun popup(url: String?, gesture: String?) {
        if (url.isNullOrBlank() || url.length >= 2048) return
        onPopup(url, gesture == "1")
    }

    @JavascriptInterface
    fun metaRefresh(url: String?) {
        if (!url.isNullOrBlank() && url.length < 2048) onMetaRefresh(url)
    }

    @JavascriptInterface
    fun picked(json: String?) {
        if (!json.isNullOrBlank() && json.length < 4096) onPicked(json)
    }

    @JavascriptInterface
    fun images(json: String?) {
        if (!json.isNullOrBlank() && json.length < 600_000) onImages(json)
    }
}
