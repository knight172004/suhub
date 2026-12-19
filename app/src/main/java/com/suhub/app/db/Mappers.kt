package com.suhub.app.db

import com.suhub.app.HistoryStore
import com.suhub.app.Lane
import com.suhub.app.Mode
import com.suhub.app.Playlist
import com.suhub.app.Task
import com.suhub.app.TaskStatus
import com.suhub.app.browser.BookmarkEntry
import com.suhub.app.browser.HistoryEntry
import java.security.MessageDigest

private const val HEX = "0123456789abcdef"

/** Stable lookup key for a value that is sealed in its own column (sealing uses a random IV). */
fun keyHash(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    val out = StringBuilder(digest.size * 2)
    for (b in digest) {
        val v = b.toInt() and 0xFF
        out.append(HEX[v ushr 4])
        out.append(HEX[v and 0x0F])
    }
    return out.toString()
}

fun Task.toEntity(position: Int): QueueTaskEntity = QueueTaskEntity(
    id = id,
    position = position,
    lane = lane.id,
    url = sealField(url),
    mode = mode.name,
    formatId = formatId,
    title = sealField(title),
    playlistIndex = playlistIndex,
    status = status.name,
    progress = progress,
    speed = speed,
    eta = eta,
    error = error,
    fileUri = fileUri,
    fileName = sealField(fileName),
    sizeBytes = sizeBytes,
    referer = sealField(referer),
    userAgent = sealField(userAgent),
    cookie = sealField(cookie),
    cookieHost = cookieHost,
    authHeaders = sealField(authHeaders),
    direct = direct,
    fallbackUrl = fallbackUrl,
    audioContainer = audioContainer,
    quality = quality,
    sourceHash = sourceHash,
    checksum = checksum,
    duplicateOf = duplicateOf,
    createdAt = createdAt,
    finishedAt = finishedAt
)

private fun String?.cleanNull(): String? = if (this == null || this.isEmpty() || this == "null") null else this

fun QueueTaskEntity.toTask(): Task? {
    val plainUrl = openField(url)
    if (id.isEmpty() || plainUrl.isEmpty()) return null
    val safeMode = try {
        Mode.valueOf(mode)
    } catch (_: Throwable) {
        Mode.VIDEO
    }
    val safeStatus = try {
        TaskStatus.valueOf(status)
    } catch (_: Throwable) {
        TaskStatus.QUEUED
    }
    return Task(
        id = id,
        url = plainUrl,
        mode = safeMode,
        lane = Lane.of(lane),
        formatId = formatId.cleanNull(),
        title = openField(title),
        playlistIndex = playlistIndex,
        status = safeStatus,
        progress = progress.coerceIn(0f, 1f),
        speed = speed,
        eta = eta,
        error = error.cleanNull(),
        fileUri = fileUri.cleanNull(),
        fileName = openField(fileName),
        sizeBytes = sizeBytes,
        referer = openField(referer),
        userAgent = openField(userAgent),
        cookie = openField(cookie),
        cookieHost = cookieHost,
        authHeaders = openField(authHeaders),
        direct = direct,
        fallbackUrl = fallbackUrl.cleanNull(),
        audioContainer = if (audioContainer.isBlank() || audioContainer == "null") "mp3" else audioContainer,
        quality = quality,
        sourceHash = sourceHash,
        checksum = checksum,
        duplicateOf = duplicateOf,
        createdAt = createdAt,
        finishedAt = finishedAt
    )
}

fun HistoryStore.Entry.toEntity(): DownloadHistoryEntity = DownloadHistoryEntity(
    rowId = 0L,
    taskId = id,
    url = sealField(url),
    title = sealField(title),
    fileName = sealField(fileName),
    sizeBytes = sizeBytes,
    time = time
)

fun DownloadHistoryEntity.toEntry(): HistoryStore.Entry = HistoryStore.Entry(
    id = taskId,
    url = openField(url),
    title = openField(title),
    fileName = openField(fileName),
    sizeBytes = sizeBytes,
    time = time
)

fun HistoryEntry.toEntity(): BrowserHistoryEntity = BrowserHistoryEntity(
    rowId = 0L,
    urlHash = keyHash(url),
    url = sealField(url),
    title = sealField(title),
    time = time
)

fun BrowserHistoryEntity.toEntry(): HistoryEntry = HistoryEntry(
    url = openField(url),
    title = openField(title),
    time = time
)

fun BookmarkEntry.toEntity(): BookmarkEntity = BookmarkEntity(
    rowId = 0L,
    urlHash = keyHash(url),
    url = sealField(url),
    title = sealField(title),
    time = time
)

fun BookmarkEntity.toEntry(): BookmarkEntry = BookmarkEntry(
    url = openField(url),
    title = openField(title),
    time = time
)

fun Playlist.toEntity(position: Int): PlaylistEntity =
    PlaylistEntity(id = id, name = name, createdAt = createdAt, position = position)

fun Playlist.toItemEntities(): List<PlaylistItemEntity> =
    itemIds.mapIndexed { index, taskId ->
        PlaylistItemEntity(playlistId = id, position = index, taskId = taskId)
    }
