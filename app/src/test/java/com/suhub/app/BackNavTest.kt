package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackNavTest {

    @Test
    fun backClosesAnOpenOverlayFirst() {
        assertEquals(
            BackNav.Action.CLOSE_OVERLAY,
            BackNav.decide(overlayOpen = true, playerOpen = true, tab = 2, tabHistory = listOf(0, 1))
        )
    }

    @Test
    fun backClosesThePlayerBeforeMovingBetweenTabs() {
        assertEquals(
            BackNav.Action.CLOSE_PLAYER,
            BackNav.decide(overlayOpen = false, playerOpen = true, tab = 3, tabHistory = listOf(0))
        )
    }

    @Test
    fun backStepsToThePreviousTabWhenThereIsHistory() {
        assertEquals(
            BackNav.Action.BACK_TAB,
            BackNav.decide(overlayOpen = false, playerOpen = false, tab = 4, tabHistory = listOf(0, 1))
        )
        // Even on the Home tab, a previous tab is walked first.
        assertEquals(
            BackNav.Action.BACK_TAB,
            BackNav.decide(overlayOpen = false, playerOpen = false, tab = 0, tabHistory = listOf(1))
        )
    }

    @Test
    fun backGoesToHomeFromAnotherTabWithoutHistory() {
        assertEquals(
            BackNav.Action.GO_HOME,
            BackNav.decide(overlayOpen = false, playerOpen = false, tab = 3, tabHistory = emptyList())
        )
    }

    @Test
    fun onlyTheHomeRootWithNothingOpenExitsTheApp() {
        assertEquals(
            BackNav.Action.EXIT,
            BackNav.decide(overlayOpen = false, playerOpen = false, tab = 0, tabHistory = emptyList())
        )
    }

    @Test
    fun tabHistoryPushesAndPopsInOrder() {
        var history = BackNav.pushTab(emptyList(), 0)
        assertEquals(listOf(0), history)
        history = BackNav.pushTab(history, 2)
        assertEquals(listOf(0, 2), history)
        val (rest, previous) = BackNav.popTab(history)
        assertEquals(2, previous)
        assertEquals(listOf(0), rest)
        val (empty, last) = BackNav.popTab(rest)
        assertEquals(emptyList<Int>(), empty)
        assertEquals(0, last)
        val (stillEmpty, none) = BackNav.popTab(empty)
        assertEquals(emptyList<Int>(), stillEmpty)
        assertNull(none)
    }

    @Test
    fun pushTabDoesNotStackTheSameTabTwice() {
        val history = BackNav.pushTab(listOf(0, 2), 2)
        assertEquals(listOf(0, 2), history)
    }
}
