package com.suhub.app

import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaAuth

/** Builds the yt-dlp header options for a task with its host-scoped cookies and auth headers. */
object DownloadHeaders {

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
