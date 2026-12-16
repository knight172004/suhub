package com.suhub.app.browser

import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPInputStream

/** Network level ad blocker: host list matching plus path patterns. Media is never blocked. */
object Blocker {

    /** Decodes the bundled compressed host list (gzip + base64) and parses it. */
    fun decodeBundled(encoded: String): Set<String> {
        if (encoded.isBlank()) return emptySet()
        return try {
            val packed = Base64.getMimeDecoder().decode(encoded.trim())
            val text = GZIPInputStream(ByteArrayInputStream(packed))
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            parseHosts(text)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private val pathPatterns = listOf(
        Regex(
            """(?:^|/)(?:ads?|adserver|adservice|advert(?:isement|ising)?s?|banners?|prebid|gampad|pagead|adx|adunit|adframe|adslot|adsbygoogle|doubleclick)(?:[/._-]|$)""",
            RegexOption.IGNORE_CASE
        ),
        Regex("""(?:^|/)adsbygoogle\.js""", RegexOption.IGNORE_CASE),
        Regex("""(?:^|/)(?:gpt|pubads_impl|prebid[^/]*|analytics)\.js""", RegexOption.IGNORE_CASE)
    )
    private val adQuery = Regex("""[?&](?:ad|ad_id|adid|adunit|adslot|adserver)=[^&]+""", RegexOption.IGNORE_CASE)

    fun parseHosts(text: String): Set<String> =
        text.lineSequence()
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .filter { it.none { ch -> ch.isWhitespace() } }
            .toSet()

    /** Matches the host exactly or through any parent domain in the list. */
    fun isBlockedHost(host: String, hosts: Set<String>): Boolean {
        if (hosts.isEmpty()) return false
        var h = host.lowercase(Locale.US).trimEnd('.')
        if (h.isEmpty()) return false
        if (hosts.contains(h)) return true
        var dot = h.indexOf('.')
        while (dot > 0) {
            h = h.substring(dot + 1)
            if (hosts.contains(h)) return true
            dot = h.indexOf('.')
        }
        return false
    }

    fun matchesPath(url: String): Boolean {
        val body = url.substringAfter("://", url)
        val slash = body.indexOf('/')
        if (slash < 0) return false
        val pathAndQuery = "/" + body.substring(slash + 1).lowercase(Locale.US)
        if (pathAndQuery == "/") return false
        if (pathPatterns.any { it.containsMatchIn(pathAndQuery) }) return true
        return adQuery.containsMatchIn(pathAndQuery)
    }

    fun isBlocked(
        url: String,
        shieldOn: Boolean,
        hosts: Set<String>,
        isMainFrame: Boolean = false,
        acceptHeader: String? = null
    ): Boolean {
        if (!shieldOn) return false
        if (!BrowserUrl.isHttp(url)) return false
        if (MediaClassifier.isMediaRequest(url)) return false
        val accept = acceptHeader?.lowercase(Locale.US) ?: ""
        if (accept.startsWith("video/") || accept.startsWith("audio/")) return false
        val host = BrowserUrl.hostOf(url)
        if (host.isEmpty()) return false
        if (isBlockedHost(host, hosts)) return true
        if (!isMainFrame && matchesPath(url)) return true
        return false
    }
}
