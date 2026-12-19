package com.suhub.app.browser

import android.content.Context
import android.webkit.CookieManager
import com.suhub.app.BrowserQueue
import com.suhub.app.DownloadPlanner
import com.suhub.app.DownloadService
import com.suhub.app.Duplicates
import com.suhub.app.Lane
import com.suhub.app.Mode
import com.suhub.app.PlanKind
import com.suhub.app.RouteCodec
import com.suhub.app.Task
import java.util.UUID

/**
 * Queues browser found media and direct file links into the browser's own download queue
 * (the browser lane), never the app's. Every task here is planned with the Suhub browser engine
 * only (suhub-hls, suhub-pair, suhub-dash or suhub-direct); a link the browser engine cannot
 * take is reported as unsupported and is never handed to yt-dlp.
 */
object BrowserDownloads {

    private data class Planned(val task: Task?, val reason: String = "")

    private fun cookieFor(tab: BrowserTab, url: String): String = if (tab.isPrivate) "" else try {
        CookieManager.getInstance().getCookie(url) ?: ""
    } catch (_: Throwable) {
        ""
    }

    private fun mediaTask(tab: BrowserTab, item: MediaItem, userAgent: String): Planned {
        val res = MediaDetector.resources.value.firstOrNull { it.url == item.url }
        val page = item.pageUrl.ifBlank { tab.url ?: "" }
        val kind = if (item.kind.audio) ResourceKind.AUDIO else ResourceKind.VIDEO
        val chosen = res?.let { MediaDetector.defaultVariant(it) }
        val plan = DownloadPlanner.plan(
            pageUrl = page,
            mediaUrl = item.url,
            chosen = chosen,
            variants = res?.variants ?: emptyList(),
            resourceKind = kind,
            resourceFormat = res?.format?.ifBlank { item.kind.label } ?: item.kind.label,
            engineId = res?.engineId.orEmpty()
        )
        if (plan.refusal.isNotBlank()) return Planned(null, plan.refusal)
        val url = plan.url
        val cookie = cookieFor(tab, url)
        val mode = if (chosen?.audioOnly == true || item.kind.audio) Mode.AUDIO else Mode.VIDEO
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = url,
            mode = mode,
            lane = Lane.BROWSER,
            formatId = plan.formatId,
            title = item.name.substringBeforeLast('.', item.name),
            referer = page,
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
            authHeaders = if (tab.isPrivate) "" else MediaDetector.authFor(url),
            direct = plan.kind == PlanKind.DIRECT,
            quality = plan.quality
        )
        return Planned(task)
    }

    /** One tap for every detected media item on the page; duplicates are skipped. */
    fun batch(
        context: Context,
        tab: BrowserTab,
        items: List<MediaItem>,
        userAgent: String,
        notice: (String) -> Unit
    ) {
        val planned = items.distinctBy { it.url }.map { mediaTask(tab, it, userAgent) }
        val tasks = planned.mapNotNull { it.task }
        val unsupported = planned.filter { it.task == null }
        if (tasks.isEmpty()) {
            notice(unsupported.firstOrNull()?.reason?.ifBlank { null } ?: "Nothing to download")
            return
        }
        val fresh = Duplicates.filterNew(BrowserQueue.snapshot().tasks, tasks)
        if (fresh.isEmpty()) {
            notice(if (tasks.isEmpty()) "Nothing to download" else "Already in downloads")
            return
        }
        BrowserQueue.addAll(fresh)
        DownloadService.start(context)
        DownloadFeed.started(fresh.first())
        val skipped = tasks.size - fresh.size
        notice(
            "Added " + fresh.size + " to downloads" +
                (if (unsupported.isNotEmpty()) ", " + unsupported.size + " not supported" else "") +
                (if (skipped > 0) ", " + skipped + " already there" else "")
        )
    }

    /**
     * Download video from page: the Suhub engine's own page data for the active tab. No
     * video the engine can take means an unsupported notice, never a yt-dlp page download.
     */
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
        val res = MediaDetector.pageVideoResource(page)
        if (res == null) {
            notice("Not supported by the Suhub engine: no video detected on this page")
            return
        }
        val chosen = MediaDetector.defaultVariant(res)
        val plan = DownloadPlanner.plan(
            pageUrl = res.referer.ifBlank { page },
            mediaUrl = res.url,
            chosen = chosen,
            variants = res.variants,
            resourceKind = res.kind,
            resourceFormat = res.format,
            engineId = res.engineId
        )
        if (plan.refusal.isNotBlank()) {
            notice(plan.refusal)
            return
        }
        val url = plan.url
        val cookie = cookieFor(tab, url)
        val title = tab.title.ifBlank { BrowserUrl.displayUrl(page) }.ifBlank { "Video" }
        val mode = if (chosen?.audioOnly == true || res.kind == ResourceKind.AUDIO) Mode.AUDIO else Mode.VIDEO
        val task = Task(
            id = UUID.randomUUID().toString(),
            url = url,
            mode = mode,
            lane = Lane.BROWSER,
            formatId = plan.formatId,
            title = title,
            referer = res.referer.ifBlank { page },
            userAgent = userAgent,
            cookie = cookie.ifBlank { res.cookie },
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else res.cookieHost,
            authHeaders = if (tab.isPrivate) "" else res.authHeaders.ifBlank { MediaDetector.authFor(url) },
            direct = plan.kind == PlanKind.DIRECT,
            quality = plan.quality
        )
        val dupe = BrowserQueue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        BrowserQueue.add(task)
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
                lane = Lane.BROWSER,
                formatId = RouteCodec.DIRECT,
                title = name.substringBeforeLast('.', name).ifBlank { "Image" },
                fileName = name,
                referer = page ?: "",
                userAgent = userAgent,
                cookie = cookie,
                cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
                direct = true
            )
        }
        val fresh = Duplicates.filterNew(BrowserQueue.snapshot().tasks, tasks)
        if (fresh.isEmpty()) {
            notice(if (clean.isEmpty()) "No images to save" else "Already in downloads")
            return
        }
        BrowserQueue.addAll(fresh)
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
            lane = Lane.BROWSER,
            formatId = RouteCodec.DIRECT,
            title = name.substringBeforeLast('.', name),
            sizeBytes = if (length > 0L) length else 0L,
            referer = page,
            userAgent = userAgent,
            cookie = cookie,
            cookieHost = if (cookie.isNotBlank()) BrowserUrl.hostOf(url) else "",
            authHeaders = if (tab.isPrivate) "" else MediaDetector.authFor(url),
            direct = true
        )
        val dupe = BrowserQueue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        BrowserQueue.add(task)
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
        val planned = mediaTask(tab, item, userAgent)
        val task = planned.task
        if (task == null) {
            notice(planned.reason.ifBlank { "Not supported by the Suhub engine" })
            return
        }
        val dupe = BrowserQueue.findDuplicate(task.url, task.mode, task.formatId, task.direct)
        if (dupe != null) {
            notice(Duplicates.message(dupe))
            return
        }
        BrowserQueue.add(task)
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
