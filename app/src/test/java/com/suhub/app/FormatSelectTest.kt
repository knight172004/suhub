package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatSelectTest {
    @Test
    fun videoSelectorSkipsImagesAndRequiresVideoCodec() {
        val s = FormatSelect.selector(audio = false, custom = null)
        assertTrue(s.contains("[ext!=webp]"))
        assertTrue(s.contains("[ext!=jpg]"))
        assertTrue(s.contains("[ext!=png]"))
        assertTrue(s.contains("[vcodec!=none]"))
        assertTrue(s.startsWith("bestvideo"))
        assertFalse(s.contains("bv*+ba/b"))
    }

    @Test
    fun audioSelectorSkipsImages() {
        val s = FormatSelect.selector(audio = true, custom = null)
        assertTrue(s.startsWith("bestaudio"))
        assertTrue(s.contains("[ext!=webp]"))
        assertFalse(s.contains("bestvideo"))
    }

    @Test
    fun customFormatWinsWhenGiven() {
        assertEquals("137+140", FormatSelect.selector(audio = false, custom = " 137+140 "))
        assertEquals(FormatSelect.AUDIO, FormatSelect.selector(audio = true, custom = "  "))
    }

    @Test
    fun imageExtensionsRecognised() {
        assertTrue(FormatSelect.isImageExt("webp"))
        assertTrue(FormatSelect.isImageExt("JPG"))
        assertFalse(FormatSelect.isImageExt("mp4"))
        assertFalse(FormatSelect.isImageExt(null))
    }

    @Test
    fun streamLinksRecognised() {
        assertTrue(FormatSelect.isStream("https://cdn.example/index-v1-a1.m3u8?t=abc"))
        assertTrue(FormatSelect.isStream("https://cdn.example/manifest.mpd?token=1"))
        assertFalse(FormatSelect.isStream("https://cdn.example/video.mp4"))
        assertFalse(FormatSelect.isStream(null))
    }

    @Test
    fun webpGenericErrorIsImageOnlyAndRefused() {
        val raw = "ERROR: [generic] Unable to download webp: HTTP Error 403: Forbidden"
        assertTrue(FormatSelect.isImageOnlyError(raw))
        assertEquals(listOf("webp"), FormatSelect.mentionedImages(raw))
        val msg = FormatSelect.refusalMessage(raw)
        assertTrue(msg.startsWith("No downloadable video variant"))
        assertTrue(msg.contains("webp"))
    }

    @Test
    fun requestedFormatAndNoVideoFormatsAreImageOnly() {
        assertTrue(FormatSelect.isImageOnlyError("ERROR: Requested format is not available. Use --list-formats"))
        assertTrue(FormatSelect.isImageOnlyError("ERROR: No video formats found!"))
        assertFalse(FormatSelect.isImageOnlyError("ERROR: HTTP Error 403: Forbidden"))
        assertFalse(FormatSelect.isImageOnlyError(null))
    }

    @Test
    fun refusalIncludesGivenVariants() {
        val msg = FormatSelect.refusalMessage("x", listOf("image/webp 1080", "image/jpg 720"))
        assertTrue(msg.contains("image/webp 1080"))
        assertTrue(msg.contains("image/jpg 720"))
    }

    @Test
    fun errorsClassifyImageOnlyAsNoVariantNotAccessDenied() {
        val raw = "ERROR: [generic] Unable to download webp: HTTP Error 403: Forbidden"
        assertEquals(DownloadErrors.NO_VARIANT, DownloadErrors.classify(raw, hadReferer = true))
        val msg = DownloadErrors.message(raw, hadReferer = true)
        assertTrue(msg.startsWith(DownloadErrors.NO_VARIANT))
        assertFalse(msg.startsWith(DownloadErrors.ACCESS))
    }

    @Test
    fun hlsDownloaderPreferenceIsAStandaloneFlag() {
        assertEquals("--hls-prefer-ffmpeg", FormatSelect.hlsPreferArg(true))
        assertEquals("--hls-prefer-native", FormatSelect.hlsPreferArg(false))
        assertFalse(FormatSelect.hlsPreferArg(true).contains("true"))
    }
}
