package com.suhub.app

import com.suhub.app.browser.HeaderScope
import com.suhub.app.browser.MediaAuth

/** Builds the yt-dlp header options for a task with its host-scoped cookies and auth headers. */
object DownloadHeaders {

    fun userAgent(task: Task): String = task.userAgent.ifBlank { PreviewReader.USER_AGENT }

    fun cookie(task: Task): String = HeaderScope.cookieFor(task.cookieHost, task.url, task.cookie)

    fun auth(task: Task): List<Pair<String, String>> =
        MediaAuth.headersFor(task.authHeaders, task.url).entries.map { it.key to it.value }

    /** Ordered yt-dlp options: user agent, referer, host-scoped Cookie and captured auth headers. */
    fun ytdlpArgs(task: Task): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("--user-agent" to userAgent(task))
        if (task.referer.isNotBlank()) out.add("--referer" to task.referer)
        val scopedCookie = cookie(task)
        if (scopedCookie.isNotBlank()) out.add("--add-header" to "Cookie: " + scopedCookie)
        val seen = HashSet<String>()
        seen.add("user-agent")
        seen.add("referer")
        seen.add("cookie")
        for ((name, value) in auth(task)) {
            val key = name.lowercase()
            if (!seen.add(key)) continue
            out.add("--add-header" to name + ": " + value)
        }
        return out
    }
}
