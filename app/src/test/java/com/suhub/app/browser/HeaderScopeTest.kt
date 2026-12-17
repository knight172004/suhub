package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun authHeadersAreScopedToTheirHost() {
        val auth = MediaAuth.capture(
            mapOf(
                "Authorization" to "Bearer secret-token",
                "X-Auth-Token" to "abc",
                "Cookie" to "sid=1",
                "Referer" to "https://site.test/watch",
                "User-Agent" to "Agent"
            ),
            "https://media.site.test/master.m3u8"
        )
        assertTrue(auth.contains("Bearer secret-token"))
        assertFalse(auth.contains("sid=1"))
        val headers = HeaderScope.headers(
            url = "https://media.site.test/v.m3u8",
            referer = "https://site.test/watch",
            userAgent = "Agent",
            cookieHost = "media.site.test",
            cookie = "sid=1",
            defaultUserAgent = "Default",
            authHeaders = auth
        )
        assertEquals("Bearer secret-token", headers["Authorization"])
        assertEquals("abc", headers["X-Auth-Token"])
        val foreign = HeaderScope.headers(
            url = "https://evil.test/v.m3u8",
            referer = "",
            userAgent = "Agent",
            cookieHost = "media.site.test",
            cookie = "sid=1",
            defaultUserAgent = "Default",
            authHeaders = auth
        )
        assertFalse(foreign.containsKey("Authorization"))
        assertFalse(foreign.containsKey("Cookie"))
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
