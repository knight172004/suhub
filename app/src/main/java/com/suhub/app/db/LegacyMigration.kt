package com.suhub.app.db

import androidx.room.withTransaction
import com.suhub.app.HistoryStore
import com.suhub.app.Playlist
import com.suhub.app.Playlists
import com.suhub.app.QueueCodec
import com.suhub.app.QueueState
import com.suhub.app.Vault
import com.suhub.app.browser.BookmarkEntry
import com.suhub.app.browser.BrowserCodec
import com.suhub.app.browser.HistoryEntry
import com.suhub.app.browser.SessionTab
import java.io.File
import org.json.JSONObject

/** Pure helpers for the one-time import of the old JSON stores. */
object LegacyMigration {
    const val FILE_QUEUE = "queue.json"
    const val FILE_HISTORY = "history.json"
    const val FILE_PLAYLISTS = "playlists.json"
    const val FILE_BROWSER = "browser.json"
    const val MARKER = "legacy_v1:"

    data class LegacyBrowser(
        val history: List<HistoryEntry>,
        val bookmarks: List<BookmarkEntry>,
        val session: List<SessionTab>,
        val sites: List<String>
    )

    fun parseBrowser(raw: String?): LegacyBrowser {
        val root = try {
            if (raw.isNullOrBlank()) JSONObject() else JSONObject(raw)
        } catch (_: Throwable) {
            JSONObject()
        }
        return LegacyBrowser(
            history = BrowserCodec.parseHistory(root),
            bookmarks = BrowserCodec.parseBookmarks(root),
            session = BrowserCodec.parseSession(root),
            sites = BrowserCodec.parseSites(root)
        )
    }

    /** Keeps the last entry for each key, matching the old stores' replace-on-same-key behaviour. */
    fun <T> lastPerKey(list: List<T>, key: (T) -> String): List<T> {
        val lastIndex = HashMap<String, Int>()
        list.forEachIndexed { index, item -> lastIndex[key(item)] = index }
        return list.filterIndexed { index, item -> lastIndex[key(item)] == index }
    }

    fun sameHistory(a: List<HistoryEntry>, b: List<HistoryEntry>): Boolean =
        a.sortedWith(compareBy<HistoryEntry>({ it.time }, { it.url }, { it.title })) ==
            b.sortedWith(compareBy<HistoryEntry>({ it.time }, { it.url }, { it.title }))

    fun sameBookmarks(a: List<BookmarkEntry>, b: List<BookmarkEntry>): Boolean =
        a.sortedWith(compareBy<BookmarkEntry>({ it.time }, { it.url }, { it.title })) ==
            b.sortedWith(compareBy<BookmarkEntry>({ it.time }, { it.url }, { it.title }))

    /** The old queue as rows, in queue order. Pure; the mappers seal the sensitive columns. */
    fun queueRows(state: QueueState): List<QueueTaskEntity> =
        state.tasks.mapIndexed { index, task -> task.toEntity(index) }

    fun historyRows(entries: List<HistoryStore.Entry>): List<DownloadHistoryEntity> =
        entries.map { it.toEntity() }

    fun playlistRows(list: List<Playlist>): List<PlaylistEntity> =
        list.mapIndexed { index, p -> p.toEntity(index) }

    fun playlistItemRows(list: List<Playlist>): List<PlaylistItemEntity> {
        val rows = ArrayList<PlaylistItemEntity>()
        list.forEach { p -> rows.addAll(p.toItemEntities()) }
        return rows
    }

    fun browserHistoryRows(entries: List<HistoryEntry>): List<BrowserHistoryEntity> =
        entries.map { it.toEntity() }

    fun bookmarkRows(entries: List<BookmarkEntry>): List<BookmarkEntity> =
        entries.map { it.toEntity() }

    fun siteRows(sites: List<String>): List<SiteEntity> =
        sites.mapIndexed { index, host ->
            SiteEntity(hostHash = keyHash(host), host = sealField(host), position = index)
        }

    fun sessionRows(tabs: List<SessionTab>): List<SessionTabEntity> =
        tabs.mapIndexed { index, tab ->
            SessionTabEntity(position = index, url = sealField(tab.url), title = sealField(tab.title))
        }
}

/**
 * Imports queue.json, history.json, playlists.json and browser.json into the database once.
 * Each store goes in inside a transaction that reads the rows back through the same repository
 * the app uses; only when what came back matches the old file is the file deleted. A store that
 * cannot be read or verified keeps its file and is left for the next open.
 */
class LegacyMigrator(private val dir: File, private val db: SuhubDatabase) {

    suspend fun run() {
        migrateQueue()
        migrateHistory()
        migratePlaylists()
        migrateBrowser()
    }

