package com.suhub.app.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One queue task. url, title, fileName and the request headers are Vault-sealed in the mapper. */
@Entity(tableName = "queue_tasks")
data class QueueTaskEntity(
    @PrimaryKey val id: String,
    val position: Int,
    /** Which download system owns the row: the app lane or the browser lane. */
    val lane: String,
    val url: String,
    val mode: String,
    val formatId: String?,
    val title: String,
    val playlistIndex: Int,
    val status: String,
    val progress: Float,
    val speed: String,
    val eta: Long,
    val error: String?,
    val fileUri: String?,
    val fileName: String,
    val sizeBytes: Long,
    val referer: String,
    val userAgent: String,
    val cookie: String,
    val cookieHost: String,
    val authHeaders: String,
    val direct: Boolean,
    val fallbackUrl: String?,
    val audioContainer: String,
    val quality: String,
    val sourceHash: String,
    val checksum: String,
    val duplicateOf: String,
    val createdAt: Long,
    val finishedAt: Long
)

/** Small key/value rows: the queue paused flag and the legacy-import markers. */
@Entity(tableName = "kv")
data class KvEntity(
    @PrimaryKey val key: String,
    val value: String
)

@Entity(tableName = "download_history", indices = [Index(value = ["task_id"], unique = true)])
data class DownloadHistoryEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    @ColumnInfo(name = "task_id") val taskId: String,
    val url: String,
    val title: String,
    @ColumnInfo(name = "file_name") val fileName: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    val time: Long
)

@Entity(tableName = "browser_history", indices = [Index(value = ["url_hash"], unique = true)])
data class BrowserHistoryEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    @ColumnInfo(name = "url_hash") val urlHash: String,
    val url: String,
    val title: String,
    val time: Long
)

@Entity(tableName = "browser_bookmarks", indices = [Index(value = ["url_hash"], unique = true)])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0L,
    @ColumnInfo(name = "url_hash") val urlHash: String,
    val url: String,
    val title: String,
    val time: Long
)

@Entity(tableName = "browser_sites")
data class SiteEntity(
    @PrimaryKey @ColumnInfo(name = "host_hash") val hostHash: String,
    val host: String,
    val position: Int
)

@Entity(tableName = "session_tabs")
data class SessionTabEntity(
    @PrimaryKey val position: Int,
    val url: String,
    val title: String
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val position: Int
)

@Entity(tableName = "playlist_items", primaryKeys = ["playlist_id", "position"])
data class PlaylistItemEntity(
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    val position: Int,
    @ColumnInfo(name = "task_id") val taskId: String
)
