package com.suhub.app

import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaVariant
import java.io.File
import java.util.Locale

/** One segment of an HLS media playlist, resolved against the playlist URL. */
data class HlsSegment(
    val uri: String,
    val durationSec: Double,
    val sequence: Long,
    val byteRange: String = "",
    val byteRangeOffset: Long = -1L,
    val keyUri: String = "",
    val keyIv: String = ""
)

/** A parsed HLS media playlist: segments, optional map/init segment and a precise refusal when unusable. */
data class MediaPlaylist(
    val segments: List<HlsSegment> = emptyList(),
    val initUri: String = "",
    val durationSec: Long = 0L,
    val live: Boolean = false,
    val encrypted: Boolean = false,
    val refusal: String = ""
)

/** Segment checkpoint for a paused or killed Suhub HLS/DASH download; kept in the task temp folder. */
object HlsCheckpoint {
    fun read(doneFile: File, total: Int): Int {
        if (total <= 0 || !doneFile.exists()) return 0
        val raw = try {
            doneFile.readText().trim()
        } catch (_: Throwable) {
            return 0
        }
        return raw.toIntOrNull()?.coerceIn(0, total) ?: 0
    }

    fun write(doneFile: File, done: Int) {
        try {
            doneFile.writeText(done.toString())
        } catch (_: Throwable) {
        }
    }
}

/**
 * Our own HLS engine (no yt-dlp): parses playlists, refuses webp/image/storyboard renditions,
 * lists every real video variant and prepares a media playlist ready for the segment downloader.
 */
object HlsEngine {
    const val REFUSE_DRM = "DRM protected: Suhub identifies it and never bypasses it."
    const val REFUSE_EMPTY = "Unavailable manifest: no media segments"
    const val REFUSE_NESTED = "Unavailable manifest: nested playlists"

    private val imageExts = setOf("webp", "jpg", "jpeg", "png", "gif", "avif", "bmp", "heic", "svg")
    private val imageWords = setOf("webp", "jpeg", "jpg", "png", "gif", "avif", "bmp", "heic", "svg")

    fun isImageCodec(codecs: String): Boolean {
        val c = codecs.lowercase(Locale.US)
        if (c.isBlank()) return false
        if (c.contains("image/")) return true
        return c.split(',').any { part ->
            val p = part.trim().substringBefore('.')
            p in imageWords || part.contains("webp") || part.contains("jpeg") || part.contains("png")
        }
    }

    fun isImageUrl(url: String): Boolean {
        val clean = url.trim().substringBefore('?').substringBefore('#').lowercase(Locale.US)
        val file = clean.substringAfterLast('/')
        val ext = if (file.contains('.')) file.substringAfterLast('.') else ""
        return ext in imageExts
    }

    /** True for a rendition that is an image, storyboard or trick-play preview, never a video. */
    fun isImageRendition(url: String, codecs: String, label: String = ""): Boolean {
        val l = label.lowercase(Locale.US)
        return isImageCodec(codecs) || isImageUrl(url) || l.contains("storyboard") || l.contains("thumbnail") ||
            l.contains("preview")
    }

    fun imageName(codecs: String, url: String): String {
        if (isImageCodec(codecs)) {
            val c = codecs.lowercase(Locale.US)
            for (word in listOf("webp", "jpeg", "jpg", "png", "avif", "gif")) {
                if (c.contains(word)) return "image/$word"
            }
            return "image"
        }
        val clean = url.substringBefore('?').lowercase(Locale.US)
        val ext = clean.substringAfterLast('.', "")
        return if (ext in imageExts) "image/$ext" else "preview"
    }

    /** Best downloadable real video variant: highest resolution, then highest bitrate. */
    fun bestVideo(variants: List<MediaVariant>): MediaVariant? =
        variants.filter { !it.audioOnly && it.refusal.isBlank() && !isImageRendition(it.url, it.codecs, it.label) }
            .maxWithOrNull(compareBy<MediaVariant> { it.height }.thenBy { it.bandwidthKbps })

