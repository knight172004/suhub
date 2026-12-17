package com.suhub.app.browser

/**
 * Pure state machine for the pending redirect / pop-up prompt. The original page and URL are
 * never touched while the prompt is open; only an explicit confirm produces a load action.
 */
data class PendingRedirect(
    val tabId: String,
    val kind: GuardKind,
    val originalUrl: String,
    val destinationUrl: String,
    val originalHost: String,
    val destHost: String,
    val source: NavSource,
    val automatic: Boolean
)

sealed class RedirectAction {
    object StayOnOriginal : RedirectAction()
    data class LoadInCurrent(val tabId: String, val url: String) : RedirectAction()
    data class OpenInNewTab(
        val sourceTabId: String,
        val url: String,
        val keepOriginalUrl: String
    ) : RedirectAction()
}

object RedirectPromptFlow {

    fun pending(
        tabId: String,
        kind: GuardKind,
        originalUrl: String,
        destinationUrl: String,
        source: NavSource,
        automatic: Boolean
    ): PendingRedirect? {
        if (tabId.isEmpty()) return null
        if (!BrowserUrl.isHttp(destinationUrl)) return null
        return PendingRedirect(
            tabId = tabId,
            kind = kind,
            originalUrl = originalUrl,
            destinationUrl = destinationUrl,
            originalHost = BrowserUrl.hostOf(originalUrl),
            destHost = BrowserUrl.hostOf(destinationUrl),
            source = source,
            automatic = automatic
        )
    }

    /** Block: the tab stays exactly on its original page. */
    fun block(p: PendingRedirect): RedirectAction = RedirectAction.StayOnOriginal

    /** Open in current tab: the active WebView loads the destination in the same tab. */
    fun confirmCurrent(p: PendingRedirect): RedirectAction =
        RedirectAction.LoadInCurrent(p.tabId, p.destinationUrl)

    /** Open in new tab: destination opens in a fresh tab, the original tab keeps its page. */
    fun confirmNewTab(p: PendingRedirect): RedirectAction =
        RedirectAction.OpenInNewTab(p.tabId, p.destinationUrl, p.originalUrl)

    /**
     * What the address bar and tab may show. A page callback for the blocked destination is
     * ignored while the prompt for that tab is still pending, so the bar never jumps ahead of
     * the WebView's real page.
     */
    fun displayUrl(tabUrl: String?, webUrl: String?, pending: PendingRedirect?): String? {
        if (pending != null && webUrl != null && webUrl == pending.destinationUrl &&
            pending.originalUrl != pending.destinationUrl
        ) return tabUrl ?: pending.originalUrl
        if (!webUrl.isNullOrBlank() && BrowserUrl.isHttp(webUrl)) return webUrl
        return tabUrl
    }
}
