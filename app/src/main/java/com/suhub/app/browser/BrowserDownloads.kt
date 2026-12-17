package com.suhub.app.browser

import android.content.Context
import android.webkit.CookieManager
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.Mode
import com.suhub.app.Queue
import com.suhub.app.Task
import java.util.UUID

/** Queues browser found media and direct file links into the one central queue. */
object BrowserDownloads {

    fun fileLink(
        context: Context,
        tab: BrowserTab,
        url: String,
        userAgent: String,
        disposition: String?,
        mime: String?,
        length: Long,
        notice: (String) -> Unit
    ) {
        if (!MediaClassifier.isDirectFile(url, disposition)) return
        val cookie = if (tab.isPrivate) "" else try {
            CookieManager.getInstance().getCookie(url) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val page = tab.url ?: ""
        val name = MediaClassifier.fileName(disposition, url)
        val audio = isAudio(url, disposition, mime)
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = url,
            mode = if (audio) Mode.AUDIO else Mode.VIDEO,
            title = name.substringBeforeLast('.', name),
            sizeBytes = if (length > 0L) length else 0L,
            referer = page,
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
            direct = true
        )
        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        Queue.add(task)
        DownloadService.start(context)
        notice("Added to downloads")
    }

    fun media(
        context: Context,
        tab: BrowserTab,
        item: MediaItem,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val cookie = if (tab.isPrivate) "" else try {
            CookieManager.getInstance().getCookie(item.url) ?: ""
        } catch (_: Throwable) {
            ""
        }
        val direct = item.kind != MediaKind.HLS && item.kind != MediaKind.DASH
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = item.url,
            mode = if (item.kind.audio) Mode.AUDIO else Mode.VIDEO,
            title = item.name.substringBeforeLast('.', item.name),
            referer = item.pageUrl.ifBlank { tab.url ?: "" },
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(item.url) else "",
            authHeaders = if (tab.isPrivate) "" else MediaDetector.authFor(item.url),
            direct = direct
        )
        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        Queue.add(task)
        DownloadService.start(context)
        notice("Added to downloads")
    }

    private fun isAudio(url: String, disposition: String?, mime: String?): Boolean {
        val name = MediaClassifier.fileName(disposition, url).lowercase()
        val ext = name.substringAfterLast('.', "")
        if (ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")) return true
        return mime?.lowercase()?.startsWith("audio/") == true
    }
}
