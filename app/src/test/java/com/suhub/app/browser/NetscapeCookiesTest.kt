package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetscapeCookiesTest {

    @Test
    fun parsesCookieHeaderPairs() {
        assertEquals(listOf("sid" to "abc", "lang" to "en"), NetscapeCookies.parseHeader("sid=abc; lang=en"))
        assertEquals(listOf("token" to "a=b"), NetscapeCookies.parseHeader("token=a=b; ; bad"))
        assertTrue(NetscapeCookies.parseHeader("").isEmpty())
    }

    @Test
    fun buildsNetscapeLinesWithDottedDomains() {
        val body = NetscapeCookies.build(
            listOf(
                "www.site.test" to "sid=abc; lang=en",
                "site.test" to "theme=dark",
                "www.site.test" to "sid=second"
            )
        )
        assertTrue(body.startsWith("# Netscape HTTP Cookie File"))
        assertTrue(body.contains(".www.site.test\tTRUE\t/\tFALSE\t0\tsid\tabc"))
        assertTrue(body.contains(".www.site.test\tTRUE\t/\tFALSE\t0\tlang\ten"))
        assertTrue(body.contains(".site.test\tTRUE\t/\tFALSE\t0\ttheme\tdark"))
        assertEquals(3, body.lines().count { it.isNotBlank() && !it.startsWith("#") })
        assertTrue(NetscapeCookies.build(emptyList()).isEmpty())
        assertTrue(NetscapeCookies.build(listOf("host.test" to " ")).isEmpty())
    }

    @Test
    fun addressesAreNotDotted() {
        val body = NetscapeCookies.build(listOf("127.0.0.1" to "a=1"))
        assertTrue(body.contains("127.0.0.1\tFALSE\t/\tFALSE\t0\ta\t1"))
    }

    @Test
    fun hostsIncludeTargetAndPageChains() {
        val hosts = NetscapeCookies.hostsFor("https://cdn.other.test/v.m3u8", "https://www.site.test/watch")
        assertTrue(hosts.containsAll(listOf("cdn.other.test", "other.test", "www.site.test", "site.test")))
    }
}
