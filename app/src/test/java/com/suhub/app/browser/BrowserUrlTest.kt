package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlTest {

    @Test
    fun hostIsLowercaseWithoutPortOrUserInfo() {
        assertEquals("example.com", BrowserUrl.hostOf("https://user:pass@Example.COM:443/path?q=1"))
        assertEquals("sub.example.com", BrowserUrl.hostOf("http://sub.example.com"))
        assertEquals("", BrowserUrl.hostOf(""))
        assertEquals("", BrowserUrl.hostOf(null))
    }

    @Test
    fun recognizesTypedUrlsAndSearchTerms() {
        assertTrue(BrowserUrl.looksLikeUrl("example.com"))
        assertTrue(BrowserUrl.looksLikeUrl("sub.example.com/watch?v=1"))
        assertTrue(BrowserUrl.looksLikeUrl("https://example.com"))
        assertTrue(BrowserUrl.looksLikeUrl("localhost:8080"))
        assertFalse(BrowserUrl.looksLikeUrl("hello world"))
        assertFalse(BrowserUrl.looksLikeUrl("how to cook rice"))
        assertFalse(BrowserUrl.looksLikeUrl("3.14"))
        assertFalse(BrowserUrl.looksLikeUrl("ftp://example.com/file"))
        assertFalse(BrowserUrl.looksLikeUrl(""))
    }

    @Test
    fun normalizesInputToUrlOrSearch() {
        assertEquals("https://example.com", BrowserUrl.normalizeInput("example.com", SearchEngine.GOOGLE))
        assertEquals("http://example.com/x", BrowserUrl.normalizeInput("http://example.com/x", SearchEngine.GOOGLE))
        assertEquals(
            "https://www.google.com/search?q=how%20to%20cook%20rice",
            BrowserUrl.normalizeInput("  how to cook rice ", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://duckduckgo.com/?q=cats",
            BrowserUrl.normalizeInput("cats", SearchEngine.DUCKDUCKGO)
        )
        assertEquals("", BrowserUrl.normalizeInput("   ", SearchEngine.GOOGLE))
    }

    @Test
    fun displayUrlShowsTidyHostAndPath() {
        assertEquals("example.com/path/page", BrowserUrl.displayUrl("https://www.example.com/path/page?x=1#top"))
        assertEquals("example.com", BrowserUrl.displayUrl("https://www.example.com/"))
        assertEquals("example.com", BrowserUrl.displayUrl("http://example.com"))
        assertEquals("sub.example.com/a", BrowserUrl.displayUrl("http://sub.example.com:8080/a/"))
        assertEquals("example.com/docs", BrowserUrl.displayUrl("https://example.com/docs?tab=2"))
        assertEquals("", BrowserUrl.displayUrl(null))
    }

    @Test
    fun pageKeyNormalizesSchemeHostAndTrailingSlash() {
        assertEquals("https://example.com/Path", BrowserUrl.pageKey("HTTPS://Example.com/Path/#frag"))
        assertEquals("https://example.com", BrowserUrl.pageKey("https://example.com/"))
        assertEquals("", BrowserUrl.pageKey(null))
    }

    @Test
    fun sameHostComparesHostsOnly() {
        assertTrue(BrowserUrl.sameHost("https://a.com/x", "http://a.com/y"))
        assertFalse(BrowserUrl.sameHost("https://a.com/x", "https://b.com/x"))
        assertFalse(BrowserUrl.sameHost("", ""))
    }
}
