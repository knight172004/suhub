package com.suhub.app.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A link handed to the Browser tab from another tool, such as a scanned QR code. */
object BrowserHandoff {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending

    fun request(url: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) _pending.value = url.trim()
    }

    fun clear() {
        _pending.value = null
    }
}
