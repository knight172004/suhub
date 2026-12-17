package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectPromptFlowTest {

    private val pending = RedirectPromptFlow.pending(
        tabId = "tab-1",
        kind = GuardKind.REDIRECT,
        originalUrl = "https://www.google.com/search?q=film",
        destinationUrl = "https://topcineema.com/watch/1",
        source = NavSource.HTTP_REDIRECT,
        automatic = true
    )!!

    @Test
    fun blockKeepsOriginalPageAndUrl() {
        val action = RedirectPromptFlow.block(pending)
        assertTrue(action is RedirectAction.StayOnOriginal)
        assertEquals("https://topcineema.com/watch/1", pending.destinationUrl)
        // A page callback for the blocked destination never replaces the original URL.
        assertEquals(
            "https://www.google.com/search?q=film",
            RedirectPromptFlow.displayUrl(pending.originalUrl, pending.destinationUrl, pending)
        )
        assertEquals(
            "https://www.google.com/search?q=film",
            RedirectPromptFlow.displayUrl(pending.originalUrl, pending.originalUrl, pending)
        )
    }

    @Test
    fun currentTabLoadsDestinationInSameTab() {
        val action = RedirectPromptFlow.confirmCurrent(pending)
        assertTrue(action is RedirectAction.LoadInCurrent)
        action as RedirectAction.LoadInCurrent
        assertEquals("tab-1", action.tabId)
        assertEquals("https://topcineema.com/watch/1", action.url)
    }

    @Test
    fun newTabOpensDestinationAndKeepsOriginalPage() {
        val action = RedirectPromptFlow.confirmNewTab(pending)
        assertTrue(action is RedirectAction.OpenInNewTab)
        action as RedirectAction.OpenInNewTab
        assertEquals("tab-1", action.sourceTabId)
        assertEquals("https://topcineema.com/watch/1", action.url)
        assertEquals("https://www.google.com/search?q=film", action.keepOriginalUrl)
        // After the destination page is actually loaded the bar follows the WebView.
        assertEquals(
            "https://topcineema.com/watch/1",
            RedirectPromptFlow.displayUrl(pending.originalUrl, pending.destinationUrl, null)
        )
    }

    @Test
    fun invalidDestinationCreatesNoPendingState() {
        assertNull(
            RedirectPromptFlow.pending(
                "tab-1", GuardKind.REDIRECT, "https://a.test/", "javascript:alert(1)", NavSource.SCRIPT_LOCATION, true
            )
        )
        assertNotNull(pending)
    }
}
