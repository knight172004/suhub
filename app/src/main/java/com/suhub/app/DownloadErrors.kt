package com.suhub.app

import com.suhub.app.browser.MediaDetect
import java.util.Locale

/** Maps a real failed download to one of the specific media statuses the UI shows. */
object DownloadErrors {
    private val codeRe = Regex("""\b(?:http(?:\s+error)?\s*)?(401|403|404|410)\b""", RegexOption.IGNORE_CASE)

    fun message(raw: String?, timedOut: Boolean = false): String {
        if (timedOut) return "Connection timed out"
        val text = raw
            ?.replace("ERROR: ", "")
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) return "Download failed"
        val lower = text.lowercase(Locale.US)
        if (lower.contains("timed out") || lower.contains("timeout")) return "Connection timed out"
        val code = codeRe.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val authWords = lower.contains("unauthorized") || lower.contains("login") ||
            lower.contains("sign in") || lower.contains("authentication") ||
            lower.contains("credentials")
        val expiredWords = lower.contains("token expired") || lower.contains("expired token") ||
            lower.contains("expired url") || lower.contains("link expired") ||
            lower.contains("session expired") || lower.contains("signature expired")
        if (expiredWords) return MediaDetect.REFUSE_EXPIRED
        if (code == 401) return MediaDetect.REFUSE_AUTH
        if (code == 403) {
            val hotlink = lower.contains("hotlink") || lower.contains("referer") ||
                lower.contains("referrer") || lower.contains("signed") || lower.contains("expired")
            return if (authWords || !hotlink) MediaDetect.REFUSE_AUTH else MediaDetect.REFUSE_ACCESS
        }
        if (code == 404 || code == 410) return MediaDetect.REFUSE_EXPIRED
        if (lower.contains("unauthorized")) return MediaDetect.REFUSE_AUTH
        if (lower.contains("forbidden")) {
            val hotlink = lower.contains("hotlink") || lower.contains("referer") || lower.contains("referrer")
            return if (authWords || !hotlink) MediaDetect.REFUSE_AUTH else MediaDetect.REFUSE_ACCESS
        }
        if (lower.contains("not found") || lower.contains("gone")) {
            return MediaDetect.REFUSE_EXPIRED
        }
        if (lower.contains("widevine") || lower.contains("fairplay") || lower.contains("playready") ||
            lower.contains("sample-aes") || lower.contains("drm")
        ) {
            return MediaDetect.REFUSE_DRM
        }
        if (lower.contains("manifest") || lower.contains("playlist") || lower.contains("m3u8") ||
            lower.contains("mpd") || lower.contains("parse")
        ) {
            if (lower.contains("no video formats") || lower.contains("unsupported url") || lower.contains("unsupported")) {
                return MediaDetect.REFUSE_UNSUPPORTED
            }
            return MediaDetect.REFUSE_MANIFEST
        }
        if (lower.contains("unsupported") || lower.contains("no video formats")) {
            return MediaDetect.REFUSE_UNSUPPORTED
        }
        return text
    }
}
