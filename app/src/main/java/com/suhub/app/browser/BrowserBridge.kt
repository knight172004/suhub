package com.suhub.app.browser

import android.webkit.JavascriptInterface

/** The only thing the page can reach: reporting a media URL it has seen. */
class BrowserBridge(private val onMedia: (String) -> Unit) {
    @JavascriptInterface
    fun media(url: String?) {
        if (!url.isNullOrBlank() && url.length < 2048) onMedia(url)
    }
}