    /** Parses a media playlist into segment URLs, init segment, duration, AES-128 key info and refusal. */
    fun parseMediaPlaylist(text: String, baseUrl: String): MediaPlaylist {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return MediaPlaylist(refusal = REFUSE_EMPTY)
        if (!trimmed.contains("#EXTM3U") && !trimmed.contains("#EXTINF")) {
            val refusal = if (trimmed.startsWith("<")) MediaDetect.REFUSE_NOT_STREAM else MediaDetect.REFUSE_MANIFEST
            return MediaPlaylist(refusal = refusal)
        }
        if (trimmed.contains("#EXT-X-STREAM-INF") || trimmed.contains("#EXT-X-MEDIA:")) {
            return MediaPlaylist(refusal = "Master playlist: choose a variant first")
        }
        val lines = text.lines()
        val segments = ArrayList<HlsSegment>()
        var initUri = ""
        var duration = 0.0
        var pendingDur = -1.0
        var nextSeq = 0L
        var pendingRange = ""
        var pendingOffset = -1L
        var lastEnd = -1L
        var keyUri = ""
        var keyIv = ""
        var endList = false
        var encrypted = false
        var drm = false
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    nextSeq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-ENDLIST") -> endList = true
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = ManifestAttrs.of(line.substringAfter(':').trim())["URI"].orEmpty()
                    if (uri.isNotBlank()) initUri = MediaDetect.resolveUrl(baseUrl, uri).orEmpty()
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = ManifestAttrs.of(line.substringAfter(':').trim())
                    val method = attrs["METHOD"].orEmpty().uppercase(Locale.US)
                    val keyFormat = attrs["KEYFORMAT"].orEmpty()
                    val formatOk = keyFormat.isBlank() || keyFormat.equals("identity", ignoreCase = true)
                    when {
                        method.isBlank() || method == "NONE" -> {
                            keyUri = ""
                            keyIv = ""
                        }
                        method.contains("SAMPLE-AES") || !formatOk -> drm = true
                        method == "AES-128" -> {
                            val resolved = MediaDetect.resolveUrl(baseUrl, attrs["URI"].orEmpty().trim()).orEmpty()
                            if (resolved.isNotBlank()) {
                                keyUri = resolved
                                keyIv = attrs["IV"].orEmpty().trim()
                                encrypted = true
                            } else {
                                encrypted = true
                            }
                        }
                        else -> drm = true
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDur = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val spec = line.substringAfter(':').trim()
                    val len = spec.substringBefore('@').toLongOrNull() ?: 0L
                    val off = spec.substringAfter('@', "").toLongOrNull()
                    if (len > 0L) {
                        val start = off ?: lastEnd
                        if (start >= 0L) {
                            pendingRange = "bytes=" + start + "-" + (start + len - 1L)
                            pendingOffset = start
                            lastEnd = start + len
                        }
                    }
                }
                line.startsWith("#") -> {}
                else -> {
                    val uri = MediaDetect.resolveUrl(baseUrl, line)
                    if (uri != null) {
                        val dur = if (pendingDur >= 0.0) pendingDur else 0.0
                        segments.add(
                            HlsSegment(
                                uri, dur, nextSeq + segments.size, pendingRange, pendingOffset,
                                keyUri = keyUri, keyIv = keyIv
                            )
                        )
                        duration += dur
                    }
                    pendingDur = -1.0
                    pendingRange = ""
                    pendingOffset = -1L
                }
            }
        }
        val refusal = when {
            drm -> REFUSE_DRM
            segments.isEmpty() -> REFUSE_EMPTY
            else -> ""
        }
        return MediaPlaylist(
            segments = segments,
            initUri = initUri,
            durationSec = duration.toLong(),
            live = !endList && segments.isNotEmpty(),
            encrypted = encrypted,
            refusal = refusal
        )
    }
}