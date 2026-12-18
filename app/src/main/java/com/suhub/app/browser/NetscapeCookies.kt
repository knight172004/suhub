package com.suhub.app.browser

import java.util.Locale

/**
 * Builds a Netscape cookies.txt file from the cookie headers the WebView session holds, so
 * yt-dlp treats the download as signed in exactly as the browser would. Pure Kotlin, unit tested.
 */
object NetscapeCookies {

    /** Splits a CookieManager header such as "sid=abc; lang=en" into name/value pairs. */
    fun parseHeader(header: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for (raw in header.split(';')) {
            val pair = raw.trim()
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val name = pair.substring(0, eq).trim()
            val value = pair.substring(eq + 1).trim()
            if (name.isEmpty()) continue
            out.add(name to value)
        }
        return out
    }

    private fun isAddress(host: String): Boolean =
        host.contains(':') || host.matches(Regex("""[0-9]+(\.[0-9]+){3}"""))

    /**
     * One line per cookie for each host the session answered for. Parent hosts get a dotted
     * domain so the cookie reaches their subdomains; an IP address is written exactly.
     * Returns an empty string when there is nothing to write.
     */
    fun build(hosts: List<Pair<String, String>>): String {
        val lines = ArrayList<String>()
        val seen = HashSet<String>()
        for ((rawHost, header) in hosts) {
            val host = rawHost.trim().lowercase(Locale.US).trimStart('.')
            if (host.isEmpty() || header.isBlank()) continue
            val address = isAddress(host)
            val domain = if (address) host else "." + host
            val includeSub = if (address) "FALSE" else "TRUE"
            for ((name, value) in parseHeader(header)) {
                val key = domain + "|" + name
                if (!seen.add(key)) continue
                lines.add(listOf(domain, includeSub, "/", "FALSE", "0", name, value).joinToString("\t"))
            }
        }
        if (lines.isEmpty()) return ""
        return "# Netscape HTTP Cookie File\n# Written by Suhub from the browser session.\n" +
            lines.joinToString("\n") + "\n"
    }

    /**
     * Hosts to read cookies for: the target host and its parents plus the page host and its
     * parents. Each cookie is written under its own domain, so it still only reaches that domain.
     */
    fun hostsFor(url: String, pageUrl: String): List<String> {
        val out = LinkedHashSet<String>()
        val urlHost = BrowserUrl.hostOf(url)
        if (urlHost.isNotEmpty()) out.addAll(HeaderScope.lookupHosts(urlHost))
        val pageHost = BrowserUrl.hostOf(pageUrl)
        if (pageHost.isNotEmpty()) out.addAll(HeaderScope.lookupHosts(pageHost))
        return out.toList()
    }
}
