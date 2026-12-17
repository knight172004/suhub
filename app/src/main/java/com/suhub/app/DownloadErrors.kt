package com.suhub.app

import com.suhub.app.browser.MediaDetect
import java.util.Locale

/** Maps a real failed download to one of the specific media statuses the UI shows. */
object DownloadErrors {
    private val authCode = Regex("""\b(?:http(?:\s+error)?\s*)?(401|403)\b""", RegexOption.IGNORE_CASE)
    private val expiredCode = Regex("""\b(?:http(?:\s+error)?\s*)?(404|410)\b""", RegexOption.IGNORE_CASE)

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
        if (authCode.containsMatchIn(text) || lower.contains("unauthorized") || lower.contains("forbidden")) {
            return MediaDetect.REFUSE_AUTH
        }
        if (expiredCode.containsMatchIn(text) || lower.contains("not found") || lower.contains("gone")) {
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
