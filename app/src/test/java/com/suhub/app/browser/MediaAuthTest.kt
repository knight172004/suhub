package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAuthTest {

    @Test
    fun capturesOnlyAuthHeadersAndBindsHost() {
        val raw = MediaAuth.capture(
            mapOf(
                "authorization" to "Bearer abc",
                "X-API-Key" to "k1",
                "Cookie" to "sid=secret",
                "Referer" to "https://site.test/page",
                "User-Agent" to "UA",
                "X-Other" to "ignore"
            ),
            "https://cdn.site.test/video.m3u8?token=123"
        )
        val scoped = MediaAuth.decode(raw)!!
        assertEquals("cdn.site.test", scoped.host)
        assertEquals("Bearer abc", scoped.headers["authorization"])
        assertEquals("k1", scoped.headers["X-API-Key"])
        assertFalse(scoped.headers.keys.any { it.equals("Cookie", true) })
        assertFalse(scoped.headers.containsKey("Referer"))
        assertFalse(raw.contains("secret"))
    }

    @Test
    fun headersOnlyGoToCapturedHostOrSubdomains() {
        val raw = MediaAuth.capture(mapOf("Authorization" to "Bearer abc"), "https://cdn.example.com/master.m3u8")
        assertEquals("Bearer abc", MediaAuth.headersFor(raw, "https://cdn.example.com/v.m3u8")["Authorization"])
        assertEquals("Bearer abc", MediaAuth.headersFor(raw, "https://sub.cdn.example.com/v.m3u8")["Authorization"])
        assertTrue(MediaAuth.headersFor(raw, "https://evil.example.net/v.m3u8").isEmpty())
        assertTrue(MediaAuth.headersFor(raw, "https://notcdn.example.com/v.m3u8").isEmpty())
        assertTrue(MediaAuth.headersFor("", "https://cdn.example.com/v.m3u8").isEmpty())
    }

    @Test
    fun dropsBadInputAndStripsLineBreaks() {
        assertTrue(MediaAuth.capture(null, "https://a.test/v").isEmpty())
        assertTrue(MediaAuth.capture(mapOf("Authorization" to "   "), "https://a.test/v").isEmpty())
        assertTrue(MediaAuth.capture(mapOf("Authorization" to "x"), "").isEmpty())
        val raw = MediaAuth.capture(mapOf("Authorization" to "Bearer abc\r\nInjected: 1"), "https://a.test/v")
        val value = MediaAuth.decode(raw)!!.headers.values.first()
        assertFalse(value.contains("\n"))
        assertFalse(value.contains("\r"))
        assertNull(MediaAuth.decode("not json"))
        assertNull(MediaAuth.decode("{}"))
    }
}
