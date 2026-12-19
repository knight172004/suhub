package com.suhub.app.browser

import com.suhub.app.FormatSelect
import com.suhub.app.HlsEngine
import java.net.URL
import java.net.URLDecoder
import java.util.Locale

enum class ResourceKind(val label: String) { VIDEO("Video"), AUDIO("Audio"), IMAGE("Image"), OTHER("Other") }

enum class ResourceOrigin { HTML5, DIRECT, HLS, DASH, SCRIPT, REQUEST }

data class MediaVariant(
    val id: String,
    val label: String,
    val url: String,
    val bandwidthKbps: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val codecs: String = "",
    val audioOnly: Boolean = false,
    val selector: String = "",
    val group: String = "",
    val engineId: String = "",
    val format: String = "",
    val sizeBytes: Long = 0L,
    val refusal: String = ""
)

data class PageResource(
    val url: String,
    val kind: ResourceKind,
    val origin: ResourceOrigin,
    val format: String
)

data class ManifestInfo(
    val variants: List<MediaVariant> = emptyList(),
    val durationSec: Long = 0L,
    val drm: String = "",
    val refusal: String = "",
    val skipped: List<String> = emptyList()
)

/** Pure JVM media detection: classification, page extraction, HLS/DASH parsing, ad and DRM rules. */
object MediaDetect {
    const val REFUSE_DRM = "DRM protected: Suhub identifies it and never bypasses it."
    const val REFUSE_AUTH = "Login required: sign in on the page, then refresh."
    const val REFUSE_ACCESS = "Access denied: the link may be expired or need the page session. Refresh the page and try again."
    const val REFUSE_EXPIRED = "Session expired: refresh the page and play it again."
    const val REFUSE_MANIFEST = "Unavailable manifest: the site did not return a readable playlist."
    const val REFUSE_NOT_STREAM = REFUSE_MANIFEST
    const val REFUSE_UNSUPPORTED = "Unsupported stream."

