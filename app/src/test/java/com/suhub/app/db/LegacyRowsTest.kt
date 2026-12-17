package com.suhub.app.db

import com.suhub.app.HistoryStore
import com.suhub.app.Mode
import com.suhub.app.Playlist
import com.suhub.app.Playlists
import com.suhub.app.QueueCodec
import com.suhub.app.QueueState
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LegacyRowsTest {

    @Before
    fun setUp() {
        FieldCryptoHolder.crypto = FakeCrypto
    }

    @After
    fun tearDown() {
        FieldCryptoHolder.crypto = VaultFieldCrypto
    }

    private fun sampleQueue(): QueueState = QueueState(
        paused = true,
        tasks = listOf(
            Task(
                id = "q1",
                url = "https://example.com/v",
                mode = Mode.VIDEO,
                formatId = "137+140",
                title = "A video",
                status = TaskStatus.DONE,
                progress = 1f,
                fileUri = "content://media/external/video/media/7",
                fileName = "v.mp4",
                sizeBytes = 4200,
                cookie = "sid=abc",
                authHeaders = """{"host":"example.com","h":[{"n":"Authorization","v":"Bearer abc"}]}""",
                referer = "https://example.com/watch",
                userAgent = "Agent/1",
                cookieHost = "example.com",
                direct = true,
                createdAt = 100L,
                finishedAt = 200L
            ),
            Task(
                id = "q2",
                url = "https://example.com/w",
                mode = Mode.AUDIO,
                formatId = "251",
                quality = "mp3",
                status = TaskStatus.QUEUED
            )
        )
    )

    @Test
    fun oldQueueJsonBecomesSealedRowsInOrder() {
        val old = sampleQueue()
        val decoded = QueueCodec.decode(QueueCodec.encode(old))
        assertEquals(old, decoded)

        val rows = LegacyMigration.queueRows(decoded)
        assertEquals(listOf("q1", "q2"), rows.map { it.id })
        assertEquals(listOf(0, 1), rows.map { it.position })
        assertTrue(FakeCrypto.sealed(rows[0].url))
        assertTrue(FakeCrypto.sealed(rows[0].cookie))
        assertTrue(FakeCrypto.sealed(rows[0].authHeaders))
        assertTrue(FakeCrypto.sealed(rows[0].referer))
        assertEquals("sid=abc", FakeCrypto.open(rows[0].cookie))
        assertEquals("example.com", rows[0].cookieHost)

        val restored = QueueState(tasks = rows.mapNotNull { it.toTask() }, paused = decoded.paused)
        assertEquals(old, restored)
    }

    @Test
    fun oldQueueRowsMatchConfigBackOn() {
        val old = sampleQueue()
        val rebuilt = QueueCodec.decode(QueueCodec.encode(QueueState(tasks = LegacyMigration.queueRows(old).mapNotNull { it.toTask() }, paused = old.paused)))
        assertEquals(old.tasks.map { it.id }, rebuilt.tasks.map { it.id })
        assertEquals(old.tasks[1].url, rebuilt.tasks[1].url)
        assertEquals(old.tasks[1].formatId, rebuilt.tasks[1].formatId)
    }

    @Test
    fun oldHistoryJsonBecomesRows() {
        val old = listOf(
            HistoryStore.Entry("h1", "https://example.com/1", "One", "one.mp4", 11L, 1000L),
            HistoryStore.Entry("h2", "https://example.com/2", "Two", "two.mp3", 22L, 2000L)
        )
        val decoded = HistoryStore.decode(HistoryStore.encode(old))
        assertEquals(old, decoded)
        val rows = LegacyMigration.historyRows(decoded)
        assertEquals(listOf("h1", "h2"), rows.map { it.taskId })
        assertTrue(FakeCrypto.sealed(rows[0].url))
        assertTrue(FakeCrypto.sealed(rows[0].title))
        assertTrue(FakeCrypto.sealed(rows[0].fileName))
        assertEquals(old, rows.map { it.toEntry() })
    }

    @Test
    fun oldPlaylistsJsonBecomesRows() {
        val old = listOf(Playlist("p1", "Mix", listOf("a", "b"), 5L))
        val decoded = Playlists.decode(Playlists.encode(old))
        assertEquals(old, decoded)
        assertEquals(listOf("p1"), LegacyMigration.playlistRows(decoded).map { it.id })
        assertEquals(listOf("a", "b"), LegacyMigration.playlistItemRows(decoded).map { it.taskId })
    }

    @Test
    fun oldBrowserJsonBecomesRows() {
        val raw = """{"history":[{"url":"https://a.com/1","title":"A","time":10},{"url":"https://b.com/2","title":"B","time":20}],"bookmarks":[{"url":"https://c.com/3","title":"C","time":30}],"session":[{"url":"https://a.com/1","title":"A"},{"url":"about:blank","title":"bad"}],"sites":["a.com","B.com"]}"""
        val parsed = LegacyMigration.parseBrowser(raw)
        assertEquals(listOf("https://a.com/1", "https://b.com/2"), parsed.history.map { it.url })
        assertEquals(listOf("https://c.com/3"), parsed.bookmarks.map { it.url })
        assertEquals(listOf("https://a.com/1"), parsed.session.map { it.url })
        assertEquals(listOf("a.com", "b.com"), parsed.sites)

        val history = LegacyMigration.lastPerKey(parsed.history) { it.url }
        val historyRows = LegacyMigration.browserHistoryRows(history)
        assertEquals(2, historyRows.size)
        assertTrue(FakeCrypto.sealed(historyRows[0].url))
        assertEquals(history, historyRows.map { it.toEntry() })

        val markRows = LegacyMigration.bookmarkRows(parsed.bookmarks)
        assertEquals(1, markRows.size)
        assertTrue(FakeCrypto.sealed(markRows[0].title))
        assertEquals(parsed.bookmarks[0], markRows[0].toEntry())

        val siteRows = LegacyMigration.siteRows(parsed.sites)
        assertEquals(listOf("a.com", "b.com"), siteRows.sortedBy { it.position }.map { FakeCrypto.open(it.host) })
        assertEquals(keyHash("a.com"), siteRows[0].hostHash)
        assertTrue(FakeCrypto.sealed(siteRows[0].host))

        val sessionRows = LegacyMigration.sessionRows(parsed.session)
        assertEquals(1, sessionRows.size)
        assertEquals(0, sessionRows[0].position)
        assertTrue(FakeCrypto.sealed(sessionRows[0].url))
        assertEquals("https://a.com/1", FakeCrypto.open(sessionRows[0].url))
    }

    @Test
    fun duplicateUrlsKeepTheLastEntry() {
        val list = listOf(
            HistoryStore.Entry("a", "https://x/1", "first", "f1", 1L, 10L),
            HistoryStore.Entry("b", "https://x/2", "b", "f2", 2L, 20L),
            HistoryStore.Entry("a", "https://x/1", "second", "f3", 3L, 30L)
        )
        val kept = LegacyMigration.lastPerKey(list) { it.id }
        assertEquals(listOf("b", "a"), kept.map { it.id })
        assertEquals("second", kept[1].title)
        assertEquals(kept, LegacyMigration.lastPerKey(kept) { it.id })
    }

    @Test
    fun itemsRoundTripThroughHistoryHelper() {
        val list = listOf(
            com.suhub.app.browser.HistoryEntry("https://a.com/1", "A", 10L),
            com.suhub.app.browser.HistoryEntry("https://b.com/2", "B", 20L)
        )
        assertTrue(LegacyMigration.sameHistory(list, list.reversed()))
        val marks = listOf(com.suhub.app.browser.BookmarkEntry("https://c.com/3", "C", 30L))
        assertTrue(LegacyMigration.sameBookmarks(marks, marks))
    }

    @Test
    fun invalidBrowserJsonImportsNothing() {
        val parsed = LegacyMigration.parseBrowser("not json at all")
        assertTrue(parsed.history.isEmpty())
        assertTrue(parsed.bookmarks.isEmpty())
        assertTrue(parsed.session.isEmpty())
        assertTrue(parsed.sites.isEmpty())

        val empty = LegacyMigration.parseBrowser(null)
        assertTrue(empty.history.isEmpty())
        assertTrue(LegacyMigration.siteRows(empty.sites).isEmpty())
    }
}
