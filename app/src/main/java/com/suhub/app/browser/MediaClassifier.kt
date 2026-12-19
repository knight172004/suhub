package com.suhub.app.browser

import java.net.URLDecoder
import java.util.Locale

enum class MediaKind(val label: String, val audio: Boolean) {
    MP4("MP4", false),
    WEBM("WEBM", false),
    HLS("HLS", false),
    DASH("DASH", false),
    MP3("MP3", true),
    M4A("M4A", true)
}

data class MediaItem(
    val url: String,
    val kind: MediaKind,
    val name: String,
    val host: String,
    val pageUrl: String
)

/** Classifies media URLs, drops HLS/DASH segments and decides what counts as a direct file. */
object MediaClassifier {
    const val CAP = 40

    private val extKinds = mapOf(
        "mp4" to MediaKind.MP4,
        "webm" to MediaKind.WEBM,
        "m3u8" to MediaKind.HLS,
        "mpd" to MediaKind.DASH,
        "mp3" to MediaKind.MP3,
        "m4a" to MediaKind.M4A
    )
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
    private val videoExts = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts", "m3u8", "mpd")
    private val segmentExts = setOf("ts", "m4s", "m4f")
    private val directExts = setOf("mp4", "mp3", "zip", "pdf", "apk")
    private val segmentName = Regex("""(?:^|[/_-])seg(?:ment)?[-_]?\d+\.(?:ts|m4s|mp4|m4f)$""", RegexOption.IGNORE_CASE)

    fun pathOf(url: String): String {
        var s = url.trim()
        val scheme = s.indexOf("://")
        if (scheme >= 0) s = s.substring(scheme + 3)
        val hash = s.indexOf('#')
        if (hash >= 0) s = s.substring(0, hash)
        val query = s.indexOf('?')
        val limit = if (query >= 0) query else s.length
        val slash = s.indexOf('/')
        return if (slash >= 0 && slash < limit) s.substring(slash, limit) else ""
    }

    fun queryOf(url: String): String {
        val s = url.trim()
        val hash = s.indexOf('#')
        val clean = if (hash >= 0) s.substring(0, hash) else s
        val query = clean.indexOf('?')
        return if (query >= 0) clean.substring(query + 1) else ""
    }