    private val videoExts = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts", "avi", "flv")
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "weba")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "svg", "ico")
    private val otherExts = setOf(
        "zip", "pdf", "apk", "rar", "7z", "iso", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "srt", "vtt", "ass", "ssa"
    )
    private val unsupportedExts = setOf("ism", "isml", "f4m", "f4v")

    private val trackerHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "google-analytics.com", "googletagmanager.com",
        "googleadservices.com", "adservice.google.com", "connect.facebook.net", "scorecardresearch.com",
        "taboola.com", "outbrain.com", "adsrvr.org", "criteo.com", "criteo.net", "amazon-adsystem.com",
        "pubmatic.com", "quantserve.com", "moatads.com", "adnxs.com", "rubiconproject.com", "openx.net",
        "adform.net", "smartadserver.com", "casalemedia.com", "3lift.com", "adsafeprotected.com",
        "adsterra.com", "propellerads.com", "popads.net", "onclickads.net", "mgid.com",
        "spotxchange.com", "teads.tv", "imasdk.googleapis.com", "hotjar.com", "mixpanel.com",
        "segment.io", "segment.com", "amplitude.com", "branch.io", "appsflyer.com", "adjust.com"
    )
    private val trackerPathWords = listOf(
        "/ads/", "/ad/", "/adv/", "/advert", "/banner", "/popunder", "/track", "/pixel", "/beacon",
        "/analytics", "/telemetry", "/collect", "/impression"
    )

    fun extensionOf(url: String): String = MediaClassifier.extensionOf(url)

    fun isManifest(url: String): Boolean {
        val ext = extensionOf(url)
        return ext == "m3u8" || ext == "mpd"
    }

    fun isHls(url: String): Boolean = extensionOf(url) == "m3u8"

    fun isDash(url: String): Boolean = extensionOf(url) == "mpd"

    fun formatOf(url: String): String {
        val ext = extensionOf(url)
        if (ext.isNotEmpty()) {
            return when (ext) {
                "m3u8" -> "HLS"
                "mpd" -> "DASH"
                "m4v" -> "MP4"
                "m4a" -> "M4A"
                else -> ext.uppercase(Locale.US)
            }
        }
        return formatFromMime(queryMimeOf(url))
    }

    fun formatFromMime(raw: String?): String {
        val ct = raw?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            ct.contains("mpegurl") -> "HLS"
            ct.contains("dash+xml") -> "DASH"
            ct == "video/mp4" -> "MP4"
            ct == "audio/mp4" || ct == "audio/x-m4a" || ct == "audio/m4a" -> "M4A"
            ct == "video/webm" || ct == "audio/webm" -> "WEBM"
            ct == "audio/mpeg" || ct == "audio/mp3" -> "MP3"
            ct == "video/quicktime" -> "MOV"
            ct == "video/x-matroska" -> "MKV"
            ct.startsWith("video/") -> ct.substringAfter('/').uppercase(Locale.US)
            ct.startsWith("audio/") -> ct.substringAfter('/').uppercase(Locale.US)
            else -> ""
        }
    }

    fun queryMimeOf(url: String): String {
        val q = MediaClassifier.queryOf(url).replace("&amp;", "&")
        if (q.isEmpty()) return ""
        for (part in q.split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq).lowercase(Locale.US)
            if (key != "mime" && key != "mimetype" && key != "type" && key != "content-type" && key != "contenttype") continue
            val raw = part.substring(eq + 1)
            val decoded = try {
                URLDecoder.decode(raw, "UTF-8")
            } catch (_: Throwable) {
                raw
            }
            if (decoded.isNotBlank()) return decoded
        }
        return ""
    }

    fun kindFromMime(raw: String?): ResourceKind? {
        val ct = raw?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (ct.isEmpty()) return null
        if (isRejectedMime(ct)) return null
        return when {
            ct.startsWith("video/") -> ResourceKind.VIDEO
            ct == "application/vnd.apple.mpegurl" || ct == "application/x-mpegurl" ||
                ct == "audio/mpegurl" || ct == "audio/x-mpegurl" -> ResourceKind.VIDEO
            ct == "application/dash+xml" -> ResourceKind.VIDEO
            ct.startsWith("audio/") -> ResourceKind.AUDIO
            ct.startsWith("image/") -> ResourceKind.IMAGE
            ct == "application/zip" || ct == "application/pdf" || ct == "application/vnd.android.package-archive" -> ResourceKind.OTHER
            else -> null
        }
    }

    private fun isRejectedMime(raw: String): Boolean {
        val ct = raw.substringBefore(';').trim().lowercase(Locale.US)
        return ct.contains("html") || ct.contains("json") || ct.contains("javascript") ||
            ct.contains("ecmascript") || ct.contains("css") || ct == "image/svg+xml"
    }

    fun kindFromQuery(url: String): ResourceKind? {
        val mime = queryMimeOf(url)
        if (mime.isNotBlank()) {
            val kind = kindFromMime(mime)
            if (kind != null) return kind
        }
        val q = MediaClassifier.queryOf(url).replace("&amp;", "&").lowercase(Locale.US)
        if (q.isEmpty()) return null
        for (part in q.split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq)
            val value = part.substring(eq + 1)
            if (key != "mime" && key != "mimetype" && key != "type" && key != "format") continue
            if (value == "video" || value.startsWith("video%2f") || value.startsWith("video/")) return ResourceKind.VIDEO
            if (value.startsWith("audio%2f") || value.startsWith("audio/")) return ResourceKind.AUDIO
        }
        return null
    }

    fun verifiedKind(declared: ResourceKind?, contentType: String?): ResourceKind? {
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        if (ct.isEmpty()) return declared
        if (isRejectedMime(ct)) return null
        val fromMime = kindFromMime(ct)
        if (fromMime != null) {
            if (fromMime == ResourceKind.IMAGE && declared != null && declared != ResourceKind.IMAGE) return null
            return fromMime
        }
        return declared
    }

    private val iconWord = Regex("""(?:^|[/_.\-])(?:favicon|icon|icons|logo|logos|sprite|sprites|spacer|pixel|beacon|tracking|tracker)(?:[/_.\-]|$)""", RegexOption.IGNORE_CASE)
    private val thumbWord = Regex("""(?:^|[/_.\-])(?:thumb|thumbs|thumbnail|thumbnails|avatar|avatars|emoji|emojis|hqdefault|mqdefault|sddefault|maxresdefault)(?:[/_.\-]|$)""", RegexOption.IGNORE_CASE)

    fun isDroppedImageUrl(url: String): Boolean {
        val path = MediaClassifier.pathOf(url).lowercase(Locale.US)
        val ext = extensionOf(url)
        if (ext == "svg" || ext == "ico") return true
        if (iconWord.containsMatchIn(path)) return true
        if (thumbWord.containsMatchIn(path)) return true
        return false
    }

    fun isContentImage(url: String, width: Int, height: Int): Boolean {
        if (!BrowserUrl.isHttp(url)) return false
        if (isAdOrTracker(url)) return false
        if (isDroppedImageUrl(url)) return false
        if (width < 200 || height < 200) return false
        val ext = extensionOf(url)
        if (ext.isNotEmpty() && ext !in imageExts) return false
        return true
    }

    fun isLikelyMediaRequest(url: String, accept: String?): Boolean {
        if (!BrowserUrl.isHttp(url)) return false
        if (MediaClassifier.isHlsSegment(url)) return false
        val a = accept?.trim()?.lowercase(Locale.US).orEmpty()
        if (a.startsWith("text/html") || a.startsWith("application/xhtml")) return false
        if (a.startsWith("image/") || a.startsWith("font/") || a.startsWith("text/css") ||
            a.startsWith("text/javascript") || a.startsWith("application/javascript") ||
            a.startsWith("application/json") || a.startsWith("text/plain")
        ) return false
        if (a.startsWith("video/") || a.startsWith("audio/") || a.contains("mpegurl") || a.contains("dash+xml")) return true
        if (kindFromQuery(url) != null) return true
        if (MediaDetect.kindFor(url) != null) return true
        val p = MediaClassifier.pathOf(url).lowercase(Locale.US)
        if (p.contains("videoplayback") || p.contains("get_video") || p.contains("playlist") ||
            p.contains("manifest") || p.contains("stream")) return true
        return false
    }

    fun kindFor(url: String, mime: String? = null): ResourceKind? {
        if (!BrowserUrl.isHttp(url)) return null
        if (MediaClassifier.isHlsSegment(url)) return null
        val rawMime = mime?.trim().orEmpty()
        val fromMime = if (rawMime.isNotEmpty()) kindFromMime(rawMime) else null
        if (rawMime.isNotEmpty() && fromMime == null && isRejectedMime(rawMime)) return null
        if (fromMime != null) {
            if (fromMime == ResourceKind.IMAGE && isDroppedImageUrl(url)) return null
            return fromMime
        }
        val fromQuery = kindFromQuery(url)
        if (fromQuery != null) {
            if (fromQuery == ResourceKind.IMAGE && isDroppedImageUrl(url)) return null
            return fromQuery
        }
        val ext = extensionOf(url)
        val fromExt = when {
            ext == "m3u8" || ext == "mpd" -> ResourceKind.VIDEO
            ext in videoExts -> ResourceKind.VIDEO
            ext in audioExts -> ResourceKind.AUDIO
            ext in imageExts -> ResourceKind.IMAGE
            ext in otherExts -> ResourceKind.OTHER
            else -> null
        } ?: return null
        if (fromExt == ResourceKind.IMAGE && isDroppedImageUrl(url)) return null
        return fromExt
    }

    fun originFor(url: String, fromScript: Boolean = false): ResourceOrigin = when {
        isHls(url) -> ResourceOrigin.HLS
        isDash(url) -> ResourceOrigin.DASH
        fromScript -> ResourceOrigin.SCRIPT
        else -> ResourceOrigin.DIRECT
    }

    /** Base name without quality tokens, so video/audio/subtitle parts of one title group together. */
    fun groupKey(url: String): String {
        val clean = url.trim().substringBefore('#').substringBefore('?')
        val file = clean.substringAfterLast('/')
        val name = file.substringBeforeLast('.', file)
        val quality = Regex(
            """(?:^|[-_. ])(?:\d{3,4}p|\d{3,4}x\d{3,4}|4k|8k|hdr|hdr10|h264|h265|hevc|vp9|av1|aac|dash|hls|audio|video|master|playlist|index|subs|subtitle|subtitles|sub|cc|en|ar|eng|ara|english|arabic)(?=[-_. ]|$)"""
        )
        var base = name.lowercase(Locale.US)
        repeat(4) { base = quality.replace(base, "") }
        base = base.replace(Regex("""[-_. ]+\d+$"""), "").replace(Regex("""[^a-z0-9\u0600-\u06ff]+"""), " ").trim()
        if (base.isNotEmpty()) return base
        val host = BrowserUrl.hostOf(clean)
        return host.ifBlank { "media" }
    }

    fun isAdOrTracker(url: String, host: String = BrowserUrl.hostOf(url), blockedHosts: Set<String> = emptySet()): Boolean {
        val h = host.trim().lowercase(Locale.US)
        if (h.isNotEmpty()) {
            if (trackerHosts.any { h == it || h.endsWith("." + it) }) return true
            if (blockedHosts.any { it.equals(h, ignoreCase = true) || h.endsWith("." + it.lowercase(Locale.US)) }) return true
        }
        val ext = extensionOf(url)
        if (ext in videoExts || ext in audioExts || ext == "m3u8" || ext == "mpd") return false
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return trackerPathWords.any { path.contains(it) }
    }

    fun resolveUrl(baseUrl: String, raw: String): String? {
        val ref = raw.trim().replace("&amp;", "&")
        if (ref.isEmpty()) return null
        val lower = ref.lowercase(Locale.US)
        if (lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("javascript:") || lower.startsWith("mailto:")) return null
        if (lower.startsWith("http://") || lower.startsWith("https://")) return ref
        if (lower.startsWith("//")) {
            val scheme = if (baseUrl.lowercase(Locale.US).startsWith("https://")) "https:" else "http:"
            return scheme + ref
        }
        return try {
            URL(URL(baseUrl), ref).toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** Finds HTML5 video/audio/source/img files, media links and media URLs inside page scripts. */
    fun resourcesFromPage(pageUrl: String, html: String, cap: Int = 120): List<PageResource> {
        if (html.isBlank()) return emptyList()
        val out = LinkedHashMap<String, PageResource>()
        fun add(raw: String, kindHint: ResourceKind? = null, script: Boolean = false) {
            if (out.size >= cap) return
            val url = resolveUrl(pageUrl, raw) ?: return
            if (!BrowserUrl.isHttp(url)) return
            if (MediaClassifier.isHlsSegment(url)) return
            val kind = kindHint ?: kindFor(url) ?: return
            val origin = when {
                isHls(url) -> ResourceOrigin.HLS
                isDash(url) -> ResourceOrigin.DASH
                script -> ResourceOrigin.SCRIPT
                kind == ResourceKind.IMAGE || kind == ResourceKind.OTHER -> ResourceOrigin.DIRECT
                else -> ResourceOrigin.HTML5
            }
            out.putIfAbsent(url, PageResource(url, kind, origin, formatOf(url)))
        }
        val tagRegex = Regex("""<(video|audio|source|img|track|a)\b[^>]*>""", RegexOption.IGNORE_CASE)
        tagRegex.findAll(html).forEach { match ->
            val tag = match.groupValues[1].lowercase(Locale.US)
            val attrs = match.value
            val kindHint = when (tag) {
                "img" -> ResourceKind.IMAGE
                "audio" -> ResourceKind.AUDIO
                "track" -> ResourceKind.OTHER
                else -> null
            }
            val src = Regex("""\b(?:src|data-src|href)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(attrs)?.groupValues?.get(1)
            if (!src.isNullOrBlank()) {
                val typeAttr = Regex("""\btype\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.get(1)
                val typed = if (!typeAttr.isNullOrBlank()) kindFor(src, typeAttr) else null
                val directKind = typed ?: kindHint ?: kindFor(src)
                if (tag == "a") {
                    if (directKind != null && directKind != ResourceKind.OTHER) add(src, directKind)
                } else {
                    add(src, directKind)
                }
            }
            if (tag == "video") {
                val poster = Regex("""\bposter\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(attrs)?.groupValues?.get(1)
                if (!poster.isNullOrBlank()) add(poster, ResourceKind.IMAGE)
            }
        }
        val scriptExts = "m3u8|mpd|mp4|webm|m4v|mov|mkv|mp3|m4a|aac|ogg|opus|flac"
        val quoted = Regex("""["']([^"'\s]+\.(?:$scriptExts)(?:\?[^"'\s]*)?)["']""", RegexOption.IGNORE_CASE)
        quoted.findAll(html).forEach { m -> add(m.groupValues[1], null, true) }
        val absolute = Regex("""https?://[^\s"'<>\\]+\.(?:$scriptExts)(?:\?[^\s"'<>\\]*)?/?""", RegexOption.IGNORE_CASE)
        absolute.findAll(html).forEach { m -> add(m.value.trimEnd('.', ',', ')', ']'), null, true) }
        val anyUrl = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
        var checked = 0
        anyUrl.findAll(html).forEach { m ->
            if (checked < 300 && out.size < cap) {
                checked++
                val raw = m.value.trimEnd('.', ',', ')', ']', ';', '}')
                val lower = raw.lowercase(Locale.US)
                if (lower.contains("mime=video") || lower.contains("mime=audio") || lower.contains("videoplayback")) {
                    val k = kindFromQuery(raw) ?: kindFor(raw)
                    if (k == ResourceKind.VIDEO || k == ResourceKind.AUDIO) add(raw, k, true)
                }
            }
        }
        return out.values.toList()
    }

    private fun attrsOf(tag: String): Map<String, String> {
        val out = HashMap<String, String>()
        val re = Regex("""([A-Za-z0-9:_-]+)\s*=\s*(?:"([^"]*)"|([^,\s>]*))""")
        re.findAll(tag).forEach { m ->
            val key = m.groupValues[1].uppercase(Locale.US)
            val value = m.groupValues[2].ifEmpty { m.groupValues[3] }
            if (!out.containsKey(key)) out[key] = value
        }
        return out
    }

    fun hasAudioCodec(codecs: String): Boolean {
        val c = codecs.lowercase(Locale.US)
        return c.contains("mp4a") || c.contains("ac-3") || c.contains("ac3") || c.contains("ec-3") ||
            c.contains("opus") || c.contains("vorbis") || c.contains("mp3")
    }

    fun variantLabel(height: Int, kbps: Int, codecs: String, prefix: String = ""): String {
        val bits = ArrayList<String>()
        if (prefix.isNotBlank()) bits.add(prefix)
        if (height > 0) bits.add(height.toString() + "p")
        if (kbps > 0) bits.add(kbps.toString() + " kbps")
        if (codecs.isNotBlank()) bits.add(codecs)
        return bits.joinToString(" · ").ifBlank { "Source stream" }
    }

    fun selectorForHeight(height: Int): String =
        if (height > 0) "bv*[height<=$height]+ba/b[height<=$height]" else "bv*+ba/b"

    fun hlsDuration(text: String): Long {
        var total = 0.0
        val re = Regex("""#EXTINF:\s*([0-9]+(?:\.[0-9]+)?)""")
        re.findAll(text).forEach { m -> total += m.groupValues[1].toDoubleOrNull() ?: 0.0 }
        return total.toLong()
    }

    /** Parses an HLS master playlist into video variants and separate audio tracks, or a media playlist into its duration. */
    fun parseHls(text: String, baseUrl: String): ManifestInfo {
        if (text.isBlank()) return ManifestInfo()
        val trimmed = text.trim()
        if (!trimmed.contains("#EXTM3U") && !trimmed.contains("#EXTINF") && !trimmed.contains("#EXT-X-STREAM-INF", true)) {
            val refusal = if (trimmed.startsWith("<")) REFUSE_NOT_STREAM else REFUSE_UNSUPPORTED
            return ManifestInfo(refusal = refusal)
        }
        val lines = text.lines()
        val audioTracks = ArrayList<Pair<Map<String, String>, String>>()
        lines.forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MEDIA:", true)) {
                val a = attrsOf(line.substringAfter("#EXT-X-MEDIA:"))
                if (a["TYPE"].orEmpty().equals("AUDIO", true)) audioTracks.add(a to a["URI"].orEmpty())
            }
        }
        val groupsWithUri = audioTracks.filter { it.second.isNotBlank() }.map { it.first["GROUP-ID"].orEmpty() }.toSet()
        val isMaster = trimmed.contains("#EXT-X-STREAM-INF", true)
        val variants = ArrayList<MediaVariant>()
        val skipped = ArrayList<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-IMAGE-STREAM-INF", true)) {
                val a = attrsOf(line.substringAfter(':').trim())
                skipped.add(HlsEngine.imageName(a["CODECS"].orEmpty(), a["URI"].orEmpty()))
            } else if (line.startsWith("#EXT-X-I-FRAME-STREAM-INF", true)) {
                skipped.add("storyboard")
            } else if (line.startsWith("#EXT-X-STREAM-INF", true)) {
                val a = attrsOf(line.substringAfter("#EXT-X-STREAM-INF:"))
                val bandwidth = a["BANDWIDTH"]?.toIntOrNull() ?: a["AVERAGE-BANDWIDTH"]?.toIntOrNull() ?: 0
                val res = a["RESOLUTION"].orEmpty()
                val width = res.substringBefore('x').toIntOrNull() ?: 0
                val height = res.substringAfter('x', "").toIntOrNull() ?: 0
                val codecs = a["CODECS"].orEmpty()
                val audioGroup = a["AUDIO"].orEmpty()
                var j = i + 1
                while (j < lines.size && (lines[j].trim().isEmpty() || lines[j].trim().startsWith("#"))) j++
                if (j < lines.size) {
                    val rawUrl = lines[j].trim()
                    val url = resolveUrl(baseUrl, rawUrl)
                    if (url != null) {
                        if (HlsEngine.isImageRendition(url, codecs)) {
                            skipped.add(HlsEngine.imageName(codecs, url))
                        } else {
                            val kbps = bandwidth / 1000
                            val separate = audioGroup.isNotBlank() && audioGroup in groupsWithUri
                            variants.add(
                                MediaVariant(
                                    id = "hls-v" + variants.size,
                                    label = variantLabel(height, kbps, codecs),
                                    url = url,
                                    bandwidthKbps = kbps,
                                    width = width,
                                    height = height,
                                    codecs = codecs,
                                    audioOnly = false,
                                    selector = if (separate) selectorForHeight(height) else "",
                                    group = audioGroup,
                                    engineId = SiteEngines.engineForUrl(url)?.id.orEmpty(),
                                    format = "HLS"
                                )
                            )
                        }
                    }
                    i = j
                }
            }
            i++
        }
        audioTracks.forEach { (a, uri) ->
            if (uri.isBlank()) return@forEach
            val u = resolveUrl(baseUrl, uri) ?: return@forEach
            if (HlsEngine.isImageRendition(u, a["CODECS"].orEmpty())) {
                skipped.add(HlsEngine.imageName(a["CODECS"].orEmpty(), u))
                return@forEach
            }
            val name = a["NAME"].orEmpty().ifBlank { a["LANGUAGE"].orEmpty() }
            val lang = a["LANGUAGE"].orEmpty()
            val bits = ArrayList<String>()
            bits.add("Audio")
            if (name.isNotBlank()) bits.add(name)
            if (lang.isNotBlank() && !name.contains(lang, ignoreCase = true)) bits.add(lang)
            if (a["DEFAULT"].orEmpty().equals("YES", true)) bits.add("default")
            variants.add(
                MediaVariant(
                    id = "hls-a" + variants.size,
                    label = bits.joinToString(" · "),
                    url = u,
                    audioOnly = true,
                    selector = "",
                    group = a["GROUP-ID"].orEmpty(),
                    engineId = SiteEngines.engineForUrl(u)?.id.orEmpty(),
                    format = "HLS"
                )
            )
        }
        val videos = variants.filter { !it.audioOnly }
            .sortedWith(compareByDescending<MediaVariant> { it.height }.thenByDescending { it.bandwidthKbps })
        val audios = variants.filter { it.audioOnly }
        val ordered = (videos + audios).mapIndexed { idx, v ->
            v.copy(id = (if (v.audioOnly) "hls-a" else "hls-v") + idx)
        }
        val duration = if (isMaster) 0L else hlsDuration(text)
        var refusal = ""
        if (isMaster && videos.isEmpty() && audios.isEmpty() && skipped.isNotEmpty()) {
            refusal = FormatSelect.refusalMessage(null, skipped)
        }
        return ManifestInfo(variants = ordered, durationSec = duration, drm = drmReason(text), refusal = refusal, skipped = skipped)
    }

    /** Parses an ISO 8601 duration such as PT1H2M3.5S. */
    fun isoDuration(raw: String): Long {
        val s = raw.trim().uppercase(Locale.US)
        val re = Regex("""P(?:([0-9]+)D)?(?:T(?:([0-9]+)H)?(?:([0-9]+)M)?(?:([0-9]+(?:\.[0-9]+)?)S)?)?""")
        val m = re.matchEntire(s) ?: return 0L
        val d = m.groups[1]?.value?.toLongOrNull() ?: 0L
        val h = m.groups[2]?.value?.toLongOrNull() ?: 0L
        val mi = m.groups[3]?.value?.toLongOrNull() ?: 0L
        val sec = m.groups[4]?.value?.toDoubleOrNull() ?: 0.0
        return d * 86400L + h * 3600L + mi * 60L + sec.toLong()
    }

    /** Parses a DASH manifest into video and audio representations with resolution, bandwidth, codec and duration. */
    fun parseDash(text: String, baseUrl: String): ManifestInfo {
        if (text.isBlank()) return ManifestInfo()
        if (!text.contains("<MPD", ignoreCase = true)) {
            val refusal = if (text.trimStart().startsWith("<")) REFUSE_NOT_STREAM else REFUSE_UNSUPPORTED
            return ManifestInfo(refusal = refusal)
        }
        val duration = Regex("""mediaPresentationDuration\s*=\s*"([^"]+)""")
            .find(text)?.groupValues?.get(1)?.let { isoDuration(it) } ?: 0L
        val variants = ArrayList<MediaVariant>()
        val skipped = ArrayList<String>()
        val setRe = Regex(
            """<AdaptationSet\b([^>]*)>(.*?)</AdaptationSet>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        setRe.findAll(text).forEach { setMatch ->
            val setAttrs = attrsOf(setMatch.groupValues[1])
            val body = setMatch.groupValues[2]
            val repRe = Regex("""<Representation\b([^>]*)>""", RegexOption.IGNORE_CASE)
            repRe.findAll(body).forEach { repMatch ->
                val a = attrsOf(repMatch.groupValues[1])
                val mime = a["MIMETYPE"].orEmpty().ifBlank { setAttrs["MIMETYPE"].orEmpty() }.lowercase(Locale.US)
                val contentType = setAttrs["CONTENTTYPE"].orEmpty().lowercase(Locale.US)
                val codecs = a["CODECS"].orEmpty().ifBlank { setAttrs["CODECS"].orEmpty() }
                if (mime.startsWith("image/") || contentType == "image" || HlsEngine.isImageCodec(codecs)) {
                    skipped.add(HlsEngine.imageName(codecs, baseUrl))
                    return@forEach
                }
                val width = a["WIDTH"]?.toIntOrNull() ?: 0
                val height = a["HEIGHT"]?.toIntOrNull() ?: 0
                val bandwidth = a["BANDWIDTH"]?.toIntOrNull() ?: 0
                val kbps = bandwidth / 1000
                val lowerCodec = codecs.lowercase(Locale.US)
                val looksVideoCodec = lowerCodec.startsWith("avc") || lowerCodec.startsWith("hev") ||
                    lowerCodec.startsWith("hvc") || lowerCodec.startsWith("vp") || lowerCodec.startsWith("av0") ||
                    lowerCodec.startsWith("mp4v")
                val audioOnly = mime.startsWith("audio/") || contentType == "audio" ||
                    (mime.isBlank() && contentType.isBlank() && height == 0 && width == 0 && hasAudioCodec(codecs) && !looksVideoCodec)
                val label = if (audioOnly) variantLabel(0, kbps, codecs, "Audio") else variantLabel(height, kbps, codecs)
                val selector = if (audioOnly) "ba/b" else selectorForHeight(height)
                variants.add(
                    MediaVariant(
                        id = "dash-" + variants.size,
                        label = label,
                        url = baseUrl,
                        bandwidthKbps = kbps,
                        width = width,
                        height = height,
                        codecs = codecs,
                        audioOnly = audioOnly,
                        selector = selector,
                        group = setAttrs["ID"].orEmpty(),
                        engineId = "dash",
                        format = "DASH"
                    )
                )
            }
        }
        val videos = variants.filter { !it.audioOnly }
            .sortedWith(compareByDescending<MediaVariant> { it.height }.thenByDescending { it.bandwidthKbps })
        val audios = variants.filter { it.audioOnly }.sortedByDescending { it.bandwidthKbps }
        val ordered = (videos + audios).mapIndexed { idx, v ->
            v.copy(id = (if (v.audioOnly) "dash-a" else "dash-v") + idx)
        }
        val refusal = if (videos.isEmpty() && audios.isEmpty() && skipped.isNotEmpty()) {
            FormatSelect.refusalMessage(null, skipped)
        } else ""
        return ManifestInfo(variants = ordered, durationSec = duration, drm = drmReason(text), refusal = refusal, skipped = skipped)
    }

    fun drmReason(manifestText: String): String {
        if (manifestText.isBlank()) return ""
        val lower = manifestText.lowercase(Locale.US)
        return when {
            lower.contains("sample-aes") || lower.contains("com.widevine") || lower.contains("widevine") ||
                lower.contains("playready") || lower.contains("contentprotection") ||
                lower.contains("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed") ||
                lower.contains("9a04f079-9840-4286-ab92-e65be0885f95") ||
                lower.contains("com.apple.streamingkeydelivery") || lower.contains("skd://") ||
                lower.contains("fairplay") || lower.contains("clearkey") ||
                lower.contains("urn:mpeg:dash:mp4protection") -> REFUSE_DRM
            else -> ""
        }
    }

    /**
     * A link seen on the page is downloadable through the engine with the page's session
     * headers. A bare probe answer such as 401/403 never makes it not downloadable; only DRM
     * markers, unsupported schemes/containers and a verified unreadable manifest refuse.
     */
    @Suppress("UNUSED_PARAMETER")
    fun refusalFor(url: String, manifestText: String = "", httpStatus: Int = 0): String {
        val lower = url.trim().lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return REFUSE_UNSUPPORTED
        if (extensionOf(url) in unsupportedExts) return REFUSE_UNSUPPORTED
        if (drmReason(manifestText).isNotEmpty()) return REFUSE_DRM
        return ""
    }

    /** Short status shown on the media row instead of a generic Not downloadable. */
    fun statusLabel(refusal: String, drm: String): String = when {
        refusal == REFUSE_AUTH -> "Login required"
        refusal == REFUSE_EXPIRED -> "Session expired"
        refusal == REFUSE_ACCESS -> "Access denied"
        refusal == REFUSE_MANIFEST || refusal == REFUSE_NOT_STREAM -> "Unavailable manifest"
        refusal == REFUSE_UNSUPPORTED -> "Unsupported stream"
        drm.isNotBlank() || refusal.contains("DRM", ignoreCase = true) -> "DRM protected"
        refusal.isBlank() -> "Downloadable"
        else -> "Not downloadable"
    }

    fun hasExpiringParams(url: String): Boolean {
        val q = url.lowercase(Locale.US)
        return q.contains("expire=") || q.contains("expires=") || q.contains("token=") ||
            q.contains("sig=") || q.contains("hdnts=")
    }
}
