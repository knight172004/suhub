package com.suhub.app

import android.content.Context
import java.util.UUID

/** Android side of backup and restore: reads prefs, writes back without touching downloads. */
object Backups {
    data class RestoreResult(val added: Int, val skipped: Int, val applied: Boolean)

    fun queueLinks(state: QueueState): List<BackupCodec.Link> =
        state.tasks
            .filter {
                it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING || it.status == TaskStatus.PAUSED
            }
            .map { task ->
                BackupCodec.Link(
                    url = task.url,
                    mode = task.mode.name,
                    formatId = task.formatId,
                    title = task.title,
                    quality = task.quality,
                    audioContainer = task.audioContainer,
                    direct = task.direct,
                    referer = task.referer,
                    userAgent = task.userAgent,
                    cookie = task.cookie,
                    cookieHost = task.cookieHost
                )
            }

    fun makeBackup(context: Context): String {
        val app = context.applicationContext
        return BackupCodec.encode(Prefs.snapshot(app), queueLinks(Queue.snapshot()))
    }

    /**
     * Validates the backup first, then applies its settings and adds only links that are not
     * already waiting, running or downloaded. Existing files and queue rows are left alone.
     */
    fun restore(context: Context, raw: String?): RestoreResult {
        val app = context.applicationContext
        val data = BackupCodec.decode(raw) ?: return RestoreResult(0, 0, false)
        Prefs.applyBackup(app, data.settings)
        val now = System.currentTimeMillis()
        val tasks = data.links.map { link ->
            val mode = try {
                Mode.valueOf(link.mode)
            } catch (_: Throwable) {
                Mode.VIDEO
            }
            Task(
                id = UUID.randomUUID().toString(),
                url = link.url,
                mode = mode,
                formatId = link.formatId,
                title = link.title,
                quality = link.quality,
                audioContainer = link.audioContainer,
                direct = link.direct,
                referer = link.referer,
                userAgent = link.userAgent,
                cookie = link.cookie,
                cookieHost = link.cookieHost,
                createdAt = now
            )
        }
        val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
        if (fresh.isNotEmpty()) Queue.addAll(fresh)
        return RestoreResult(fresh.size, tasks.size - fresh.size, true)
    }
}
