package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestTest {
    private val items = listOf(
        SearchSuggest.Item("Android Developers", "https://developer.android.com"),
        SearchSuggest.Item("Kotlin docs", "https://kotlinlang.org/docs"),
        SearchSuggest.Item("", "https://example.com/android-guide"),
        SearchSuggest.Item("Android Developers", "https://developer.android.com")
    )

    @Test
    fun emptyQueryGivesNothing() {
        assertTrue(SearchSuggest.filter("   ", items).isEmpty())
    }

    @Test
    fun matchesTitleAndUrlWithoutDuplicates() {
        val out = SearchSuggest.filter("android", items)
        assertEquals(2, out.size)
        assertEquals("Android Developers", out[0].title)
        assertEquals("https://example.com/android-guide", out[1].url)
        assertEquals("https://example.com/android-guide", out[1].title)
    }

    @Test
    fun limitCapsResults() {
        assertEquals(1, SearchSuggest.filter("o", items, 1).size)
        assertTrue(SearchSuggest.filter("o", items, 0).isEmpty())
    }

    @Test
    fun searchRowText() {
        assertEquals("Search Google for \"cats\"", SearchSuggest.searchRow(" cats ", "Google"))
        assertEquals("", SearchSuggest.searchRow("  ", "Google"))
    }
}
