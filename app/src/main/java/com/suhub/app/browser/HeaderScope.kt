package com.suhub.app.browser

/** Building download request headers so cookies only ever go back to the host they came from. */
object HeaderScope {

    fun hostMatches(cookieHost: String, url: String): Boolean {
        val scope = cookieHost.trim().lowercase().trimStart('.')
        if (scope.isEmpty()) return false
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return false
        return host == scope || host.endsWith("." + scope)
    }

    fun cookieFor(cookieHost: String, url: String, cookie: String): String {
        if (cookie.isBlank()) return ""
        return if (hostMatches(cookieHost, url)) cookie else ""
    }

    fun headers(
        url: String,
        referer: String,
        userAgent: String,
        cookieHost: String,
        cookie: String,
        defaultUserAgent: String,
        authHeaders: String = ""
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        out["User-Agent"] = userAgent.ifBlank { defaultUserAgent }
        if (referer.isNotBlank()) out["Referer"] = referer
        val scoped = cookieFor(cookieHost, url, cookie)
        if (scoped.isNotBlank()) out["Cookie"] = scoped
        MediaAuth.headersFor(authHeaders, url).forEach { (name, value) -> out[name] = value }
        return out
    }
}
