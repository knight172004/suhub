package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Test

class RestrictNamesTest {
    @Test
    fun safeNamesAreKeptAsTheyAre() {
        assertEquals("my-video_1080p.mp4", Templates.restrict("my-video_1080p.mp4"))
        assertEquals("no_ext_name", Templates.restrict("no_ext_name"))
    }

    @Test
    fun spacesAndSymbolsCollapseIntoOneUnderscore() {
        assertEquals("My_Video_1080p.mp4", Templates.restrict("My Video (1080p)!.mp4"))
        assertEquals("a_b_c_d_e.mp4", Templates.restrict("a/b:c*d?e.mp4"))
        assertEquals("spaced_name.mp4", Templates.restrict("  spaced  name .mp4"))
    }

    @Test
    fun nonLatinTitlesFallBackToSuhubAndKeepTheExtension() {
        assertEquals("suhub.mp4", Templates.restrict("فيديو.mp4"))
        assertEquals("suhub.mkv", Templates.restrict("ترجمة عربية.mkv"))
        assertEquals("suhub", Templates.restrict("???"))
    }

    @Test
    fun previewFollowsTheSwitch() {
        val plain = Templates.preview("{title}.{ext}", title = "My Video", ext = "mp4")
        assertEquals("My Video.mp4", plain)
        val limited = Templates.preview("{title}.{ext}", title = "My Video", ext = "mp4", restricted = true)
        assertEquals("My_Video.mp4", limited)
    }
}
