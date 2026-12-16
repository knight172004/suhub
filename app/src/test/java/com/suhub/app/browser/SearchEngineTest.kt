package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineTest {

    @Test
    fun encodesSpacesAndSpecialCharacters() {
        assertEquals("cats%20%26%20dogs", SearchEngine.encode("cats & dogs"))
    }

    @Test
    fun buildsEachEnginesQueryUrl() {
        assertEquals("https://www.google.com/search?q=hello%20world", SearchEngine.GOOGLE.searchUrl("hello world"))
        assertEquals("https://www.bing.com/search?q=hello%20world", SearchEngine.BING.searchUrl("hello world"))
        assertEquals("https://duckduckgo.com/?q=hello%20world", SearchEngine.DUCKDUCKGO.searchUrl("hello world"))
        assertEquals("https://www.startpage.com/sp/search?query=hello%20world", SearchEngine.STARTPAGE.searchUrl("hello world"))
        assertEquals("https://yandex.com/search/?text=hello%20world", SearchEngine.YANDEX.searchUrl("hello world"))
        assertEquals("https://www.youtube.com/results?search_query=hello%20world", SearchEngine.YOUTUBE.searchUrl("hello world"))
    }

    @Test
    fun trimsTheQueryAndKeepsAllEnginesDistinct() {
        assertEquals(
            "https://www.google.com/search?q=cats",
            SearchEngine.GOOGLE.searchUrl("  cats  ")
        )
        assertEquals(6, SearchEngine.values().size)
        assertEquals(6, SearchEngine.values().map { it.label }.toSet().size)
        assertTrue(SearchEngine.values().all { it.searchUrl("x").contains("x") })
    }

    @Test
    fun readsSavedEngineNameWithFallback() {
        assertEquals(SearchEngine.BING, SearchEngine.fromName("BING"))
        assertEquals(SearchEngine.GOOGLE, SearchEngine.fromName("nope"))
        assertEquals(SearchEngine.GOOGLE, SearchEngine.fromName(null))
    }
}
