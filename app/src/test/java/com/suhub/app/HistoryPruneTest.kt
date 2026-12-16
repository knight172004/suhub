package com.suhub.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPruneTest {
    private fun entry(id: String, time: Long) =
        HistoryStore.Entry(id = id, url = "https://x/$id", title = id, fileName = id, sizeBytes = 1, time = time)

    @Test
    fun prunedDropsEntriesOlderThanTheAgeLimit() {
        val now = 1_800_000_000_000L
        val day = 24L * 60L * 60L * 1000L
        val entries = listOf(
            entry("old", now - HistoryStore.MAX_AGE_MS - day),
            entry("edge", now - HistoryStore.MAX_AGE_MS),
            entry("recent", now - day),
            entry("newest", now)
        )
        val kept = HistoryStore.pruned(entries, now)
        assertEquals(listOf("edge", "recent", "newest"), kept.map { it.id })
        assertTrue(HistoryStore.MAX_AGE_MS > 0)
    }

    @Test
    fun prunedKeepsEverythingWhenNothingExpired() {
        val now = 1_800_000_000_000L
        val entries = listOf(entry("a", now - 1000L), entry("b", now - 2000L))
        assertEquals(entries, HistoryStore.pruned(entries, now))
    }
}
