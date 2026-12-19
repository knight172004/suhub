package com.suhub.app.db

import androidx.room.withTransaction
import com.suhub.app.HistoryStore
import com.suhub.app.Lane
import com.suhub.app.Playlist
import com.suhub.app.QueueState
import com.suhub.app.Task
import com.suhub.app.browser.BookmarkEntry
import com.suhub.app.browser.BrowserSession
import com.suhub.app.browser.BrowserStore
import com.suhub.app.browser.SessionCodec
import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.HistoryEntry
import com.suhub.app.browser.SessionTab
import java.util.Locale

/**
 * One lane's queue rows plus its paused flag; the queues themselves stay the state holders in
 * memory. The app lane and the browser lane keep their rows apart and never touch each other.
 */
class QueueRepository(private val db: SuhubDatabase) {
    suspend fun load(lane: Lane = Lane.APP): QueueState {
        val paused = db.kvDao().get(pausedKey(lane)) == "1"
        val tasks = db.queueDao().all(lane.id).mapNotNull { it.toTask() }
        return QueueState(tasks = tasks, paused = paused)
    }

    suspend fun save(state: QueueState, lane: Lane = Lane.APP) {
        db.withTransaction {
            db.queueDao().clear(lane.id)
            if (state.tasks.isNotEmpty()) {
                db.queueDao().insertAll(state.tasks.mapIndexed { index, task -> task.toEntity(index) })
            }
            db.kvDao().put(KvEntity(key = pausedKey(lane), value = if (state.paused) "1" else "0"))
        }
    }

    private fun pausedKey(lane: Lane): String =
        if (lane == Lane.BROWSER) SuhubDb.KEY_PAUSED_BROWSER else SuhubDb.KEY_PAUSED
}

/** Completed downloads, newest last by insertion order, as before. */
class DownloadHistoryRepository(private val db: SuhubDatabase) {
    suspend fun add(task: Task) {
        val entry = HistoryStore.Entry(
            id = task.id,
            url = task.url,
            title = task.title,
            fileName = task.fileName,
            sizeBytes = task.sizeBytes,
            time = if (task.finishedAt > 0L) task.finishedAt else System.currentTimeMillis()
        )
        db.withTransaction {
            db.historyDao().deleteByTask(entry.id)
            db.historyDao().insert(entry.toEntity())
            db.historyDao().trim(HistoryStore.MAX)
        }
    }

    suspend fun list(): List<HistoryStore.Entry> = db.historyDao().all().map { it.toEntry() }

    suspend fun prune(now: Long) {
        db.historyDao().deleteOlderThan(now - HistoryStore.MAX_AGE_MS)
    }

    suspend fun clear() {
        db.historyDao().clear()
    }
}

/** Browser history, bookmarks, visited sites and the tab session. */
class BrowserRepository(private val db: SuhubDatabase) {
    suspend fun history(): List<HistoryEntry> = db.browserDao().history().map { it.toEntry() }

    suspend fun recent(limit: Int): List<HistoryEntry> = db.browserDao().recent(limit).map { it.toEntry() }

    suspend fun addHistory(url: String, title: String) {
        if (!BrowserUrl.isHttp(url)) return
        val cleanTitle = title.trim().ifBlank { BrowserUrl.displayUrl(url) }
        val row = HistoryEntry(url, cleanTitle, System.currentTimeMillis()).toEntity()
        db.withTransaction {
            db.browserDao().deleteHistoryByHash(row.urlHash)
            db.browserDao().insertHistory(row)
            db.browserDao().trimHistory(BrowserStore.MAX_HISTORY)
        }
    }

    suspend fun clearHistory() {
        db.browserDao().clearHistory()
    }

    suspend fun removeHistory(url: String) {
        db.browserDao().deleteHistoryByHash(keyHash(url))
    }

    suspend fun bookmarks(): List<BookmarkEntry> = db.browserDao().bookmarks().map { it.toEntry() }

    suspend fun isBookmarked(url: String): Boolean = db.browserDao().bookmarkByHash(keyHash(url)) != null

