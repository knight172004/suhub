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

    private fun cookieFor(tab: BrowserTab, url: String): String = if (tab.isPrivate) "" else try {
        CookieManager.getInstance().getCookie(url) ?: ""
    } catch (_: Throwable) {
        ""
    }

    private fun mediaTask(tab: BrowserTab, item: MediaItem, userAgent: String): Task {
        val cookie = cookieFor(tab, item.url)
        val direct = item.kind != MediaKind.HLS && item.kind != MediaKind.DASH
        return Task(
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
    }

    /** One tap for every detected media item on the page; duplicates are skipped. */
    fun batch(
        context: Context,
        tab: BrowserTab,
        items: List<MediaItem>,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val tasks = items.distinctBy { it.url }.map { mediaTask(tab, it, userAgent) }
        val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
        if (fresh.isEmpty()) {
            notice(if (tasks.isEmpty()) "Nothing to download" else "Already in downloads")
            return
        }
        Queue.addAll(fresh)
        DownloadService.start(context)
        DownloadFeed.started(fresh.first())
        notice("Added " + fresh.size + " to downloads")
    }

    /** Queues the page itself so yt-dlp's own extractor pulls the video with the page session. */
    fun pageVideo(
        context: Context,
        tab: BrowserTab,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val page = tab.url ?: return
        if (!BrowserUrl.isHttp(page)) {
            notice("Open a page first")
            return
        }
        val cookie = cookieFor(tab, page)
        val title = tab.title.ifBlank { BrowserUrl.displayUrl(page) }.ifBlank { "Video" }
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = page,
            mode = Mode.VIDEO,
            title = title,
            referer = page,
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(page) else "",
            authHeaders = if (tab.isPrivate) "" else MediaDetector.authFor(page),
            direct = false
        )
        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        Queue.add(task)
        DownloadService.start(context)
        DownloadFeed.started(task)
        notice("Downloading video from page")
    }

    /** Saves a list of image links through the same direct download path and queue. */
    fun images(
        context: Context,
        tab: BrowserTab,
        urls: List<String>,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val page = tab.url
        val clean = urls.filter { BrowserUrl.isHttp(it) }.distinct()
        val tasks = clean.map { url ->
            val cookie = cookieFor(tab, url)
            val name = MediaClassifier.fileName(null, url)
            Task(
                id = UUID.randomUUID().toString(),
                url = url,
                mode = Mode.VIDEO,
                title = name.substringBeforeLast('.', name).ifBlank { "Image" },
                fileName = name,
                referer = page ?: "",
                userAgent = userAgent,
                cookie = cookie,
                cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
                direct = true
            )
        }
        val fresh = Duplicates.filterNew(Queue.snapshot().tasks, tasks)
        if (fresh.isEmpty()) {
            notice(if (clean.isEmpty()) "No images to save" else "Already in downloads")
            return
        }
        Queue.addAll(fresh)
        DownloadService.start(context)
        DownloadFeed.started(fresh.first())
        notice("Saving " + fresh.size + " image" + (if (fresh.size == 1) "" else "s"))
    }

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
        if (!MediaClassifier.isDirectFile(url, disposition, mime)) return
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
            authHeaders = if (tab.isPrivate) "" else MediaDetector.authFor(url),
            direct = true
        )
        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        Queue.add(task)
        DownloadService.start(context)
        DownloadFeed.started(task)
        notice("Added to downloads")
    }

    fun media(
        context: Context,
        tab: BrowserTab,
        item: MediaItem,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val task = mediaTask(tab, item, userAgent)
        val dupe = Queue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        Queue.add(task)
        DownloadService.start(context)
        DownloadFeed.started(task)
        notice("Added to downloads")
    }

    private fun isAudio(url: String, disposition: String?, mime: String?): Boolean {
        val name = MediaClassifier.fileName(disposition, url).lowercase()
        val ext = name.substringAfterLast('.', "")
        if (ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")) return true
        return mime?.lowercase()?.startsWith("audio/") == true
    }
}
