package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabsModelTest {

    private fun tab(id: String, title: String, url: String?, private: Boolean = false) =
        TabEntry(id, title, url, private)

    @Test
    fun searchMatchesTitleHostAndUrl() {
        val tabs = listOf(
            tab("1", "Suhub repo", "https://github.com/knight172004/suhub"),
            tab("2", "News", "https://example.com/world")
        )
        assertEquals(listOf("1"), TabsModel.search(tabs, "github").map { it.id })
        assertEquals(listOf("2"), TabsModel.search(tabs, "WORLD").map { it.id })
        assertEquals(2, TabsModel.search(tabs, " ").size)
        assertTrue(TabsModel.search(tabs, "nothing").isEmpty())
    }

    @Test
    fun groupsBySiteAndKeepsPrivateApart() {
        val tabs = listOf(
            tab("1", "A", "https://a.com/1"),
            tab("2", "B", "https://b.com/x"),
            tab("3", "C", "https://a.com/2"),
            tab("4", "Secret", "https://a.com/3", private = true),
            tab("5", "New", null)
        )
        val groups = TabsModel.grouped(tabs)
        assertEquals(listOf("a.com", "b.com", "Private", "New tabs"), groups.map { it.label })
        assertEquals(listOf("1", "3"), groups.first().tabs.map { it.id })
    }

    @Test
    fun searchFlattensWhenGroupingIsOff() {
        val tabs = listOf(tab("1", "A", "https://a.com"), tab("2", "B", "https://b.com"))
        val groups = TabsModel.grouped(tabs, bySite = false)
        assertEquals(1, groups.size)
        assertEquals("", groups.first().label)
        assertEquals(2, groups.first().tabs.size)
    }

    @Test
    fun closeOthersKeepsOneTab() {
        assertEquals(listOf("2", "3"), TabsModel.closeOthers(listOf("1", "2", "3"), "1"))
        assertTrue(TabsModel.closeOthers(listOf("1"), "1").isEmpty())
    }

    @Test
    fun labelFallsBackToUrlThenNewTab() {
        assertEquals("Title", TabsModel.label(tab("1", "Title", "https://a.com")))
        assertTrue(TabsModel.label(tab("2", "", "https://a.com/page")).contains("a.com"))
        assertEquals("New tab", TabsModel.label(tab("3", "", null)))
    }

    @Test
    fun limitAllowsHundreds() {
        assertTrue(TabsModel.MAX_TABS >= 300)
        assertEquals("1 tab", TabsModel.heading(1))
        assertEquals("300 tabs", TabsModel.heading(300))
    }
}
