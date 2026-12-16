package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorLogTest {

    @Test
    fun trimKeepsTheNewestLinesWithinTheLineCap() {
        val lines = (1..10).map { "line $it" }
        val kept = ErrorLog.trim(lines, maxLines = 3, maxChars = 1000)
        assertEquals(listOf("line 8", "line 9", "line 10"), kept)
    }

    @Test
    fun trimDropsTheOldestLinesFirstWhenOverTheCharCap() {
        val lines = listOf("aaaaaaaaaa", "bbbbbbbbbb", "cccccccccc", "dddddddddd")
        val kept = ErrorLog.trim(lines, maxLines = 100, maxChars = 23)
        assertEquals(listOf("cccccccccc", "dddddddddd"), kept)
    }

    @Test
    fun trimAlwaysKeepsTheNewestLineEvenWhenItIsLongerThanTheCap() {
        val long = "x".repeat(200)
        val kept = ErrorLog.trim(listOf("old", long), maxLines = 10, maxChars = 50)
        assertEquals(listOf(long), kept)
    }

    @Test
    fun appendStopsAtTheLineCap() {
        var lines = emptyList<String>()
        for (i in 1..(ErrorLog.MAX_LINES + 25)) {
            lines = ErrorLog.append(lines, "entry $i")
        }
        assertEquals(ErrorLog.MAX_LINES, lines.size)
        assertEquals("entry 26", lines.first())
        assertEquals("entry ${ErrorLog.MAX_LINES + 25}", lines.last())
    }

    @Test
    fun appendStaysUnderTheCharCap() {
        var lines = emptyList<String>()
        for (i in 1..400) {
            lines = ErrorLog.append(lines, "entry number $i " + "z".repeat(300))
        }
        val total = lines.sumOf { it.length + 1 }
        assertTrue("log grew to $total chars", total <= ErrorLog.MAX_CHARS)
        assertTrue(lines.isNotEmpty())
    }

    @Test
    fun sanitizeCutsQueryAndFragmentOffLinks() {
        assertEquals(
            "failed https://example.com/video then stopped",
            ErrorLog.sanitize("failed https://example.com/video?token=abc&sig=1 then stopped")
        )
        assertEquals("https://example.com/page", ErrorLog.sanitize("https://example.com/page#part"))
        assertEquals("plain text stays", ErrorLog.sanitize("plain text stays"))
    }

    @Test
    fun formatCarriesTimeTagAndOneLineMessage() {
        val line = ErrorLog.format(1_766_000_000_000L, "download", "line one\nline two https://a.com/x?k=1")
        assertTrue(line.contains(" download: "))
        assertTrue(line.contains("line one line two"))
        assertFalse(line.contains("k=1"))
        assertFalse(line.contains("\n"))
    }

    @Test
    fun describeNamesTheThrowableType() {
        val described = ErrorLog.describe(RuntimeException("boom"))
        assertTrue(described.contains("RuntimeException"))
        assertTrue(described.contains("boom"))
    }
}
