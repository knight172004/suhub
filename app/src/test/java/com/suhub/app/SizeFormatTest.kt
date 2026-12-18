package com.suhub.app

import com.suhub.app.browser.MediaClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeFormatTest {
    @Test
    fun sizeUnitsComeAfterTheNumber() {
        assertEquals("0 B", Files.human(0L))
        assertEquals("512 B", Files.human(512L))
        assertEquals("250.1 MB", Files.human((250.1 * 1024.0 * 1024.0).toLong()))
        assertEquals("31.68 GB", Files.human((31.68 * 1024.0 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun octetStreamLinksCountAsDownloadsWithoutExtension() {
        assertTrue(MediaClassifier.isDirectFile("https://cdn.example.test/get?id=78", null, "application/octet-stream"))
        assertTrue(MediaClassifier.isDirectFile("https://cdn.example.test/file", "attachment; filename=\"video.bin\"", "text/plain"))
        assertFalse(MediaClassifier.isDirectFile("https://cdn.example.test/watch?v=1", null, "text/html; charset=utf-8"))
    }
}
