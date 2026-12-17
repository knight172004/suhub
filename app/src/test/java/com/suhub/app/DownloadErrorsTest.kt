package com.suhub.app

import com.suhub.app.browser.MediaDetect
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadErrorsTest {

    @Test
    fun mapsRealFailuresToSpecificStatuses() {
        assertEquals(MediaDetect.REFUSE_AUTH, DownloadErrors.message("HTTP 401"))
        assertEquals(MediaDetect.REFUSE_AUTH, DownloadErrors.message("ERROR: HTTP Error 403: Forbidden"))
        assertEquals(MediaDetect.REFUSE_AUTH, DownloadErrors.message("ERROR: 403 login required"))
        assertEquals(MediaDetect.REFUSE_ACCESS, DownloadErrors.message("ERROR: HTTP Error 403: Forbidden hotlink"))
        assertEquals(MediaDetect.REFUSE_EXPIRED, DownloadErrors.message("ERROR: token expired"))
        assertEquals(MediaDetect.REFUSE_EXPIRED, DownloadErrors.message("ERROR: HTTP Error 404: Not Found"))
        assertEquals(MediaDetect.REFUSE_EXPIRED, DownloadErrors.message("HTTP 410"))
        assertEquals(MediaDetect.REFUSE_MANIFEST, DownloadErrors.message("ERROR: Failed to parse manifest"))
        assertEquals(MediaDetect.REFUSE_UNSUPPORTED, DownloadErrors.message("ERROR: Unsupported URL: rtsp://x"))
        assertEquals(MediaDetect.REFUSE_DRM, DownloadErrors.message("ERROR: This video is DRM protected"))
        assertEquals("Connection timed out", DownloadErrors.message("socket timed out"))
        assertEquals("Connection timed out", DownloadErrors.message("anything", timedOut = true))
        assertEquals("Some other failure", DownloadErrors.message("ERROR: Some other failure"))
        assertEquals("Download failed", DownloadErrors.message(null))
    }
}
