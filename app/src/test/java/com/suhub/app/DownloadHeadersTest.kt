package com.suhub.app

import com.suhub.app.browser.MediaAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadHeadersTest {

    @Test
    fun buildsYtdlpHeaderArgsWithHostScopedCookieAndAuth() {
        val auth = MediaAuth.capture(
            mapOf(
                "Authorization" to "Bearer token-1",
                "X-Auth-Token" to "abc",
                "Cookie" to "leak=1"
            ),
            "https://cdn.site.test/v/index.m3u8"
        )
        val task = Task(
            id = "t1",
            url = "https://cdn.site.test/v/index.m3u8",
            mode = Mode.VIDEO,
            referer = "https://www.site.test/watch/1",
            userAgent = "SuhubAgent/1",
            cookie = "sid=abc; lang=en",
            cookieHost = "site.test",
            authHeaders = auth
        )
        val args = DownloadHeaders.ytdlpArgs(task)
        assertTrue(args.contains("--user-agent" to "SuhubAgent/1"))
        assertTrue(args.contains("--referer" to "https://www.site.test/watch/1"))
        assertTrue(args.contains("--add-header" to "Cookie: sid=abc; lang=en"))
        assertTrue(args.contains("--add-header" to "Authorization: Bearer token-1"))
        assertTrue(args.contains("--add-header" to "X-Auth-Token: abc"))
        assertEquals(5, args.size)
    }

    @Test
    fun hostScopingDropsCookieAndAuthForAnotherHost() {
        val auth = MediaAuth.capture(
            mapOf("Authorization" to "Bearer token-1"),
            "https://cdn.site.test/v/index.m3u8"
        )
        val task = Task(
            id = "t2",
            url = "https://other.test/v/index.m3u8",
            mode = Mode.VIDEO,
            referer = "https://www.site.test/watch/1",
            userAgent = "SuhubAgent/1",
            cookie = "sid=abc",
            cookieHost = "site.test",
            authHeaders = auth
        )
        val args = DownloadHeaders.ytdlpArgs(task)
        assertFalse(args.any { it.second.startsWith("Cookie:") })
        assertFalse(args.any { it.second.startsWith("Authorization:") })
        assertTrue(args.contains("--add-header" to "Cookie: sid=abc") == false)
    }

    @Test
    fun hostMatchesParentDomainCookieToMediaSubdomain() {
        val task = Task(
            id = "t3",
            url = "https://v1.site.test/v.m3u8",
            mode = Mode.VIDEO,
            userAgent = "SuhubAgent/1",
            cookie = "sid=abc",
            cookieHost = "site.test"
        )
        val args = DownloadHeaders.ytdlpArgs(task)
        assertTrue(args.contains("--add-header" to "Cookie: sid=abc"))
    }
}
