package com.suhub.app.browser

import org.json.JSONObject
import java.util.Locale

/**
 * Captures the page's own authorization headers for one media host and replays them only to
 * that host or its subdomains. Cookies, Referer and User-Agent travel in their own fields.
 */
object MediaAuth {
    private val allowed = setOf(
        "authorization",
        "proxy-authorization",
        "x-auth-token",
        "x-api-key",
        "x-access-token",
        "x-session-token",
        "x-csrf-token",
        "x-xsrf-token",
        "x-token"
    )
    private const val MAX_VALUE = 4096
    private const val MAX_HEADERS = 8

    data class Scoped(val host: String, val headers: Map<String, String>)

    /** Picks only auth headers from a WebView request, bound to the request URL's host. */
    fun capture(headers: Map<String, String>?, url: String): String {
        if (headers == null || headers.isEmpty()) return ""
        val host = BrowserUrl.hostOf(url).lowercase(Locale.US)
        if (host.isEmpty()) return ""
        val kept = LinkedHashMap<String, String>()
        for ((rawName, value) in headers) {
            if (kept.size >= MAX_HEADERS) break
            val name = rawName.trim()
            val lower = name.lowercase(Locale.US)
            if (lower !in allowed) continue
            val clean = value.trim().replace("\r", "").replace("\n", "")
            if (clean.isEmpty() || clean.length > MAX_VALUE) continue
            kept[name] = clean
        }
        if (kept.isEmpty()) return ""
        return encode(Scoped(host, kept))
    }

    fun encode(scoped: Scoped): String {
        val root = JSONObject()
        root.put("host", scoped.host.lowercase(Locale.US))
        val arr = org.json.JSONArray()
        scoped.headers.forEach { (name, value) ->
            val o = JSONObject()
            o.put("n", name)
            o.put("v", value)
            arr.put(o)
        }
        root.put("h", arr)
        return root.toString()
    }

    fun decode(raw: String?): Scoped? {
        if (raw.isNullOrBlank()) return null
        return try {
            val root = JSONObject(raw)
            val host = root.optString("host", "").trim().lowercase(Locale.US)
            if (host.isEmpty()) return null
            val arr = root.optJSONArray("h") ?: return null
            val headers = LinkedHashMap<String, String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("n", "").trim()
                val value = o.optString("v", "")
                if (name.isEmpty() || value.isEmpty()) continue
                if (name.lowercase(Locale.US) !in allowed) continue
                headers[name] = value
            }
            if (headers.isEmpty()) null else Scoped(host, headers)
        } catch (_: Throwable) {
            null
        }
    }

    /** Headers safe to send to [url], empty when the url is outside the captured host. */
    fun headersFor(raw: String?, url: String): Map<String, String> {
        val scoped = decode(raw) ?: return emptyMap()
        if (!HeaderScope.hostMatches(scoped.host, url)) return emptyMap()
        return scoped.headers
    }
}
