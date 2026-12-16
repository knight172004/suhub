package com.suhub.app.browser

import java.util.Locale

/** Pure URL handling for the browser: input normalising, tidy display and host extraction. */
object BrowserUrl {

    fun isHttp(url: String?): Boolean {
        val s = url?.trim()?.lowercase(Locale.US) ?: return false
        return s.startsWith("http://") || s.startsWith("https://")
    }

    fun hostOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        val scheme = s.indexOf("://")
        if (scheme >= 0) s = s.substring(scheme + 3) else if (s.startsWith("//")) s = s.substring(2)
        var cut = s.length
        val slash = s.indexOf('/')
        val query = s.indexOf('?')
        val hash = s.indexOf('#')
        if (slash >= 0 && slash < cut) cut = slash
        if (query >= 0 && query < cut) cut = query
        if (hash >= 0 && hash < cut) cut = hash
        var host = s.substring(0, cut)
        val at = host.lastIndexOf('@')
        if (at >= 0) host = host.substring(at + 1)
        if (host.startsWith("[")) {
            val close = host.indexOf(']')
            if (close > 0) host = host.substring(0, close + 1)
        } else {
            val colon = host.lastIndexOf(':')
            if (colon > 0 && host.substring(colon + 1).all { it.isDigit() }) host = host.substring(0, colon)
        }
        return host.lowercase(Locale.US).trimEnd('.')
    }

    /** True when typing this in the address field should load it as a URL rather than search. */
    fun looksLikeUrl(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return false
        if (isHttp(s)) return true
        if (s.contains("://")) return false
        val authority = s.substringBefore('/').substringBefore('?').substringBefore('#')
        var host = authority.substringAfterLast('@')
        if (host.startsWith("[")) return host.contains("]")
        val colon = host.lastIndexOf(':')
        if (colon > 0 && host.substring(colon + 1).all { it.isDigit() }) host = host.substring(0, colon)
        if (host.isEmpty()) return false
        if (host.equals("localhost", ignoreCase = true)) return true
        val labels = host.split('.')
        if (labels.size < 2) return false
        val tld = labels.last()
        if (tld.length < 2 || tld.none { it.isLetter() }) return false
        return labels.all { label -> label.isNotEmpty() && label.all { it.isLetterOrDigit() || it == '-' || it == '_' } }
    }

    fun normalizeInput(raw: String, engine: SearchEngine): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        if (isHttp(s)) return s
        if (looksLikeUrl(s)) return "https://$s"
        return engine.searchUrl(s)
    }

    /** The tidy text shown in the address field: host + path, no scheme, no www, no query. */
    fun displayUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        if (!isHttp(s)) return s
        s = s.substringAfter("://")
        val hash = s.indexOf('#')
        if (hash >= 0) s = s.substring(0, hash)
        val slash = s.indexOf('/')
        val query = s.indexOf('?')
        var hostPart: String
        var path: String
        when {
            slash >= 0 && query >= 0 && query > slash -> {
                hostPart = s.substring(0, slash)
                path = s.substring(slash, query)
            }
            slash >= 0 && query >= 0 && query < slash -> {
                hostPart = s.substring(0, query)
                path = ""
            }
            slash >= 0 -> {
                hostPart = s.substring(0, slash)
                path = s.substring(slash)
            }
            query >= 0 -> {
                hostPart = s.substring(0, query)
                path = ""
            }
            else -> {
                hostPart = s
                path = ""
            }
        }
        hostPart = hostPart.substringAfterLast('@')
        val colon = hostPart.lastIndexOf(':')
        if (colon > 0 && hostPart.substring(colon + 1).all { it.isDigit() }) hostPart = hostPart.substring(0, colon)
        if (hostPart.startsWith("www.", ignoreCase = true)) hostPart = hostPart.substring(4)
        while (path.endsWith("/")) path = path.dropLast(1)
        return hostPart + path
    }

    /** Key used to match a page URL across visits; ignores scheme case and trailing slash. */
    fun pageKey(url: String?): String {
        if (url.isNullOrBlank()) return ""
        var s = url.trim()
        val hash = s.indexOf('#')
        if (hash >= 0) s = s.substring(0, hash)
        val scheme = s.indexOf("://")
        if (scheme >= 0) {
            val name = s.substring(0, scheme).lowercase(Locale.US)
            val rest = s.substring(scheme + 3)
            val host = hostOf(s)
            val slash = rest.indexOf('/')
            val tail = if (slash >= 0) rest.substring(slash) else ""
            s = "$name://$host$tail"
        }
        while (s.endsWith("/")) s = s.dropLast(1)
        return s
    }

    fun sameHost(a: String?, b: String?): Boolean {
        val ha = hostOf(a)
        val hb = hostOf(b)
        return ha.isNotEmpty() && ha == hb
    }
}
