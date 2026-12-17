package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class CookieJarScopeTest {
    @Test
    fun looksUpExactHostThenParents() {
        assertEquals(
            listOf("v1.a.example.com", "a.example.com", "example.com"),
            HeaderScope.lookupHosts("V1.a.Example.com")
        )
        assertEquals(listOf("example.com"), HeaderScope.lookupHosts("example.com"))
    }

    @Test
    fun mergesCookiesWithExactHostTakingPriority() {
        val merged = HeaderScope.mergeCookies(
            listOf("sid=exact; lang=en", "sid=parent; theme=dark", "extra=1")
        )
        assertEquals("sid=exact; lang=en; theme=dark; extra=1", merged)
    }
}
