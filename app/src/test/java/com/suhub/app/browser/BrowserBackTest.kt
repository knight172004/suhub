package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserBackTest {

    @Test
    fun backWithHistoryGoesBack() {
        assertEquals(BackAction.GO_BACK, BrowserBack.decide(showHome = false, hasPage = true, canGoBack = true))
    }

    @Test
    fun backWithoutHistoryShowsBrowserHome() {
        assertEquals(BackAction.SHOW_HOME, BrowserBack.decide(showHome = false, hasPage = true, canGoBack = false))
    }

    @Test
    fun backAtHomeStaysOnHome() {
        assertEquals(BackAction.STAY, BrowserBack.decide(showHome = true, hasPage = true, canGoBack = false))
        assertEquals(BackAction.STAY, BrowserBack.decide(showHome = true, hasPage = true, canGoBack = true))
    }

    @Test
    fun backOnStartTabNeverExits() {
        assertEquals(BackAction.STAY, BrowserBack.decide(showHome = false, hasPage = false, canGoBack = false))
        assertEquals(BackAction.STAY, BrowserBack.decide(showHome = false, hasPage = false, canGoBack = true))
    }

    @Test
    fun historyIsWalkedPageByPageBeforeHome() {
        var remaining = 3
        var presses = 0
        while (remaining > 0) {
            val action = BrowserBack.decide(false, true, remaining > 0)
            assertEquals(BackAction.GO_BACK, action)
            presses += 1
            remaining -= 1
        }
        assertEquals(3, presses)
        assertEquals(BackAction.SHOW_HOME, BrowserBack.decide(false, true, false))
        assertEquals(BackAction.STAY, BrowserBack.decide(true, true, false))
    }

    @Test
    fun forwardStaysOffFromHomeAndWorksOnAPage() {
        assertTrue(BrowserBack.forwardAllowed(showHome = false, hasPage = true, canGoForward = true))
        assertFalse(BrowserBack.forwardAllowed(showHome = true, hasPage = true, canGoForward = true))
        assertFalse(BrowserBack.forwardAllowed(showHome = false, hasPage = true, canGoForward = false))
        assertFalse(BrowserBack.forwardAllowed(showHome = false, hasPage = false, canGoForward = true))
    }

    @Test
    fun doubleBackIsDropped() {
        val guard = BackGuard(250L)
        assertTrue(guard.allow("tab1", 1000L))
        assertFalse(guard.allow("tab1", 1010L))
        assertFalse(guard.allow("tab2", 1020L))
        guard.settle()
        assertFalse(guard.allow("tab1", 1100L))
    }

    @Test
    fun backWorksAgainAfterTheWindow() {
        val guard = BackGuard(250L)
        assertTrue(guard.allow("tab1", 1000L))
        guard.settle()
        assertTrue(guard.allow("tab1", 1300L))
        guard.settle()
        assertTrue(guard.allow("tab2", 1310L))
    }

    @Test
    fun resetClearsGuard() {
        val guard = BackGuard(250L)
        assertTrue(guard.allow("tab1", 1000L))
        guard.reset()
        assertTrue(guard.allow("tab1", 1010L))
    }
}
