package com.suhub.app

import java.net.HttpURLConnection
import java.util.Locale

/**
 * Turns a real failed download into a short class plus the exact line the engine or the server
 * returned. A 401 or 403 that arrives while a page referer was sent is the CDN refusing the
 * request (access denied or hotlink protection), never a login wall; only an explicit login
 * answer without a referer reads as Login required.
 */
object DownloadErrors {
    private val codeRe = Regex("""\b(?:http(?:\s+error)?\s*)?(401|403|404|410)\b""", RegexOption.IGNORE_CASE)
    private const val MAX_LINE = 140

    const val LOGIN = "Login required"
    const val ACCESS = "Access denied"
    const val HOTLINK = "Hotlink protection"
    const val EXPIRED = "Session expired"
    const val MANIFEST = "Unavailable manifest"
    const val UNSUPPORTED = "Unsupported stream"
    const val DRM = "DRM protected"
    const val NO_VARIANT = FormatSelect.NO_VARIANT
    const val TIMEOUT = "Connection timed out"
    const val NETWORK = "No network: check the VPN or connection, then Retry"
    const val FAILED = "Download failed"

    private val known = setOf(LOGIN, ACCESS, HOTLINK, EXPIRED, MANIFEST, UNSUPPORTED, DRM, NO_VARIANT, TIMEOUT, NETWORK, FAILED)

    /** The first meaningful line of an engine or server error, with the ERROR prefix removed. */
    private fun firstLine(raw: String?): String =
        raw.orEmpty()
            .replace("\r", "")
            .lineSequence()
            .map { it.replace("ERROR:", "").trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("WARNING:") && !it.startsWith("Traceback") }
            ?.trim()
            .orEmpty()

    /** The exact line the engine or server gave, shortened so it fits on a row. */
    fun shortLine(raw: String?): String {
        val line = firstLine(raw)
        return if (line.length <= MAX_LINE) line else line.take(MAX_LINE - 1).trimEnd() + "…"
    }

    /** The class of the failure, without the detail line. */
    fun classify(raw: String?, timedOut: Boolean = false, hadReferer: Boolean = false): String {
        if (timedOut) return TIMEOUT
        val text = firstLine(raw)
        if (text.isEmpty()) return FAILED
        val lower = text.lowercase(Locale.US)
        if (lower.contains("timed out") || lower.contains("timeout")) return TIMEOUT
        if (lower.contains("unable to resolve host") || lower.contains("unknownhost") ||
            lower.contains("network is unreachable") || lower.contains("unable to connect") ||
            lower.contains("connection reset by peer")
        ) return NETWORK
        if (FormatSelect.isImageOnlyError(lower)) return NO_VARIANT
        val expiredWords = lower.contains("token expired") || lower.contains("expired token") ||
            lower.contains("expired url") || lower.contains("link expired") ||
            lower.contains("session expired") || lower.contains("signature expired")
        if (expiredWords) return EXPIRED
        val authWords = lower.contains("login required") || lower.contains("sign in") ||
            lower.contains("not logged in") || lower.contains("credentials") ||
            lower.contains("authentication")
        val hotlink = lower.contains("hotlink") || lower.contains("referer") ||
            lower.contains("referrer") || lower.contains("signed") || lower.contains("expired")
        val code = codeRe.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        if (code == 401) {
            if (!hadReferer) return LOGIN
            return if (hotlink) HOTLINK else ACCESS
        }
        if (code == 403) {
            if (hotlink) return HOTLINK
            if (hadReferer) return ACCESS
            return if (authWords) LOGIN else ACCESS
        }
        if (code == 404 || code == 410) return EXPIRED
        if (lower.contains("unauthorized")) return if (hadReferer) ACCESS else LOGIN
        if (lower.contains("forbidden")) {
            if (hotlink) return HOTLINK
            if (hadReferer) return ACCESS
            return if (authWords) LOGIN else ACCESS
        }
        if (lower.contains("not found") || lower.contains("gone")) return EXPIRED
        if (lower.contains("widevine") || lower.contains("fairplay") || lower.contains("playready") ||
            lower.contains("sample-aes") || lower.contains("drm")
        ) {
            return DRM
        }
        if (lower.contains("manifest") || lower.contains("playlist") || lower.contains("m3u8") ||
            lower.contains("mpd") || lower.contains("parse")
        ) {
            if (lower.contains("no video formats") || lower.contains("unsupported url") || lower.contains("unsupported")) {
                return UNSUPPORTED
            }
            return MANIFEST
        }
        if (lower.contains("unsupported") || lower.contains("no video formats")) return UNSUPPORTED
        return text
    }

    /** The class, followed by the engine's own error line so the server's answer is visible on the row. */
    fun message(raw: String?, timedOut: Boolean = false, hadReferer: Boolean = false): String {
        val label = classify(raw, timedOut, hadReferer)
        val line = shortLine(raw)
        if (line.isBlank() || label == line) return label
        if (label !in known) return label
        return label + " · " + line
    }
    /** HTTP status line plus the first line of the server's answer, shared by our downloaders. */
    fun httpError(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val reason = conn.responseMessage.orEmpty().trim()
        val raw = conn.errorStream?.let { stream ->
            try {
                stream.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (_: Throwable) {
                ""
            }
        }.orEmpty()
        val serverLine = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val head = if (reason.isBlank()) "HTTP " + code else "HTTP " + code + " " + reason
        return if (serverLine.isBlank()) head else head + ": " + serverLine.take(100)
    }

}
