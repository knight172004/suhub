package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplatesTest {

    @Test
    fun defaultPatternAndNormalize() {
        assertEquals("{title}.{ext}", Templates.DEFAULT)
        assertEquals(Templates.DEFAULT, Templates.normalize(null))
        assertEquals(Templates.DEFAULT, Templates.normalize("   "))
        assertEquals("{title} - {channel}.{ext}", Templates.normalize("  {title} - {channel}.{ext} "))
    }

    @Test
    fun livePreviewFillsEveryPlaceholder() {
        val name = Templates.preview(
            pattern = "{channel} - {title} ({quality}) [{index}].{ext}",
            title = "My video",
            channel = "Fares",
            quality = "1080p",
            ext = "mp4",
            date = "2026-12-16",
            index = 3
        )
        assertEquals("Fares - My video (1080p) [03].mp4", name)
    }

    @Test
    fun previewUsesDatePlaceholder() {
        val name = Templates.preview(
            pattern = "{title}_{date}.{ext}",
            title = "Clip",
            ext = "mkv",
            date = "2026-12-16"
        )
        assertEquals("Clip_2026-12-16.mkv", name)
    }

    @Test
    fun sanitizeRemovesIllegalCharacters() {
        assertEquals("a_b_c_d_e_f_g_h_i", Templates.sanitize("a/b:c*d?e\"f<g>h|i"))
        assertEquals("a_b", Templates.sanitize("a\\b"))
        assertEquals("trimmed", Templates.sanitize("  trimmed... "))
        assertEquals("___", Templates.sanitize("///"))
        assertEquals("suhub", Templates.sanitize("   "))
    }

    @Test
    fun previewIsSanitized() {
        val name = Templates.preview("{title}.{ext}", title = "A/B: test?", ext = "mp4")
        assertEquals("A_B_ test_.mp4", name)
    }

    @Test
    fun ytdlpTemplateKeepsDynamicTitleAndExtension() {
        val pattern = Templates.toYtdlp("{title} [{quality}] {channel}.{ext}", "720p", "2026-12-16", 7)
        assertEquals("%(title).120B [720p] %(uploader).60B.%(ext)s", pattern)
    }

    @Test
    fun ytdlpTemplateExpandsDateAndIndex() {
        val pattern = Templates.toYtdlp("{index} - {title} {date}.{ext}", "audio", "2026-12-16", 12)
        assertEquals("12 - %(title).120B 2026-12-16.%(ext)s", pattern)
    }

    @Test
    fun validationAndIndexLabels() {
        assertTrue(Templates.isValid("{title}.{ext}"))
        assertTrue(Templates.isValid("{title}"))
        assertTrue(Templates.isValid("{channel}.{ext}"))
        assertFalse(Templates.isValid("{channel}"))
        assertEquals("01", Templates.indexLabel(1))
        assertEquals("09", Templates.indexLabel(9))
        assertEquals("10", Templates.indexLabel(10))
        assertEquals("01", Templates.indexLabel(0))
    }
}
