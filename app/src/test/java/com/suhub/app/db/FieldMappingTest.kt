package com.suhub.app.db

import com.suhub.app.HistoryStore
import com.suhub.app.Mode
import com.suhub.app.Playlist
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.browser.BookmarkEntry
import com.suhub.app.browser.HistoryEntry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FieldMappingTest {

    @Before
    fun setUp() {
        FieldCryptoHolder.crypto = FakeCrypto
    }

    @After
    fun tearDown() {
        FieldCryptoHolder.crypto = VaultFieldCrypto
    }

    @Test
    fun queueTaskRoundTripSealsSensitiveColumns() {
        val task = Task(
            id = "t1",
            url = "https://example.com/v",
            mode = Mode.AUDIO,
            formatId = "140",
            title = "A song",
            playlistIndex = 2,
            status = TaskStatus.FAILED,
            progress = 0.42f,
            speed = "1.2MiB/s",
            eta = 90,
            error = "network",
            fileName = "a.mp3",
            sizeBytes = 12345,
            referer = "https://example.com/watch",
            userAgent = "Agent/1",
            cookie = "sid=1",
            cookieHost = "example.com",
            authHeaders = """{"host":"example.com","h":[{"n":"Authorization","v":"Bearer abc"}]}""",
            direct = false,
            fallbackUrl = "https://cdn.example.com/v.mp4",
            audioContainer = "m4a",
            quality = "720p",
            sourceHash = "sha256:" + "a".repeat(64),
            checksum = "ok",
            createdAt = 11L,
            finishedAt = 22L
        )
        val row = task.toEntity(3)
        assertEquals("app", row.lane)
        assertEquals("t1", row.id)
        assertEquals(3, row.position)
        assertTrue(FakeCrypto.sealed(row.url))
        assertTrue(FakeCrypto.sealed(row.title))
        assertTrue(FakeCrypto.sealed(row.fileName))
        assertTrue(FakeCrypto.sealed(row.referer))
        assertTrue(FakeCrypto.sealed(row.userAgent))
        assertTrue(FakeCrypto.sealed(row.cookie))
        assertTrue(FakeCrypto.sealed(row.authHeaders))
        assertEquals("example.com", row.cookieHost)
        assertNotEquals("https://example.com/v", row.url)
        assertEquals(task, row.toTask())
    }

    @Test
    fun emptyColumnsStayEmptyAndUnknownEnumsFallBack() {
        val task = Task(id = "t2", url = "https://example.com/w", mode = Mode.VIDEO)
        val row = task.toEntity(0)
        assertEquals("", row.cookie)
        assertEquals("", row.title)
        assertEquals("https://example.com/w", FakeCrypto.open(row.url))
        assertEquals(task, row.toTask())

        val odd = row.copy(mode = "???", status = "???", audioContainer = "")
        val back = odd.toTask()
        assertEquals(Mode.VIDEO, back?.mode)
        assertEquals(TaskStatus.QUEUED, back?.status)
        assertEquals("mp3", back?.audioContainer)
    }

    @Test
    fun rowsWithoutIdOrUrlAreDropped() {
        val row = Task(id = "t", url = "https://x/y", mode = Mode.VIDEO).toEntity(0)
        assertNull(row.copy(id = "").toTask())
        assertNull(row.copy(url = "").toTask())
    }

    @Test
    fun downloadHistoryAndBrowserRowsRoundTrip() {
        val entry = HistoryStore.Entry("h1", "https://example.com/1", "One", "one.mp4", 11L, 1000L)
        val entryRow = entry.toEntity()
        assertTrue(FakeCrypto.sealed(entryRow.url))
        assertTrue(FakeCrypto.sealed(entryRow.title))
        assertTrue(FakeCrypto.sealed(entryRow.fileName))
        assertEquals(entry, entryRow.toEntry())

        val visit = HistoryEntry("https://a.com/1", "A", 10L)
        val visitRow = visit.toEntity()
        assertEquals(keyHash("https://a.com/1"), visitRow.urlHash)
        assertTrue(FakeCrypto.sealed(visitRow.url))
        assertEquals(visit, visitRow.toEntry())

        val mark = BookmarkEntry("https://c.com/3", "C", 30L)
        val markRow = mark.toEntity()
        assertEquals(keyHash("https://c.com/3"), markRow.urlHash)
        assertTrue(FakeCrypto.sealed(markRow.title))
        assertEquals(mark, markRow.toEntry())
    }

    @Test
    fun keyHashIsStableHexAndUniquePerUrl() {
        assertEquals(keyHash("https://a.com/1"), keyHash("https://a.com/1"))
        assertNotEquals(keyHash("https://a.com/1"), keyHash("https://a.com/2"))
        assertEquals(64, keyHash("x").length)
        assertTrue(keyHash("x").all { it in "0123456789abcdef" })
    }

    @Test
    fun playlistRowsKeepOrderAndItemPositions() {
        val list = listOf(
            Playlist("p1", "Mix", listOf("a", "b", "c"), 10L),
            Playlist("p2", "Empty", emptyList(), 20L)
        )
        val rows = LegacyMigration.playlistRows(list)
        assertEquals(listOf("p1", "p2"), rows.map { it.id })
        assertEquals(listOf(0, 1), rows.map { it.position })
        assertEquals(listOf(10L, 20L), rows.map { it.createdAt })

        val items = LegacyMigration.playlistItemRows(list)
        assertEquals(listOf("a", "b", "c"), items.map { it.taskId })
        assertEquals(listOf(0, 1, 2), items.map { it.position })
        assertTrue(items.all { it.playlistId == "p1" })
    }
}
