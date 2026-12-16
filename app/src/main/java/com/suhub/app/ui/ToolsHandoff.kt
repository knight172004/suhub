package com.suhub.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Asks the Tools tab to open one tool, used by search and shortcuts on other tabs. */
object ToolsHandoff {
    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending

    fun open(id: String) {
        _pending.value = id
    }

    fun clear() {
        _pending.value = null
    }
}
