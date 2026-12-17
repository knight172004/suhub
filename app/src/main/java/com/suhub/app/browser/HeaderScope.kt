package com.suhub.app.browser

import java.util.Locale

/** Building download request headers so cookies only ever go back to the host they came from. */
object HeaderScope {

    fun hostMatches(cookieHost: String, url: String): Boolean {
        val scope = cookieHost.trim().lowercase(Locale.US).trimStart('.')
        if (scope.isEmpty()) return false
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return false
        return host == scope || host.endsWith("." + scope)
    }

    fun cookieFor(cookieHost: String, url: String, cookie: String): String {
        if (cookie.isBlank()) return ""
        return if (hostMatches(cookieHost, url)) cookie else ""
    }

    /** The media host followed by each parent domain, e.g. v1.a.example.com -> a.example.com, example.com. */
    fun lookupHosts(host: String): List<String> {
        val clean = host.trim().lowercase(Locale.US).trimEnd('.')
        if (clean.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        val parts = clean.split('.')
        for (i in 0 until parts.size - 1) {
            out.add(parts.subList(i, parts.size).joinToString("."))
        }
        if (out.isEmpty()) out.add(clean)
        return out
    }

    /** Merges cookie header strings in priority order; the first cookie of each name wins. */
    fun mergeCookies(parts: List<String>): String {
        val seen = HashSet<String>()
        val out = ArrayList<String>()
        for (part in parts) {
            if (part.isBlank()) continue
            for (raw in part.split(';')) {
                val pair = raw.trim()
                if (pair.isEmpty()) continue
                val name = pair.substringBefore('=').trim()
                if (name.isEmpty()) continue
                val key = name.lowercase(Locale.US)
                if (seen.add(key)) out.add(pair)
            }
        }
        return out.joinToString("; ")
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
