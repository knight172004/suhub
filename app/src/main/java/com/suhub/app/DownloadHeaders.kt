package com.suhub.app

import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaAuth
import com.suhub.app.browser.MediaClassifier

/** Builds the yt-dlp header options for a task with its host-scoped cookies and auth headers. */
object DownloadHeaders {

    /** One URL a yt-dlp run attacks: the source page (page = true) or the media link itself. */
    data class Target(val url: String, val page: Boolean)

    fun userAgent(task: Task): String = task.userAgent.ifBlank { PreviewReader.USER_AGENT }

    fun cookie(task: Task): String = HeaderScope.cookieFor(task.cookieHost, task.url, task.cookie)

    fun auth(task: Task): List<Pair<String, String>> =
        MediaAuth.headersFor(task.authHeaders, task.url).entries.map { it.key to it.value }

    /** Ordered yt-dlp options for the task's own URL: user agent, referer, scoped Cookie and auth headers. */
    fun ytdlpArgs(task: Task): List<Pair<String, String>> = ytdlpArgsFor(task, task.url)

    /** The same options, scoped to [targetUrl] so credentials only reach the host they belong to. */
    fun ytdlpArgsFor(task: Task, targetUrl: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("--user-agent" to userAgent(task))
        if (task.referer.isNotBlank()) out.add("--referer" to task.referer)
        val scopedCookie = HeaderScope.cookieFor(task.cookieHost, targetUrl, task.cookie)
        if (scopedCookie.isNotBlank()) out.add("--add-header" to "Cookie: " + scopedCookie)
        val seen = HashSet<String>()
        seen.add("user-agent")
        seen.add("referer")
        seen.add("cookie")
        for ((name, value) in MediaAuth.headersFor(task.authHeaders, targetUrl).entries.map { it.key to it.value }) {
            val key = name.lowercase()
            if (!seen.add(key)) continue
            out.add("--add-header" to name + ": " + value)
        }
        return out
    }

    /**
     * The URLs one app-engine run tries, in order: the source page first when the task came
     * from a page and no exact format was chosen, then the media URL. Browser downloads never
     * use this; they stay on the Suhub engine.
     */
    fun engineTargets(task: Task): List<Target> {
        val out = ArrayList<Target>()
        val page = task.referer.trim()
        val chosen = RouteCodec.ytdlpFormat(task.formatId)
        if (chosen == null && page.isNotEmpty() && BrowserUrl.isHttp(page) &&
            !MediaClassifier.isDirectFile(page, null)
        ) {
            out.add(Target(page, true))
        }
        out.add(Target(task.url, false))
        return out
    }

    /**
     * Every yt-dlp option for one run except the URL and the output path, in command order.
     * A null value is a standalone boolean flag: it never gets a literal "true" beside it,
     * which yt-dlp would read as another URL in the URL position.
     */
    fun commandArgs(
        task: Task,
        target: Target,
        cookieFile: String,
        fragments: Int,
        speedLimitKbps: Int,
        stream: Boolean,
        ffmpegReady: Boolean,
        restrictFilenames: Boolean = Restrict.enabled()
    ): List<Pair<String, String?>> {
        val out = ArrayList<Pair<String, String?>>()
        out.add("--no-mtime" to null)
        out.add("--no-playlist" to null)
        out.add("--retries" to "3")
        out.add("--fragment-retries" to "3")
        out.add("--socket-timeout" to "30")
        if (fragments > 1) out.add("--concurrent-fragments" to fragments.toString())
        SpeedLimit.ytdlpArg(speedLimitKbps)?.let { out.add("--limit-rate" to it) }
        if (restrictFilenames) out.add("--restrict-filenames" to null)
        val headers = if (target.page) pageArgs(task, target.url, cookieFile) else ytdlpArgsFor(task, target.url)
        for ((key, value) in headers) out.add(key to value)
        if (stream) out.add(FormatSelect.hlsPreferArg(ffmpegReady) to null)
        return out
    }

    /**
     * Options for the source page itself: the page's own extractor, the page as referer, the
     * browser session's cookies written to a Netscape cookie file and any auth headers scoped
     * to the page host. This is what the app did when a whole page link was pasted.
     */
    fun pageArgs(task: Task, pageUrl: String, cookieFile: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("--user-agent" to userAgent(task))
        if (task.referer.isNotBlank()) out.add("--referer" to task.referer)
        if (cookieFile.isNotBlank()) out.add("--cookies" to cookieFile)
        val seen = HashSet<String>()
        seen.add("user-agent")
        seen.add("referer")
        seen.add("cookie")
        for ((name, value) in MediaAuth.headersFor(task.authHeaders, pageUrl).entries.map { it.key to it.value }) {
            val key = name.lowercase()
            if (!seen.add(key)) continue
            out.add("--add-header" to name + ": " + value)
        }
        return out
    }
}
