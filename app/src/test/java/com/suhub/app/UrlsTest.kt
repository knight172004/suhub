package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlsTest {

    @Test
    fun acceptsPlainAndHttpsLinks() {
        assertTrue(Urls.isUrl("https://example.com/watch?v=1"))
        assertTrue(Urls.isUrl("http://example.com"))
        assertFalse(Urls.isUrl("example.com/watch"))
        assertFalse(Urls.isUrl("ftp://example.com/file"))
        assertFalse(Urls.isUrl(""))
    }

    @Test
    fun rejectsLinksWithoutHost() {
        assertFalse(Urls.isUrl("https://"))
        assertFalse(Urls.isUrl("https:///path"))
        assertFalse(Urls.isUrl("https://."))
    }

    @Test
    fun firstFindsLinkInsideSharedText() {
        val shared = "Look at this https://youtu.be/abc123 and also https://example.com/x"
        assertEquals("https://youtu.be/abc123", Urls.first(shared))
    }

    @Test
    fun allDedupesAndCleansTrailingPunctuation() {
        val text = "(https://a.com/x), https://a.com/x. https://b.com/y"
        assertEquals(listOf("https://a.com/x", "https://b.com/y"), Urls.all(text))
    }

    @Test
    fun noLinkReturnsNull() {
        assertNull(Urls.first("just some text"))
        assertNull(Urls.first(null))
        assertEquals(emptyList<String>(), Urls.all(null))
    }
}
