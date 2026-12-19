package com.suhub.app.browser

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * A site engine knows how one site exposes its video: where the player config or API lives,
 * which stream types it serves and which headers the stream needs. Pure data plus matching,
 * kept free of Android types so the registry and the parsers can be unit tested.
 */
data class SiteEngine(
    val id: String,
    val name: String,
    val domains: List<String> = emptyList(),
    val hostFragments: List<String> = emptyList(),
    val streamTypes: List<String> = emptyList(),
    val playerConfig: String = "",
    val headers: List<String> = emptyList(),
    val discovery: String = ""
)

/**
 * Registry keyed by domain. A site engine lists every real video and audio variant the site
 * offers so the user picks one; the default HLS engine reads an m3u8 manifest directly, and
 * the generic yt-dlp extractor is kept only as the fallback when no engine matches.
 */
object SiteEngines {
    const val HEADER_REFERER = "Referer"
    const val HEADER_UA = "User-Agent"
    const val HEADER_COOKIE = "Cookie"
    const val FALLBACK_NAME = "Generic (yt-dlp)"

    private val SESSION_HEADERS = listOf(HEADER_REFERER, HEADER_UA, HEADER_COOKIE)

    val YOUTUBE = SiteEngine(
        id = "youtube",
        name = "YouTube",
        domains = listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com"),
        streamTypes = listOf("MP4", "WEBM", "HLS"),
        playerConfig = "playerResponse: ytInitialPlayerResponse.streamingData adaptiveFormats and formats (youtubei/v1/player)",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val TIKTOK = SiteEngine(
        id = "tiktok",
        name = "TikTok",
        domains = listOf("tiktok.com", "tiktokv.com", "tiktokcdn.com"),
        streamTypes = listOf("MP4", "HLS"),
        playerConfig = "__UNIVERSAL_DATA_FOR_REHYDRATION__.itemStruct.video playAddr and bitrateInfo",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val INSTAGRAM = SiteEngine(
        id = "instagram",
        name = "Instagram",
        domains = listOf("instagram.com", "instagr.am", "cdninstagram.com"),
        streamTypes = listOf("MP4", "DASH"),
        playerConfig = "media JSON video_versions and dash_info",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val X = SiteEngine(
        id = "x",
        name = "X",
        domains = listOf("x.com", "twitter.com", "t.co", "twimg.com"),
        streamTypes = listOf("HLS", "MP4"),
        playerConfig = "tweet video_info variants (syndication or page JSON)",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val FACEBOOK = SiteEngine(
        id = "facebook",
        name = "Facebook",
        domains = listOf("facebook.com", "fb.watch", "fb.com", "fbcdn.net"),
        streamTypes = listOf("MP4", "HLS"),
        playerConfig = "playable_url, playable_url_hd and browser_native_playback URLs",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val TOPCINEEMA = SiteEngine(
        id = "topcineema",
        name = "TopCineema",
        domains = listOf("topcineema.com"),
        hostFragments = listOf("topcineema", "stream-cdn"),
        streamTypes = listOf("HLS"),
        playerConfig = "watch page player source and master m3u8 read with the page session",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val SHAHID4U = SiteEngine(
        id = "shahid4u",
        name = "Shahid4u",
        hostFragments = listOf("shahid4u"),
        streamTypes = listOf("HLS"),
        playerConfig = "watch page player source m3u8 read with the page session",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    val VIDTUBE = SiteEngine(
        id = "vidtube",
        name = "VidTube",
        hostFragments = listOf("vidtube", "down.vidt"),
        streamTypes = listOf("HLS", "MP4"),
        playerConfig = "player m3u8 and direct download page link",
        headers = SESSION_HEADERS,
        discovery = "page"
    )

    /** Clean default engine for any HLS link no site engine owns: reads the m3u8 directly. */
    val HLS = SiteEngine(
        id = "hls",
        name = "HLS engine",
        streamTypes = listOf("HLS"),
        playerConfig = "master m3u8 read directly with the page session",
        headers = SESSION_HEADERS,
        discovery = "manifest"
    )

    val DASH = SiteEngine(
        id = "dash",
        name = "DASH",
        streamTypes = listOf("DASH"),
        playerConfig = "MPD manifest read with the page session",
        headers = SESSION_HEADERS,
        discovery = "manifest"
    )

    val DIRECT = SiteEngine(
        id = "direct",
        name = "Direct link",
        streamTypes = listOf("MP4", "M4A", "MP3"),
        playerConfig = "plain media link downloaded with the page session",
        headers = SESSION_HEADERS,
        discovery = "none"
    )

    val siteEngines: List<SiteEngine> = listOf(YOUTUBE, TIKTOK, INSTAGRAM, X, FACEBOOK, TOPCINEEMA, SHAHID4U, VIDTUBE)
    val allEngines: List<SiteEngine> = siteEngines + listOf(HLS, DASH, DIRECT)

    private val directExts = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts", "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac"
    )

    private fun hostMatches(host: String, engine: SiteEngine): Boolean {
        val h = host.trim().lowercase(Locale.US)
        if (h.isEmpty()) return false
        for (raw in engine.domains) {
            val dom = raw.lowercase(Locale.US)
            if (h == dom || h.endsWith("." + dom)) return true
        }
        for (frag in engine.hostFragments) {
            val f = frag.lowercase(Locale.US)
            if (f.isNotEmpty() && h.contains(f)) return true
        }
        return false
    }

    fun byId(id: String): SiteEngine? = allEngines.firstOrNull { it.id == id }

    /** The site engine whose site owns this host, if any. */
    fun engineForHost(host: String): SiteEngine? = siteEngines.firstOrNull { hostMatches(host, it) }

    /** The site engine for a page URL. Null means no site engine: yt-dlp generic handles it. */
    fun engineForPage(pageUrl: String): SiteEngine? = engineForHost(BrowserUrl.hostOf(pageUrl))

    /** The engine for a media URL: a site engine by host, else the default HLS, DASH or direct engine. */
    fun engineForUrl(url: String): SiteEngine? {
        val host = BrowserUrl.hostOf(url)
        engineForHost(host)?.let { return it }
        val ext = MediaClassifier.extensionOf(url).lowercase(Locale.US)
        return when {
            ext == "m3u8" -> HLS
            ext == "mpd" -> DASH
            ext in directExts -> DIRECT
            else -> null
        }
    }

    /** Discovers every real variant exposed by a matched site engine from the page HTML. */
    fun discover(engine: SiteEngine?, pageUrl: String, html: String): List<MediaVariant> {
        if (engine == null || html.isBlank()) return emptyList()
        return when (engine.id) {
            "youtube" -> parseYouTube(html, pageUrl)
            "tiktok" -> parseTikTok(html, pageUrl)
            "instagram" -> parseInstagram(html, pageUrl)
            "x" -> parseX(html, pageUrl)
            "facebook" -> parseFacebook(html, pageUrl)
            "topcineema", "shahid4u", "vidtube", "hls" -> parsePlayerPage(html, pageUrl, engine)
            else -> emptyList()
        }
    }

    // ---- parsing helpers -------------------------------------------------

    private fun unescape(raw: String): String = raw
        .replace("\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\u003D", "=")
        .replace("\\u003F", "?")
        .replace("\\u0025", "%")
        .replace("\\/", "/")
        .replace("&amp;", "&")

    internal fun extractJsonObject(html: String, marker: String): JSONObject? {
        val at = html.indexOf(marker)
        if (at < 0) return null
        val start = html.indexOf('{', at + marker.length)
        if (start < 0) return null
        val end = matchingBrace(html, start, '{', '}') ?: return null
        return try {
            JSONObject(html.substring(start, end + 1))
        } catch (_: Throwable) {
            null
        }
    }

    private fun matchingBrace(text: String, start: Int, open: Char, close: Char): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        var i = start
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            i++
        }
        return null
    }

    private fun codecsOfMime(mime: String): String {
        val idx = mime.indexOf("codecs=", ignoreCase = true)
        if (idx < 0) return ""
        return mime.substring(idx + 7).trim().trim('"').trim()
    }

    private fun formatFromMime(mime: String): String {
        val base = mime.substringBefore(';').trim().lowercase(Locale.US)
        return when (base) {
            "video/mp4" -> "MP4"
            "video/webm" -> "WEBM"
            "video/quicktime" -> "MOV"
            "video/x-matroska" -> "MKV"
            "video/3gpp" -> "3GP"
            "audio/mp4", "audio/x-m4a" -> "M4A"
            "audio/webm" -> "WEBM"
            "audio/mpeg" -> "MP3"
            "audio/ogg" -> "OGG"
            "application/x-mpegurl", "application/vnd.apple.mpegurl", "audio/mpegurl" -> "HLS"
            "application/dash+xml" -> "DASH"
            else -> base.substringAfter('/', "").uppercase(Locale.US)
        }
    }

    private fun isImageMime(mime: String): Boolean {
        val base = mime.substringBefore(';').trim().lowercase(Locale.US)
        return base.startsWith("image/") || base.contains("webp") || base.contains("jpeg") || base.contains("png")
    }

    private fun isPreviewUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.contains("storyboard") || lower.contains("thumbnail") || lower.contains("hqdefault") ||
            lower.contains("mqdefault") || lower.contains("sddefault") ||
            lower.contains(".webp") || lower.contains(".jpg") || lower.contains(".jpeg") || lower.contains(".png")
    }

    private fun labelBits(vararg parts: String): String =
        parts.filter { it.isNotBlank() }.distinct().joinToString(" · ").ifBlank { "Stream" }

    // ---- YouTube: adaptive and progressive formats from the player response --

    fun parseYouTube(html: String, pageUrl: String): List<MediaVariant> {
        val player = extractJsonObject(html, "ytInitialPlayerResponse")
        val streaming = player?.optJSONObject("streamingData")
            ?: extractJsonObject(html, "\"streamingData\"")?.takeIf {
                it.has("adaptiveFormats") || it.has("formats") || it.has("hlsManifestUrl")
            }
            ?: return emptyList()
        val found = LinkedHashMap<String, MediaVariant>()
        val arrays = ArrayList<JSONArray>()
        streaming.optJSONArray("adaptiveFormats")?.let { arrays.add(it) }
        streaming.optJSONArray("formats")?.let { arrays.add(it) }
        var order = 0
        for (arr in arrays) {
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val itag = f.optInt("itag", 0)
                val mime = f.optString("mimeType", "").trim()
                if (isImageMime(mime)) continue
                val lower = mime.lowercase(Locale.US)
                if (lower.contains("storyboard") || lower.contains("thumbnail")) continue
                val urlRaw = f.optString("url", "").trim()
                val hasCipher = f.has("signatureCipher") || f.has("cipher")
                if (urlRaw.isBlank() && !hasCipher) continue
                val url = unescape(urlRaw).ifBlank { pageUrl }
                if (isPreviewUrl(url)) continue
                val codecs = codecsOfMime(mime)
                val audioOnly = lower.startsWith("audio/")
                val width = f.optInt("width", 0)
                val height = f.optInt("height", 0)
                val fps = f.optInt("fps", 0)
                val bitrate = f.optLong("bitrate", 0L)
                val kbps = (bitrate / 1000L).toInt()
                val size = f.optLong("contentLength", 0L).coerceAtLeast(0L)
                val qualityLabel = f.optString("qualityLabel", "").trim()
                val label = labelBits(
                    if (audioOnly) "Audio" else "",
                    qualityLabel.ifBlank { if (height > 0) height.toString() + "p" else "" },
                    if (fps >= 50) fps.toString() + "fps" else "",
                    codecs,
                    if (kbps > 0) kbps.toString() + " kbps" else ""
                )
                val id = "yt-" + if (itag > 0) itag.toString() else (order.toString())
                order++
                if (found.containsKey(id)) continue
                found[id] = MediaVariant(
                    id = id,
                    label = label,
                    url = url,
                    bandwidthKbps = kbps,
                    width = width,
                    height = height,
                    codecs = codecs,
                    audioOnly = audioOnly,
                    selector = if (itag > 0) itag.toString() else "",
                    group = "youtube",
                    engineId = "youtube",
                    format = formatFromMime(mime),
                    sizeBytes = size
                )
            }
        }
        val hlsManifest = streaming.optString("hlsManifestUrl", "").trim()
        if (hlsManifest.isNotBlank() && BrowserUrl.isHttp(unescape(hlsManifest))) {
            val clean = unescape(hlsManifest)
            found.putIfAbsent(
                "yt-hls",
                MediaVariant(
                    id = "yt-hls",
                    label = "HLS live stream",
                    url = clean,
                    audioOnly = false,
                    group = "youtube",
                    engineId = "youtube",
                    format = "HLS"
                )
            )
        }
        val list = found.values.toList()
        val videos = list.filter { !it.audioOnly }
            .sortedWith(compareByDescending<MediaVariant> { it.height }.thenByDescending { it.bandwidthKbps })
        val audios = list.filter { it.audioOnly }.sortedByDescending { it.bandwidthKbps }
        return videos + audios
    }

    // ---- TikTok: playAddr and bitrateInfo from the rehydration JSON ---------

    fun parseTikTok(html: String, pageUrl: String): List<MediaVariant> {
        val out = ArrayList<MediaVariant>()
        val root = extractJsonObject(html, "__UNIVERSAL_DATA_FOR_REHYDRATION__")
        val video = root?.optJSONObject("__DEFAULT_SCOPE__")
            ?.optJSONObject("webapp.video-detail")
            ?.optJSONObject("itemInfo")
            ?.optJSONObject("itemStruct")
            ?.optJSONObject("video")
        if (video != null) {
            val width = video.optInt("width", 0)
            val height = video.optInt("height", 0)
            val bitrates = video.optJSONArray("bitrateInfo")
            if (bitrates != null) {
                for (i in 0 until bitrates.length()) {
                    val o = bitrates.optJSONObject(i) ?: continue
                    val bitrate = o.optLong("Bitrate", 0L)
                    val play = o.optJSONObject("PlayAddr")
                    val urlList = play?.optJSONArray("UrlList")
                    val rawUrl = if (urlList != null && urlList.length() > 0) urlList.optString(0, "") else o.optString("PlayAddr", "")
                    val clean = unescape(rawUrl).trim()
                    if (!BrowserUrl.isHttp(clean)) continue
                    if (out.any { it.url == clean }) continue
                    val size = play?.optLong("DataSize", 0L) ?: 0L
                    val kbps = (bitrate / 1000L).toInt()
                    out.add(
                        MediaVariant(
                            id = "tt-" + out.size,
                            label = labelBits(
                                if (height > 0) height.toString() + "p" else "",
                                if (kbps > 0) kbps.toString() + " kbps" else ""
                            ),
                            url = clean,
                            bandwidthKbps = kbps,
                            width = width,
                            height = height,
                            audioOnly = false,
                            group = "tiktok",
                            engineId = "tiktok",
                            format = if (MediaDetect.isHls(clean)) "HLS" else "MP4",
                            sizeBytes = size
                        )
                    )
                }
            }
            val playAddr = video.optString("playAddr", "").ifBlank { video.optString("downloadAddr", "") }
            if (out.isEmpty() && playAddr.isNotBlank()) {
                val clean = unescape(playAddr).trim()
                if (BrowserUrl.isHttp(clean)) {
                    out.add(
                        MediaVariant(
                            id = "tt-0",
                            label = labelBits("Original", if (height > 0) height.toString() + "p" else ""),
                            url = clean,
                            width = width,
                            height = height,
                            audioOnly = false,
                            group = "tiktok",
                            engineId = "tiktok",
                            format = if (MediaDetect.isHls(clean)) "HLS" else "MP4"
                        )
                    )
                }
            }
        }
        if (out.isEmpty()) {
            val m = Regex("\"(?:playAddr|downloadAddr)\"\\s*:\\s*\"([^\"]+)\"").find(html)
            if (m != null) {
                val clean = unescape(m.groupValues[1]).trim()
                if (BrowserUrl.isHttp(clean)) {
                    out.add(
                        MediaVariant(
                            id = "tt-0",
                            label = "Original",
                            url = clean,
                            audioOnly = false,
                            group = "tiktok",
                            engineId = "tiktok",
                            format = if (MediaDetect.isHls(clean)) "HLS" else "MP4"
                        )
                    )
                }
            }
        }
        return out.sortedWith(compareByDescending<MediaVariant> { it.bandwidthKbps })
            .mapIndexed { idx, v -> v.copy(id = "tt-" + idx) }
    }

    // ---- Instagram: video_versions / video_url ------------------------------

    fun parseInstagram(html: String, pageUrl: String): List<MediaVariant> {
        val found = LinkedHashMap<String, MediaVariant>()
        fun add(rawUrl: String, width: Int, height: Int, quality: String) {
            val url = unescape(rawUrl).trim()
            if (!BrowserUrl.isHttp(url) || found.containsKey(url)) return
            val hls = MediaDetect.isHls(url)
            found[url] = MediaVariant(
                id = "ig-" + found.size,
                label = labelBits(if (hls) "HLS" else "", quality.ifBlank { if (height > 0) height.toString() + "p" else "Video" }),
                url = url,
                width = width,
                height = height,
                audioOnly = false,
                group = "instagram",
                engineId = "instagram",
                format = if (hls) "HLS" else "MP4"
            )
        }
        val dex = html.indexOf("\"video_versions\"")
        if (dex >= 0) {
            val arrStart = html.indexOf('[', dex)
            val arrEnd = if (arrStart >= 0) html.indexOf(']', arrStart) else -1
            if (arrStart >= 0 && arrEnd > arrStart) {
                val arr = html.substring(arrStart, arrEnd + 1)
                Regex("\\{[^{}]*\\}").findAll(arr).forEach { m ->
                    val obj = m.value
                    val u = Regex("\"url\"\\s*:\\s*\"([^\"]+)\"").find(obj)?.groupValues?.get(1) ?: return@forEach
                    val w = Regex("\"width\"\\s*:\\s*(\\d+)").find(obj)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val h = Regex("\"height\"\\s*:\\s*(\\d+)").find(obj)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    add(u, w, h, "")
                }
            }
        }
        val single = Regex("\"video_url\"\\s*:\\s*\"([^\"]+)\"").find(html)
        if (single != null) add(single.groupValues[1], 0, 0, "Video")
        return found.values.sortedWith(compareByDescending<MediaVariant> { it.height })
            .mapIndexed { i, v -> v.copy(id = "ig-" + i) }
    }

    // ---- X: video_info variants ---------------------------------------------

    fun parseX(html: String, pageUrl: String): List<MediaVariant> {
        val found = LinkedHashMap<String, MediaVariant>()
        fun add(rawUrl: String, bitrate: Long, contentType: String) {
            val url = unescape(rawUrl).trim()
            if (!BrowserUrl.isHttp(url) || found.containsKey(url)) return
            val hls = MediaDetect.isHls(url) || contentType.contains("mpegurl", ignoreCase = true)
            val dim = Regex("/(\\d{2,4})x(\\d{2,4})/").find(url)
            val w = dim?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val h = dim?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val audioOnly = contentType.lowercase(Locale.US).startsWith("audio/")
            val kbps = (bitrate / 1000L).toInt()
            found[url] = MediaVariant(
                id = "x-" + found.size,
                label = labelBits(
                    if (audioOnly) "Audio" else "Video",
                    if (h > 0) h.toString() + "p" else "",
                    if (kbps > 0) kbps.toString() + " kbps" else ""
                ),
                url = url,
                bandwidthKbps = kbps,
                width = w,
                height = h,
                audioOnly = audioOnly,
                group = "x",
                engineId = "x",
                format = if (hls) "HLS" else if (audioOnly) "M4A" else "MP4"
            )
        }
        val forward = Regex("\\{[^{}]*?\"bitrate\"\\s*:\\s*(\\d+)[^{}]*?\"content_type\"\\s*:\\s*\"([^\"]+)\"[^{}]*?\"url\"\\s*:\\s*\"([^\"]+)\"[^{}]*?\\}")
        forward.findAll(html).forEach { m ->
            add(m.groupValues[3], m.groupValues[1].toLongOrNull() ?: 0L, m.groupValues[2])
        }
        val reverse = Regex("\\{[^{}]*?\"url\"\\s*:\\s*\"([^\"]+)\"[^{}]*?\"bitrate\"\\s*:\\s*(\\d+)[^{}]*?\\}")
        reverse.findAll(html).forEach { m ->
            val ct = Regex("\"content_type\"\\s*:\\s*\"([^\"]+)\"").find(m.value)?.groupValues?.get(1).orEmpty()
            add(m.groupValues[1], m.groupValues[2].toLongOrNull() ?: 0L, ct)
        }
        if (found.isEmpty()) {
            val loose = Regex("https://video\\.twimg\\.com/[^\"'\\s<>\\\\]+\\.(?:m3u8|mp4)(?:\\?[^\"'\\s<>\\\\]*)?")
            loose.findAll(html).forEach { m ->
                if (found.size < 12) {
                    val u = unescape(m.value)
                    add(u, 0L, if (MediaDetect.isHls(u)) "application/x-mpegURL" else "video/mp4")
                }
            }
        }
        return found.values.sortedWith(
            compareByDescending<MediaVariant> { it.height }.thenByDescending { it.bandwidthKbps }
        ).mapIndexed { i, v -> v.copy(id = "x-" + i) }
    }

    // ---- Facebook: playable_url / hd_src style fields -----------------------

    fun parseFacebook(html: String, pageUrl: String): List<MediaVariant> {
        val keys = listOf(
            "playable_url_hd", "browser_native_hd_url", "hd_src",
            "playable_url", "browser_native_sd_url", "sd_src"
        )
        val found = LinkedHashMap<String, MediaVariant>()
        keys.forEach { key ->
            val re = Regex("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"")
            re.findAll(html).forEach { m ->
                val url = unescape(m.groupValues[1]).trim()
                if (!BrowserUrl.isHttp(url) || found.containsKey(url)) return@forEach
                val hd = key.contains("hd", ignoreCase = true)
                val hls = MediaDetect.isHls(url)
                val tag = if (hd) "HD" else "SD"
                found[url] = MediaVariant(
                    id = "fb-" + found.size,
                    label = if (hls) "HLS · " + tag else tag + " · MP4",
                    url = url,
                    audioOnly = false,
                    group = "facebook",
                    engineId = "facebook",
                    format = if (hls) "HLS" else "MP4"
                )
            }
        }
        return found.values.mapIndexed { i, v -> v.copy(id = "fb-" + i) }
    }

    // ---- HLS player pages: master m3u8 and direct files in the player config -

    fun parsePlayerPage(html: String, pageUrl: String, engine: SiteEngine?): List<MediaVariant> {
        val found = LinkedHashMap<String, MediaVariant>()
        val clean = html.replace("\\/", "/")
        val engId = engine?.id.orEmpty()
        val prefix = engine?.name?.takeIf { it.isNotBlank() }?.plus(" · ") ?: ""
        val absolute = Regex("(?:https?:)?//[^\"'\\s<>\\\\]+\\.(?:m3u8|mp4|m4v|mp3|m4a)(?:\\?[^\"'\\s<>\\\\]*)?", RegexOption.IGNORE_CASE)
        absolute.findAll(clean).forEach { m ->
            val raw = m.value
            val url = when {
                raw.startsWith("//") -> "https:" + raw
                raw.startsWith("http") -> raw
                else -> MediaDetect.resolveUrl(pageUrl, raw) ?: return@forEach
            }
            if (!BrowserUrl.isHttp(url) || MediaDetect.isAdOrTracker(url) || found.containsKey(url)) return@forEach
            val hls = MediaDetect.isHls(url)
            found[url] = MediaVariant(
                id = "page-" + found.size,
                label = prefix + if (hls) "HLS source" else MediaDetect.formatOf(url).ifBlank { "File" },
                url = url,
                audioOnly = MediaDetect.kindFor(url) == ResourceKind.AUDIO,
                group = "page",
                engineId = engId,
                format = if (hls) "HLS" else MediaDetect.formatOf(url).ifBlank { "MP4" }
            )
        }
        val relative = Regex("[\"'](/[^\"'\\s<>]+\\.m3u8(?:\\?[^\"'\\s<>]*)?)[\"']", RegexOption.IGNORE_CASE)
        relative.findAll(clean).forEach { m ->
            val url = MediaDetect.resolveUrl(pageUrl, m.groupValues[1]) ?: return@forEach
            if (found.containsKey(url)) return@forEach
            found[url] = MediaVariant(
                id = "page-" + found.size,
                label = prefix + "HLS source",
                url = url,
                audioOnly = false,
                group = "page",
                engineId = engId,
                format = "HLS"
            )
        }
        return found.values.take(24).toList()
    }
}
