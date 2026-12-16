package com.suhub.app.browser

/** What Back does for the active browser tab. */
enum class BackAction {
    GO_BACK,
    SHOW_HOME,
    STAY
}

/** Pure Back and Forward rules for the browser, kept out of the WebView so they can be tested. */
object BrowserBack {
    const val DOUBLE_BACK_WINDOW_MS = 250L

    fun decide(showHome: Boolean, hasPage: Boolean, canGoBack: Boolean): BackAction = when {
        showHome -> BackAction.STAY
        !hasPage -> BackAction.STAY
        canGoBack -> BackAction.GO_BACK
        else -> BackAction.SHOW_HOME
    }

    fun forwardAllowed(showHome: Boolean, hasPage: Boolean, canGoForward: Boolean): Boolean =
        !showHome && hasPage && canGoForward
}

/** Drops a second Back that arrives while the previous one is still running or right after it. */
class BackGuard(private val windowMs: Long = BrowserBack.DOUBLE_BACK_WINDOW_MS) {
    private var lastTabId: String = ""
    private var lastAt: Long = 0L
    private var inFlight: Boolean = false

    fun allow(tabId: String, now: Long): Boolean {
        if (inFlight) return false
        if (tabId == lastTabId && now - lastAt < windowMs) return false
        lastTabId = tabId
        lastAt = now
        inFlight = true
        return true
    }

    fun settle() {
        inFlight = false
    }

    fun reset() {
        lastTabId = ""
        lastAt = 0L
        inFlight = false
    }
}