    /** Adds the bookmark and returns true, or removes it and returns false. */
    suspend fun toggleBookmark(url: String, title: String): Boolean {
        if (!BrowserUrl.isHttp(url)) return false
        val hash = keyHash(url)
        val existing = db.browserDao().bookmarkByHash(hash)
        if (existing != null) {
            db.browserDao().deleteBookmark(hash)
            return false
        }
        val entry = BookmarkEntry(
            url = url,
            title = title.trim().ifBlank { BrowserUrl.displayUrl(url) },
            time = System.currentTimeMillis()
        )
        db.browserDao().insertBookmark(entry.toEntity())
        return true
    }

    suspend fun removeBookmark(url: String) {
        db.browserDao().deleteBookmark(keyHash(url))
    }

    suspend fun sessionMeta(): String? = db.kvDao().get(KEY_SESSION)

    suspend fun session(): BrowserSession {
        val out = ArrayList<SessionTab>()
        for (row in db.browserDao().session()) {
            val url = openField(row.url)
            if (!BrowserUrl.isHttp(url)) continue
            out.add(SessionTab(url, openField(row.title), listOf(url), 0))
            if (out.size >= BrowserStore.MAX_TABS) break
        }
        return BrowserSession(out, 0)
    }

    suspend fun saveSession(session: BrowserSession) {
        val tabs = session.tabs.filter { BrowserUrl.isHttp(it.url) }.take(BrowserStore.MAX_TABS)
        val rows = tabs.mapIndexed { index, tab ->
            SessionTabEntity(
                position = index,
                url = sealField(tab.url),
                title = sealField(tab.title)
            )
        }
        val selected = session.selected.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        db.withTransaction {
            db.browserDao().clearSession()
            if (rows.isNotEmpty()) db.browserDao().insertSession(rows)
            db.kvDao().put(KvEntity(KEY_SESSION, SessionCodec.encode(BrowserSession(tabs, selected))))
        }
    }

    suspend fun sites(): List<String> =
        db.browserDao().sites().map { openField(it.host) }.filter { it.isNotEmpty() }

    suspend fun addSite(host: String) {
        val clean = host.trim().lowercase(Locale.US).trimEnd('.')
        if (clean.isEmpty()) return
        val list = ArrayList<String>()
        for (row in db.browserDao().sites()) {
            val h = openField(row.host)
            if (h.isNotEmpty() && h != clean && !list.contains(h)) list.add(h)
        }
        list.add(clean)
        while (list.size > MAX_SITES) list.removeAt(0)
        val rows = list.mapIndexed { index, h ->
            SiteEntity(hostHash = keyHash(h), host = sealField(h), position = index)
        }
        db.withTransaction {
            db.browserDao().clearSites()
            db.browserDao().insertSites(rows)
        }
    }

    private companion object {
        const val MAX_SITES = 200
        const val KEY_SESSION = "browser_session_v2"
    }
}

/** Library playlists and their ordered item ids. */
class PlaylistRepository(private val db: SuhubDatabase) {
    suspend fun load(): List<Playlist> {
        val lists = db.playlistDao().playlists()
        val items = db.playlistDao().items().groupBy { it.playlistId }
        return lists.map { row ->
            val ids = (items[row.id] ?: emptyList()).sortedBy { it.position }.map { it.taskId }
            Playlist(row.id, row.name, ids, row.createdAt)
        }
    }

    suspend fun save(list: List<Playlist>) {
        db.withTransaction {
            db.playlistDao().clearItems()
            db.playlistDao().clearPlaylists()
            if (list.isNotEmpty()) {
                db.playlistDao().insertPlaylists(list.mapIndexed { index, p -> p.toEntity(index) })
                val rows = ArrayList<PlaylistItemEntity>()
                list.forEach { p -> rows.addAll(p.toItemEntities()) }
                if (rows.isNotEmpty()) db.playlistDao().insertItems(rows)
            }
        }
    }
}
