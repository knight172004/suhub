package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HeaderScopeTest {

    @Test
    fun cookieGoesOnlyToScopedHost() {
        val cookie = "sid=abc; lang=en"
        assertEquals(cookie, HeaderScope.cookieFor("example.com", "https://example.com/video.mp4", cookie))
        assertEquals(cookie, HeaderScope.cookieFor("example.com", "https://cdn.example.com/video.mp4", cookie))
        assertEquals("", HeaderScope.cookieFor("example.com", "https://evil.com/video.mp4", cookie))
        assertEquals("", HeaderScope.cookieFor("example.com", "https://notexample.com/video.mp4", cookie))
        assertEquals("", HeaderScope.cookieFor("", "https://example.com/video.mp4", cookie))
        assertEquals("", HeaderScope.cookieFor("example.com", "https://example.com/video.mp4", ""))
    }

    @Test
    fun headersCarryRefererUserAgentAndScopedCookie() {
        val headers = HeaderScope.headers(
            url = "https://cdn.example.com/v.mp4",
            referer = "https://example.com/watch",
            userAgent = "TestAgent",
            cookieHost = "example.com",
            cookie = "sid=1",
            defaultUserAgent = "DefaultAgent"
        )
        assertEquals("TestAgent", headers["User-Agent"])
        assertEquals("https://example.com/watch", headers["Referer"])
        assertEquals("sid=1", headers["Cookie"])
    }

    @Test
    fun headersFallBackToDefaultUserAgentAndDropForeignCookie() {
        val headers = HeaderScope.headers(
            url = "https://other.com/v.mp4",
            referer = "",
            userAgent = "",
            cookieHost = "example.com",
            cookie = "sid=1",
            defaultUserAgent = "DefaultAgent"
        )
        assertEquals("DefaultAgent", headers["User-Agent"])
        assertFalse(headers.containsKey("Referer"))
        assertFalse(headers.containsKey("Cookie"))
    }
}
