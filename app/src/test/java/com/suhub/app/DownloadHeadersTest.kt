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
    fun pageArgsUseCookieJarRefererUserAgentAndScopedAuth() {
        val auth = MediaAuth.capture(
            mapOf("X-Auth-Token" to "abc"),
            "https://www.site.test/watch/1"
        )
        val task = Task(
            id = "t4",
            url = "https://cdn.other.test/v/index.m3u8",
            mode = Mode.VIDEO,
            referer = "https://www.site.test/watch/1",
            userAgent = "SuhubAgent/1",
            cookie = "sid=abc",
            cookieHost = "www.site.test",
            authHeaders = auth
        )
        val jar = "/data/user/0/com.suhub.app/files/cookies/task-t4.cookies.txt"
        val args = DownloadHeaders.pageArgs(task, "https://www.site.test/watch/1", jar)
        assertTrue(args.contains("--user-agent" to "SuhubAgent/1"))
        assertTrue(args.contains("--referer" to "https://www.site.test/watch/1"))
        assertTrue(args.contains("--cookies" to jar))
        assertTrue(args.contains("--add-header" to "X-Auth-Token: abc"))
        assertFalse(args.any { it.second.startsWith("Cookie:") })
        val noJar = DownloadHeaders.pageArgs(task, "https://www.site.test/watch/1", "")
        assertFalse(noJar.any { it.first == "--cookies" })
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

    @Test
    fun commandArgsKeepBooleanFlagsValueLessSoNoTrueReachesTheUrl() {
        val task = Task(
            id = "t5",
            url = "https://cdn.site.test/movie/master.m3u8",
            mode = Mode.VIDEO,
            referer = "https://www.site.test/watch/1",
            userAgent = "SuhubAgent/1"
        )
        val target = DownloadHeaders.Target(task.url, page = false)
        val options = DownloadHeaders.commandArgs(
            task = task,
            target = target,
            cookieFile = "",
            fragments = 6,
            speedLimitKbps = 1024,
            stream = true,
            ffmpegReady = false
        )
        val hlsFlags = options.filter { it.first.startsWith("--hls-prefer") }
        assertEquals(1, hlsFlags.size)
        assertEquals("--hls-prefer-native", hlsFlags[0].first)
        assertTrue(hlsFlags[0].second == null)
        assertTrue(options.none { it.second == "true" || it.second == "false" })
        // What yt-dlp sees: the URL first, then each flag alone and each valued option as a pair.
        val tokens = ArrayList<String>()
        tokens.add(target.url)
        for ((key, value) in options) {
            tokens.add(key)
            if (value != null) tokens.add(value)
        }
        assertEquals(target.url, tokens.first())
        assertFalse(tokens.contains("true"))
        assertTrue(tokens.contains("--hls-prefer-native"))
        assertTrue(tokens.contains("--retries"))
        assertTrue(tokens.contains("3"))
    }

    @Test
    fun ffmpegPreferenceIsAlsoAValueLessFlag() {
        val task = Task(id = "t6", url = "https://cdn.site.test/live.m3u8", mode = Mode.VIDEO)
        val options = DownloadHeaders.commandArgs(
            task = task,
            target = DownloadHeaders.Target(task.url, page = false),
            cookieFile = "",
            fragments = 1,
            speedLimitKbps = 0,
            stream = true,
            ffmpegReady = true
        )
        assertTrue(options.contains("--hls-prefer-ffmpeg" to null))
        assertTrue(options.none { it.second == "true" })
        assertFalse(options.any { it.first == "--concurrent-fragments" })
    }

    @Test
    fun pageFirstDownloadPassesThePageUrlThenTheMediaUrl() {
        val task = Task(
            id = "t7",
            url = "https://cdn.site.test/movie/master.m3u8",
            mode = Mode.VIDEO,
            referer = "https://www.site.test/watch/1"
        )
        val targets = DownloadHeaders.engineTargets(task)
        assertEquals(2, targets.size)
        assertEquals(DownloadHeaders.Target("https://www.site.test/watch/1", page = true), targets[0])
        assertEquals(DownloadHeaders.Target("https://cdn.site.test/movie/master.m3u8", page = false), targets[1])
    }

    @Test
    fun chosenFormatOrNoPageSkipsThePageFirstAttempt() {
        val chosen = Task(
            id = "t8",
            url = "https://cdn.site.test/movie/master.m3u8",
            mode = Mode.VIDEO,
            formatId = "137+140",
            referer = "https://www.site.test/watch/1"
        )
        val targets = DownloadHeaders.engineTargets(chosen)
        assertEquals(1, targets.size)
        assertEquals(chosen.url, targets[0].url)
        assertFalse(targets[0].page)
        val noPage = Task(id = "t9", url = "https://www.site.test/video/1", mode = Mode.VIDEO)
        val plain = DownloadHeaders.engineTargets(noPage)
        assertEquals(listOf(DownloadHeaders.Target(noPage.url, page = false)), plain)
    }
}
