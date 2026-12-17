package com.suhub.app.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface QueueTaskDao {
    @Query("SELECT * FROM queue_tasks ORDER BY position ASC")
    suspend fun all(): List<QueueTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<QueueTaskEntity>)

    @Query("DELETE FROM queue_tasks")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM queue_tasks")
    suspend fun count(): Int
}

@Dao
interface KvDao {
    @Query("SELECT value FROM kv WHERE `key` = :name LIMIT 1")
    suspend fun get(name: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: KvEntity)

    @Query("DELETE FROM kv WHERE `key` = :name")
    suspend fun remove(name: String)
}

@Dao
interface DownloadHistoryDao {
    @Query("SELECT * FROM download_history ORDER BY rowId ASC")
    suspend fun all(): List<DownloadHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: DownloadHistoryEntity)

    @Query("DELETE FROM download_history WHERE task_id = :taskId")
    suspend fun deleteByTask(taskId: String)

    @Query("DELETE FROM download_history WHERE rowId NOT IN (SELECT rowId FROM download_history ORDER BY rowId DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM download_history WHERE time < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM download_history")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM download_history")
    suspend fun count(): Int
}

@Dao
interface BrowserDao {
    @Query("SELECT * FROM browser_history ORDER BY time DESC, rowId DESC")
    suspend fun history(): List<BrowserHistoryEntity>

    @Query("SELECT * FROM browser_history ORDER BY time DESC, rowId DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<BrowserHistoryEntity>

    @Query("SELECT * FROM browser_history WHERE url_hash = :hash LIMIT 1")
    suspend fun historyByHash(hash: String): BrowserHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(row: BrowserHistoryEntity)

    @Query("DELETE FROM browser_history WHERE url_hash = :hash")
    suspend fun deleteHistoryByHash(hash: String)

    @Query("DELETE FROM browser_history")
    suspend fun clearHistory()

    @Query("DELETE FROM browser_history WHERE rowId NOT IN (SELECT rowId FROM browser_history ORDER BY time DESC, rowId DESC LIMIT :keep)")
    suspend fun trimHistory(keep: Int)

    @Query("SELECT COUNT(*) FROM browser_history")
    suspend fun historyCount(): Int

    @Query("SELECT * FROM browser_bookmarks ORDER BY time DESC, rowId DESC")
    suspend fun bookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM browser_bookmarks WHERE url_hash = :hash LIMIT 1")
    suspend fun bookmarkByHash(hash: String): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(row: BookmarkEntity)

    @Query("DELETE FROM browser_bookmarks WHERE url_hash = :hash")
    suspend fun deleteBookmark(hash: String)

    @Query("DELETE FROM browser_bookmarks")
    suspend fun clearBookmarks()

    @Query("SELECT COUNT(*) FROM browser_bookmarks")
    suspend fun bookmarkCount(): Int

    @Query("SELECT * FROM browser_sites ORDER BY position ASC")
    suspend fun sites(): List<SiteEntity>

    @Query("DELETE FROM browser_sites")
    suspend fun clearSites()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSites(rows: List<SiteEntity>)

    @Query("SELECT COUNT(*) FROM browser_sites")
    suspend fun siteCount(): Int

    @Query("SELECT * FROM session_tabs ORDER BY position ASC")
    suspend fun session(): List<SessionTabEntity>

    @Query("DELETE FROM session_tabs")
    suspend fun clearSession()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(rows: List<SessionTabEntity>)

    @Query("SELECT COUNT(*) FROM session_tabs")
    suspend fun sessionCount(): Int
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY position ASC")
    suspend fun playlists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_items ORDER BY playlist_id ASC, position ASC")
    suspend fun items(): List<PlaylistItemEntity>

    @Query("DELETE FROM playlists")
    suspend fun clearPlaylists()

    @Query("DELETE FROM playlist_items")
    suspend fun clearItems()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylists(rows: List<PlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(rows: List<PlaylistItemEntity>)

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun playlistCount(): Int

    @Query("SELECT COUNT(*) FROM playlist_items")
    suspend fun itemCount(): Int
}