    fun extensionOf(url: String): String {
        val path = pathOf(url).lowercase(Locale.US)
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.length - 1) return ""
        val ext = name.substring(dot + 1)
        return if (ext.all { it.isLetterOrDigit() } && ext.length <= 6) ext else ""
    }

    fun isHlsSegment(url: String): Boolean {
        val path = pathOf(url).lowercase(Locale.US)
        val ext = extensionOf(url)
        if (ext in segmentExts) return true
        if (segmentName.containsMatchIn(path)) return true
        val query = queryOf(url).lowercase(Locale.US)
        if (query.contains("bytestart=") || query.contains("byteend=")) return true
        if (query.contains("range=") && ext in setOf("mp4", "m4s", "ts")) return true
        return false
    }

    /** True for any video/audio URL, including segments; the blocker never touches these. */
    fun isMediaRequest(url: String): Boolean {
        val ext = extensionOf(url)
        return ext in audioExts || ext in videoExts || ext in segmentExts
    }

    fun classifyUrl(url: String): MediaKind? {
        if (!BrowserUrl.isHttp(url)) return null
        if (isHlsSegment(url)) return null
        return extKinds[extensionOf(url)]
    }

    fun classifyContentType(contentType: String?): MediaKind? {
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return when (ct) {
            "video/mp4" -> MediaKind.MP4
            "video/webm" -> MediaKind.WEBM
            "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl" -> MediaKind.HLS
            "application/dash+xml" -> MediaKind.DASH
            "audio/mpeg", "audio/mp3" -> MediaKind.MP3
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> MediaKind.M4A
            else -> null
        }
    }

    fun nameOf(url: String): String {
        val path = pathOf(url)
        val last = path.substringAfterLast('/').trim()
        if (last.isNotEmpty()) {
            val decoded = try {
                URLDecoder.decode(last, "UTF-8")
            } catch (_: Throwable) {
                last
            }
            if (decoded.isNotBlank()) return decoded
        }
        val host = BrowserUrl.hostOf(url)
        return host.ifBlank { "media" }
    }

    fun itemFor(url: String, pageUrl: String): MediaItem? {
        val kind = classifyUrl(url) ?: return null
        return MediaItem(
            url = url,
            kind = kind,
            name = nameOf(url),
            host = BrowserUrl.hostOf(url),
            pageUrl = pageUrl
        )
    }

    fun addMedia(existing: List<MediaItem>, item: MediaItem, cap: Int = CAP): List<MediaItem> {
        if (existing.any { it.url == item.url }) return existing
        if (existing.size >= cap) return existing
        return existing + item
    }

    /** Host plus path, so the same media with a different query token matches. */
    fun mediaKey(url: String): String =
        BrowserUrl.hostOf(url).lowercase(Locale.US) + pathOf(url).lowercase(Locale.US)

    /**
     * Drops a child playlist (index-v1-a1.m3u8) when the master playlist that lists it is also in
     * the list, so one stream shows as one row. A child with no master present stays.
     */
    fun withoutVariantChildren(items: List<MediaItem>, variantsOf: Map<String, List<String>>): List<MediaItem> {
        if (items.size <= 1 || variantsOf.isEmpty()) return items
        val present = items.map { mediaKey(it.url) }.toSet()
        val masters = variantsOf.filterKeys { mediaKey(it) in present }
        val masterKeys = masters.keys.map { mediaKey(it) }.toSet()
        val children = masters.values.flatten().map { mediaKey(it) }.toSet()
        return items.filterNot { it.kind == MediaKind.HLS && mediaKey(it.url) in children && mediaKey(it.url) !in masterKeys }
    }

    /** Same collapse for the engine's detected resources, keyed by each resource's own variants. */
    fun withoutVariantChildResources(resources: List<DetectedResource>): List<DetectedResource> {
        if (resources.size <= 1) return resources
        val present = resources.map { mediaKey(it.url) }.toSet()
        val masters = resources.filter { it.variants.isNotEmpty() && mediaKey(it.url) in present }
        val masterKeys = masters.map { mediaKey(it.url) }.toSet()
        val children = masters.flatMap { r -> r.variants.map { mediaKey(it.url) } }.toSet()
        return resources.filterNot {
            (it.kind == ResourceKind.VIDEO || it.kind == ResourceKind.AUDIO) &&
                mediaKey(it.url) in children && mediaKey(it.url) !in masterKeys
        }
    }

    fun isDirectFile(url: String, contentDisposition: String?): Boolean {
        if (isHlsSegment(url)) return false
        if (extensionOf(url) in directExts) return true
        val cd = contentDisposition?.lowercase(Locale.US) ?: return false
        return cd.contains("attachment") || cd.contains("filename=") || cd.contains("filename*=")
    }

    /** A file link with no extension behind octet-stream or a download response still counts. */
    fun isDirectFile(url: String, contentDisposition: String?, mime: String?): Boolean {
        if (isDirectFile(url, contentDisposition)) return true
        val m = mime?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return false
        if (m == "application/octet-stream" || m == "binary/octet-stream" || m == "application/force-download") return true
        if (m.startsWith("video/") || m.startsWith("audio/")) return true
        return m == "application/pdf" || m == "application/zip" || m == "application/x-zip-compressed" ||
            m == "application/vnd.android.package-archive"
    }

    fun fileName(disposition: String?, url: String): String {
        val fromHeader = fromDisposition(disposition)
        if (fromHeader.isNotBlank()) return fromHeader
        val guess = nameOf(url)
        return guess.ifBlank { "download" }
    }

    private fun fromDisposition(disposition: String?): String {
        if (disposition.isNullOrBlank()) return ""
        val star = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)''([^;]+)""").find(disposition)
        if (star != null) {
            val raw = star.groupValues[1].trim().trim('"')
            return try {
                URLDecoder.decode(raw, "UTF-8")
            } catch (_: Throwable) {
                raw
            }
        }
        val plain = Regex("""filename\s*=\s*"([^"]+)"|filename\s*=\s*([^;]+)""").find(disposition) ?: return ""
        return plain.groupValues[1].ifBlank { plain.groupValues[2] }.trim().trim('"')
    }
}
