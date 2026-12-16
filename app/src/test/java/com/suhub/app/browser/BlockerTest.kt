package com.suhub.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockerTest {

    private val hosts = Blocker.parseHosts(
        """
        # comment
        doubleclick.net
        googlesyndication.com
        ADS.EXAMPLE.COM
        """.trimIndent()
    )

    @Test
    fun parsesHostListIgnoringCommentsAndCase() {
        assertEquals(3, hosts.size)
        assertTrue(hosts.contains("doubleclick.net"))
        assertTrue(hosts.contains("ads.example.com"))
        assertFalse(hosts.contains("# comment"))
    }

    @Test
    fun matchesHostAndItsSubdomains() {
        assertTrue(Blocker.isBlockedHost("doubleclick.net", hosts))
        assertTrue(Blocker.isBlockedHost("ad.doubleclick.net", hosts))
        assertTrue(Blocker.isBlockedHost("a.b.doubleclick.net", hosts))
        assertFalse(Blocker.isBlockedHost("notdoubleclick.net", hosts))
        assertFalse(Blocker.isBlockedHost("example.com", hosts))
        assertFalse(Blocker.isBlockedHost("", hosts))
    }

    @Test
    fun matchesAdPathsAndQueryParameters() {
        assertTrue(Blocker.matchesPath("https://example.com/ads/banner.js"))
        assertTrue(Blocker.matchesPath("https://example.com/pagead/js/adsbygoogle.js"))
        assertTrue(Blocker.matchesPath("https://example.com/gpt.js"))
        assertTrue(Blocker.matchesPath("https://example.com/video?adunit=42"))
        assertFalse(Blocker.matchesPath("https://example.com/download/file.zip"))
        assertFalse(Blocker.matchesPath("https://example.com/"))
    }

    @Test
    fun shieldOffDisablesBlocking() {
        assertFalse(Blocker.isBlocked("https://ad.doubleclick.net/x", false, hosts))
        assertTrue(Blocker.isBlocked("https://ad.doubleclick.net/x", true, hosts))
    }

    @Test
    fun neverBlocksMediaRequests() {
        assertFalse(Blocker.isBlocked("https://doubleclick.net/video.mp4", true, hosts))
        assertFalse(Blocker.isBlocked("https://example.com/ads/song.mp3", true, hosts))
        assertFalse(Blocker.isBlocked("https://example.com/ads/stream.m3u8", true, hosts))
        assertFalse(Blocker.isBlocked("https://example.com/ads/clip", true, hosts, acceptHeader = "video/mp4"))
    }

    @Test
    fun pathPatternsOnlyApplyToSubresources() {
        assertTrue(Blocker.isBlocked("https://example.com/ads/x.js", true, hosts))
        assertFalse(Blocker.isBlocked("https://example.com/ads/x.js", true, hosts, isMainFrame = true))
        assertTrue(Blocker.isBlocked("https://ad.doubleclick.net/page", true, hosts, isMainFrame = true))
    }
}
