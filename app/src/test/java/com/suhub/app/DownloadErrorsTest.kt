package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadErrorsTest {

    @Test
    fun cdnRefusalWithRefererIsAccessNotLogin() {
        assertEquals(
            DownloadErrors.ACCESS,
            DownloadErrors.classify("ERROR: unable to download video data: HTTP Error 403: Forbidden", hadReferer = true)
        )
        assertEquals(DownloadErrors.ACCESS, DownloadErrors.classify("HTTP 401", hadReferer = true))
        assertEquals(
            DownloadErrors.HOTLINK,
            DownloadErrors.classify("ERROR: HTTP Error 403: Forbidden hotlink", hadReferer = true)
        )
        assertEquals(
            DownloadErrors.HOTLINK,
            DownloadErrors.classify("ERROR: HTTP Error 403: Forbidden referer mismatch")
        )
    }

    @Test
    fun loginRequiredOnlyForRealLoginAnswers() {
        assertEquals(DownloadErrors.LOGIN, DownloadErrors.classify("HTTP 401"))
        assertEquals(DownloadErrors.LOGIN, DownloadErrors.classify("ERROR: 403 login required"))
        assertEquals(DownloadErrors.ACCESS, DownloadErrors.classify("ERROR: HTTP Error 403: Forbidden"))
    }

    @Test
    fun mapsOtherFailures() {
        assertEquals(DownloadErrors.EXPIRED, DownloadErrors.classify("ERROR: token expired"))
        assertEquals(DownloadErrors.EXPIRED, DownloadErrors.classify("ERROR: HTTP Error 404: Not Found"))
        assertEquals(DownloadErrors.EXPIRED, DownloadErrors.classify("HTTP 410"))
        assertEquals(DownloadErrors.MANIFEST, DownloadErrors.classify("ERROR: Failed to parse manifest"))
        assertEquals(DownloadErrors.UNSUPPORTED, DownloadErrors.classify("ERROR: Unsupported URL: rtsp://x"))
        assertEquals(DownloadErrors.DRM, DownloadErrors.classify("ERROR: This video is DRM protected"))
        assertEquals(DownloadErrors.TIMEOUT, DownloadErrors.classify("socket timed out"))
        assertEquals(DownloadErrors.TIMEOUT, DownloadErrors.classify("anything", timedOut = true))
        assertEquals("Some other failure", DownloadErrors.classify("ERROR: Some other failure"))
        assertEquals(DownloadErrors.FAILED, DownloadErrors.classify(null))
    }

    @Test
    fun messageShowsClassAndEngineLine() {
        val msg = DownloadErrors.message(
            "ERROR: unable to download video data: HTTP Error 403: Forbidden",
            hadReferer = true
        )
        assertEquals("Access denied · unable to download video data: HTTP Error 403: Forbidden", msg)
        assertTrue(msg.contains("Access denied"))
        assertTrue(msg.contains("HTTP Error 403"))
        assertEquals(DownloadErrors.FAILED, DownloadErrors.message(null))
        assertEquals("Some other failure", DownloadErrors.message("ERROR: Some other failure"))
    }

    @Test
    fun shortLineSkipsWarningsAndShortensLongLines() {
        val raw = "WARNING: something\nERROR: " + "x".repeat(200)
        val line = DownloadErrors.shortLine(raw)
        assertTrue(line.startsWith("xxx"))
        assertTrue(line.length <= 140)
        assertEquals(
            "unable to download video data: HTTP Error 403: Forbidden",
            DownloadErrors.shortLine("ERROR: unable to download video data: HTTP Error 403: Forbidden\nmore")
        )
    }
}