    private suspend fun marked(store: String): Boolean =
        db.kvDao().get(LegacyMigration.MARKER + store) != null

    private suspend fun mark(store: String, value: String) {
        db.kvDao().put(KvEntity(key = LegacyMigration.MARKER + store, value = value))
    }

    private fun readSealed(file: File): String? = try {
        Vault.readText(file)
    } catch (_: Throwable) {
        null
    }

    private suspend fun migrateQueue() {
        if (marked("queue")) return
        val file = File(dir, LegacyMigration.FILE_QUEUE)
        if (!file.isFile) {
            mark("queue", "none")
            return
        }
        val raw = readSealed(file)
        if (raw == null && file.length() > 0L) return
        val decoded = QueueCodec.decode(raw)
        val tasks = LegacyMigration.lastPerKey(decoded.tasks) { it.id }
        val legacy = QueueState(tasks = tasks, paused = decoded.paused)
        try {
            db.withTransaction {
                val rows = LegacyMigration.queueRows(legacy)
                if (rows.isNotEmpty()) db.queueDao().insertAll(rows)
                db.kvDao().put(KvEntity(key = SuhubDb.KEY_PAUSED, value = if (legacy.paused) "1" else "0"))
                val ok = QueueRepository(db).load() == legacy
                if (!ok) throw IllegalStateException("queue import did not verify")
                mark("queue", "ok")
            }
            file.delete()
        } catch (_: Throwable) {
        }
    }

    private suspend fun migrateHistory() {
        if (marked("history")) return
        val file = File(dir, LegacyMigration.FILE_HISTORY)
        if (!file.isFile) {
            mark("history", "none")
            return
        }
        val raw = readSealed(file)
        if (raw == null && file.length() > 0L) return
        val legacy = LegacyMigration.lastPerKey(HistoryStore.decode(raw)) { it.id }
        try {
            db.withTransaction {
                LegacyMigration.historyRows(legacy).forEach { row -> db.historyDao().insert(row) }
                val ok = DownloadHistoryRepository(db).list() == legacy
                if (!ok) throw IllegalStateException("history import did not verify")
                mark("history", "ok")
            }
            file.delete()
        } catch (_: Throwable) {
        }
    }

    private suspend fun migratePlaylists() {
        if (marked("playlists")) return
        val file = File(dir, LegacyMigration.FILE_PLAYLISTS)
        if (!file.isFile) {
            mark("playlists", "none")
            return
        }
        val raw = try {
            file.readText(Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
        if (raw == null) return
        val legacy = Playlists.decode(raw)
        try {
            db.withTransaction {
                val rows = LegacyMigration.playlistRows(legacy)
                val items = LegacyMigration.playlistItemRows(legacy)
                if (rows.isNotEmpty()) db.playlistDao().insertPlaylists(rows)
                if (items.isNotEmpty()) db.playlistDao().insertItems(items)
                val ok = PlaylistRepository(db).load() == legacy
                if (!ok) throw IllegalStateException("playlists import did not verify")
                mark("playlists", "ok")
            }
            file.delete()
        } catch (_: Throwable) {
        }
    }

    private suspend fun migrateBrowser() {
        if (marked("browser")) return
        val file = File(dir, LegacyMigration.FILE_BROWSER)
        if (!file.isFile) {
            mark("browser", "none")
            return
        }
        val raw = readSealed(file)
        if (raw == null && file.length() > 0L) return
        val parsed = LegacyMigration.parseBrowser(raw)
        val history = LegacyMigration.lastPerKey(parsed.history) { it.url }
        val bookmarks = LegacyMigration.lastPerKey(parsed.bookmarks) { it.url }
        val sites = LegacyMigration.lastPerKey(parsed.sites) { it }
        val session = parsed.session
        try {
            db.withTransaction {
                LegacyMigration.browserHistoryRows(history).forEach { row -> db.browserDao().insertHistory(row) }
                LegacyMigration.bookmarkRows(bookmarks).forEach { row -> db.browserDao().insertBookmark(row) }
                val siteRows = LegacyMigration.siteRows(sites)
                if (siteRows.isNotEmpty()) db.browserDao().insertSites(siteRows)
                val sessionRows = LegacyMigration.sessionRows(session)
                if (sessionRows.isNotEmpty()) db.browserDao().insertSession(sessionRows)
                val repo = BrowserRepository(db)
                val ok = LegacyMigration.sameHistory(repo.history(), history) &&
                    LegacyMigration.sameBookmarks(repo.bookmarks(), bookmarks) &&
                    repo.sites() == sites &&
                    repo.session().tabs.map { it.url to it.title } == session.map { it.url to it.title }
                if (!ok) throw IllegalStateException("browser import did not verify")
                mark("browser", "ok")
            }
            file.delete()
        } catch (_: Throwable) {
        }
    }
}
