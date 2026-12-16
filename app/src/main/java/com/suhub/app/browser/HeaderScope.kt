package com.suhub.app.browser

/** Building download request headers so cookies only ever go back to the host they came from. */
object HeaderScope {

    fun cookieFor(cookieHost: String, url: String, cookie: String): String {
        if (cookie.isBlank()) return ""
        val scope = cookieHost.trim().lowercase().trimStart('.')
        if (scope.isEmpty()) return ""
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return ""
        return if (host == scope || host.endsWith("." + scope)) cookie else ""
    }

    fun headers(
        url: String,
        referer: String,
        userAgent: String,
        cookieHost: String,
        cookie: String,
        defaultUserAgent: String
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        out["User-Agent"] = userAgent.ifBlank { defaultUserAgent }
        if (referer.isNotBlank()) out["Referer"] = referer
        val scoped = cookieFor(cookieHost, url, cookie)
        if (scoped.isNotBlank()) out["Cookie"] = scoped
        return out
    }
}
