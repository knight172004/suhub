package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyWipeTest {
    private fun full() = WipeInput(
        historyEntries = 12,
        cookieHosts = 4,
        cacheBytes = 2L * 1024L * 1024L,
        offlinePages = 3,
        offlineBytes = 500L * 1024L,
        errorLines = 7
    )

    @Test
    fun decisionListHasEveryCategoryOnceInFixedOrder() {
        val items = Privacy.items(full())
        assertEquals(
            listOf("history", "cookies", "cache", "offline", "error_log"),
            items.map { it.id }
        )
        assertTrue(items.all { it.clears })
    }

    @Test
    fun itemsWithSomethingToClearComeBeforeEmptyOnes() {
        val input = WipeInput(
            historyEntries = 0,
            cookieHosts = 2,
            cacheBytes = 0L,
            offlinePages = 1,
            offlineBytes = 4096L,
            errorLines = 0
        )
        val items = Privacy.items(input)
        assertEquals(listOf("cookies", "offline", "history", "cache", "error_log"), items.map { it.id })
        val clearingCount = items.count { it.clears }
        assertTrue(items.take(clearingCount).all { it.clears })
        assertTrue(items.drop(clearingCount).none { it.clears })
        assertEquals(listOf("cookies", "offline"), Privacy.toClear(input).map { it.id })
    }

    @Test
    fun detailsDescribeWhatEachRowWillRemove() {
        val items = Privacy.items(full()).associateBy { it.id }
        assertEquals("12 entries", items["history"]?.detail)
        assertEquals("Cookies for 4 sites", items["cookies"]?.detail)
        assertEquals("2.0 MB", items["cache"]?.detail)
        assertEquals("3 pages · 500 KB", items["offline"]?.detail)
        assertEquals("7 lines", items["error_log"]?.detail)
    }

    @Test
    fun singularLabelsAndEmptyDetails() {
        val input = WipeInput(1, 1, 0L, 1, 1024L, 1)
        val items = Privacy.items(input).associateBy { it.id }
        assertEquals("1 entry", items["history"]?.detail)
        assertEquals("Cookies for 1 site", items["cookies"]?.detail)
        assertEquals("Nothing to clear", items["cache"]?.detail)
        assertFalse(items["cache"]?.clears ?: true)
        assertEquals("1 page · 1 KB", items["offline"]?.detail)
        assertEquals("1 line", items["error_log"]?.detail)
    }

    @Test
    fun emptySnapshotClearsNothing() {
        val input = WipeInput(0, 0, 0L, 0, 0L, 0)
        val items = Privacy.items(input)
        assertEquals(5, items.size)
        assertTrue(items.none { it.clears })
        assertTrue(Privacy.toClear(input).isEmpty())
        assertTrue(items.all { it.detail == "Nothing to clear" })
        assertEquals(0L, Privacy.totalBytes(input))
    }

    @Test
    fun totalBytesAddsCacheAndOfflinePages() {
        assertEquals(2L * 1024L * 1024L + 500L * 1024L, Privacy.totalBytes(full()))
    }
}
