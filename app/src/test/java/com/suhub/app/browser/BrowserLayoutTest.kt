package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserLayoutTest {
    private val choices = BrowserLayout.toolbarChoices

    @Test
    fun normalizeKeepsKnownIdsOnceInOrder() {
        assertEquals(listOf("tabs", "home"), BrowserLayout.normalize(listOf("tabs", "bogus", "home", "tabs"), choices))
    }

    @Test
    fun withDefaultsAppendsMissingChoices() {
        val out = BrowserLayout.withDefaults(listOf("b"), listOf("a", "b", "c"), listOf("b"))
        assertEquals(listOf("b", "a", "c"), out)
        val unknown = BrowserLayout.withDefaults(listOf("home"), listOf("a", "b", "c"), listOf("b"))
        assertEquals(listOf("b", "a", "c"), unknown)
    }

    @Test
    fun freshInstallDefaultsAreMinimalWithSuhubTabsFirst() {
        assertEquals(listOf("back", "forward", "home", "tabs", "menu"), BrowserLayout.defaultToolbar)
        val out = BrowserLayout.withDefaults(BrowserLayout.defaultToolbar, choices, BrowserLayout.defaultToolbar)
        assertEquals(BrowserLayout.defaultToolbar, out.take(BrowserLayout.defaultToolbar.size))
        assertEquals(choices.size, out.size)
        assertTrue(out.containsAll(BrowserLayout.defaultToolbar))
    }

    @Test
    fun moveSwapsNeighbourAndClampsAtEdges() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), BrowserLayout.move(list, "a", 1))
        assertEquals(listOf("a", "c", "b"), BrowserLayout.move(list, "b", 2))
        assertEquals(listOf("a", "b", "c"), BrowserLayout.move(list, "a", -1))
        assertEquals(listOf("a", "b", "c"), BrowserLayout.move(list, "zz", 1))
    }

    @Test
    fun toggleAddsAtEndAndRemoves() {
        assertEquals(listOf("a", "b"), BrowserLayout.toggle(listOf("a"), "b", true))
        assertEquals(listOf("a"), BrowserLayout.toggle(listOf("a", "b"), "b", false))
        assertEquals(listOf("a"), BrowserLayout.toggle(listOf("a"), "a", true))
    }

    @Test
    fun gestureFallsBackToDefaultForUnknownValues() {
        assertEquals("back", BrowserLayout.gestureAction(null, BrowserLayout.defaultLeftEdge))
        assertEquals("forward", BrowserLayout.gestureAction("jump", BrowserLayout.defaultRightEdge))
        assertEquals("menu", BrowserLayout.gestureAction("menu", BrowserLayout.defaultLeftEdge))
        assertEquals("none", BrowserLayout.gestureAction("none", BrowserLayout.defaultLeftEdge))
    }

    @Test
    fun everyToolbarAndMenuChoiceHasALabel() {
        for (id in BrowserLayout.toolbarChoices) assertTrue(id, BrowserLayout.toolbarLabels.containsKey(id))
        for (id in BrowserLayout.menuChoices) assertTrue(id, BrowserLayout.menuLabels.containsKey(id))
    }

    @Test
    fun menuChoicesCoverTheDefaultToolbarIds() {
        assertTrue(BrowserLayout.menuChoices.contains("customize"))
        assertTrue(BrowserLayout.menuChoices.contains("pdf"))
        assertFalse(BrowserLayout.menuChoices.contains("bogus"))
        assertEquals(BrowserLayout.menuChoices.size, BrowserLayout.menuChoices.distinct().size)
    }
}
