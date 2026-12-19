package com.suhub.app

import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaVariant
import com.suhub.app.browser.ResourceKind
import com.suhub.app.browser.SiteEngines
import java.util.Locale

enum class PlanKind { HLS, DASH, PAIR, DIRECT, UNSUPPORTED }

/** How a chosen variant or media link will be downloaded, with the engine that owns it. */
data class DownloadPlan(
    val kind: PlanKind = PlanKind.UNSUPPORTED,
    val url: String = "",
    val formatId: String? = null,
    val audioUrl: String = "",
    val engineId: String = "",
    val engineName: String = "",
    val format: String = "",
    val quality: String = "",
    val headers: List<String> = emptyList(),
    val refusal: String = ""
)

/**
 * Engine tag carried on every queue task's formatId. Two engines live side by side and never
 * cross: the app engine (yt-dlp) for Home and pasted links, and the Suhub browser engine
 * (site engines + our own HLS/DASH/pair downloader) for everything the browser finds.
 * A browser task always carries a Suhub tag; when the Suhub engine cannot download it the
 * task is refused, never handed to yt-dlp.
 */
object RouteCodec {
    const val HLS = "suhub-hls"
    const val PAIR = "suhub-pair"
    const val DASH = "suhub-dash"
    const val DIRECT = "suhub-direct"
    const val YTDLP = "suhub-ytdlp"
    /** Legacy 3.2.0-3.2.1 tag that allowed a yt-dlp fallback; read for old rows, never produced. */
    const val LEGACY_AUTO = "suhub-auto"
    private const val SEP = "|"

    enum class Route { HLS, PAIR, DASH, DIRECT, YTDLP, UNSUPPORTED }

    private fun tagged(tag: String, payload: String): String =
        if (payload.isBlank()) tag else tag + SEP + payload

    fun hls(audioUrl: String = ""): String = tagged(HLS, audioUrl)
    fun pair(audioUrl: String = ""): String = tagged(PAIR, audioUrl)
    fun dash(height: Int = 0): String = tagged(DASH, if (height > 0) height.toString() else "")
    fun ytdlp(format: String = ""): String = tagged(YTDLP, format)

    fun tag(formatId: String?): String {
        val f = formatId.orEmpty()
        return if (f.contains(SEP)) f.substringBefore(SEP) else f
    }

    fun payload(formatId: String?): String {
        val f = formatId.orEmpty()
        val i = f.indexOf(SEP)
        return if (i < 0) "" else f.substring(i + 1)
    }

    /** Unwraps a legacy auto tag onto its inner route; every other id comes back unchanged. */
    fun normalized(formatId: String?): String? {
        var f = formatId
        var guard = 0
        while (f != null && tag(f) == LEGACY_AUTO && guard++ < 2) {
            f = payload(f).ifBlank { null }
        }
        return f
    }

    /**
     * The engine route for a task. A legacy auto tag only keeps a Suhub route when its inner
     * route is one; anything else resolves to UNSUPPORTED so the browser never reaches yt-dlp.
     */
    fun route(formatId: String?): Route {
        val raw = formatId.orEmpty()
        if (tag(raw) == LEGACY_AUTO) {
            val inner = normalized(raw) ?: return Route.UNSUPPORTED
            return when (tag(inner)) {
                HLS -> Route.HLS
                PAIR -> Route.PAIR
                DASH -> Route.DASH
                DIRECT -> Route.DIRECT
                else -> Route.UNSUPPORTED
            }
        }
        return when (tag(raw)) {
            HLS -> Route.HLS
            PAIR -> Route.PAIR
            DASH -> Route.DASH
            DIRECT -> Route.DIRECT
            YTDLP -> Route.YTDLP
            else -> Route.YTDLP
        }
    }

    /**
     * The route a task may take in its lane: the browser lane never reaches yt-dlp, even if a
     * row somehow carries an empty or app-engine format id.
     */
    fun routeFor(lane: Lane, formatId: String?): Route {
        val r = route(formatId)
        if (lane == Lane.BROWSER && r == Route.YTDLP) return Route.UNSUPPORTED
        return r
    }

    fun isHls(formatId: String?): Boolean = tag(formatId) == HLS
    fun isPair(formatId: String?): Boolean = tag(formatId) == PAIR
    fun isDash(formatId: String?): Boolean = tag(formatId) == DASH
    fun isDirect(formatId: String?): Boolean = tag(formatId) == DIRECT
    fun isYtdlp(formatId: String?): Boolean = tag(formatId) == YTDLP
    fun isSuhub(formatId: String?): Boolean =
        route(formatId) in setOf(Route.HLS, Route.PAIR, Route.DASH, Route.DIRECT)

    fun audioUrl(formatId: String?): String =
        if (isHls(formatId) || isPair(formatId)) payload(formatId) else ""

    fun inner(formatId: String?): String = payload(formatId)

    fun dashHeight(formatId: String?): Int = payload(formatId).toIntOrNull() ?: 0

    /** The yt-dlp format selector carried by a task, or null when the task is not a yt-dlp task. */
    fun ytdlpFormat(formatId: String?): String? {
        val raw = formatId.orEmpty()
        if (tag(raw) == LEGACY_AUTO) return null
        if (isYtdlp(formatId)) return payload(formatId).takeIf { it.isNotBlank() }
        if (raw.isBlank() || isSuhub(formatId)) return null
        return raw
    }

    /** The engine a task is tagged with: suhub or ytdlp. */
    fun engineOf(formatId: String?): String =
        if (route(formatId) == Route.YTDLP) "ytdlp" else "suhub"

    fun engineLabel(formatId: String?): String =
        if (route(formatId) == Route.YTDLP) "yt-dlp" else "Suhub engine"
}

/**
 * Picks the download route for a chosen browser variant. Everything here belongs to the Suhub
 * browser engine (our HLS, DASH and direct/pair downloaders); there is no yt-dlp route and no
 * fallback to it. A case the browser engine cannot handle comes back with a refusal reason.
 */
object DownloadPlanner {
    private val directExts = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "3gp", "ts", "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac",
        "zip", "pdf", "apk"
    )

    fun variantAvailable(v: MediaVariant): Boolean =
        v.refusal.isBlank() && !HlsEngine.isImageUrl(v.url) && !HlsEngine.isImageCodec(v.codecs)

    fun downloadableVariants(variants: List<MediaVariant>): List<MediaVariant> =
        variants.filter { variantAvailable(it) }

    /** Best downloadable real video variant; an audio-only variant only when nothing else is offered. */
    fun bestVariant(variants: List<MediaVariant>): MediaVariant? =
        variants.filter { !it.audioOnly && variantAvailable(it) }
            .maxWithOrNull(compareBy<MediaVariant> { it.height }.thenBy { it.bandwidthKbps })
            ?: variants.firstOrNull { it.audioOnly && variantAvailable(it) }

    fun variantEngineName(v: MediaVariant): String {
        if (v.engineId.isNotBlank()) return SiteEngines.byId(v.engineId)?.name ?: v.engineId
        return SiteEngines.engineForUrl(v.url)?.name ?: SiteEngines.HLS.name
    }

    fun variantTypeLabel(v: MediaVariant): String = if (v.audioOnly) "Audio" else "Video"

    fun variantFormat(v: MediaVariant): String {
        if (v.format.isNotBlank()) return v.format
        val fromUrl = MediaDetect.formatOf(v.url)
        if (fromUrl.isNotBlank()) return fromUrl
        return if (v.audioOnly) "Audio" else "Stream"
    }

    fun sizeLabel(bytes: Long): String = if (bytes <= 0L) "" else Transfer.human(bytes)

    /** One line of the facts a variant row shows: engine, type, format, resolution, bitrate, size. */
    fun variantFacts(v: MediaVariant): String {
        val bits = ArrayList<String>()
        bits.add(variantEngineName(v))
        bits.add(variantTypeLabel(v))
        bits.add(variantFormat(v))
        if (v.height > 0) bits.add(v.height.toString() + "p")
        if (v.bandwidthKbps > 0) bits.add(v.bandwidthKbps.toString() + " kbps")
        if (v.codecs.isNotBlank()) bits.add(v.codecs)
        if (v.sizeBytes > 0L) bits.add(sizeLabel(v.sizeBytes))
        return bits.joinToString(" · ")
    }

    fun variantStatus(v: MediaVariant): String =
        if (variantAvailable(v)) "Downloadable" else v.refusal.ifBlank { "Not downloadable" }

    fun audioUrlFor(variant: MediaVariant, variants: List<MediaVariant>): String {
        if (variant.audioOnly) return ""
        val group = variant.group
        if (group.isBlank()) return ""
        val audio = variants.firstOrNull {
            it.audioOnly && variantAvailable(it) && it.url.isNotBlank() && it.group == group
        }
        return audio?.url.orEmpty()
    }

    fun itagFromUrl(url: String): String {
        val m = Regex("[?&]itag=(\\d+)").find(url) ?: return ""
        return m.groupValues[1]
    }

    private fun qualityOf(v: MediaVariant?): String {
        if (v == null) return ""
        if (v.height > 0) return v.height.toString() + "p"
        if (v.bandwidthKbps > 0) return v.bandwidthKbps.toString() + "k"
        return if (v.audioOnly) "audio" else ""
    }

    private fun refused(
        url: String,
        engineId: String,
        engineName: String,
        format: String,
        quality: String,
        headers: List<String>,
        reason: String
    ) = DownloadPlan(
        kind = PlanKind.UNSUPPORTED,
        url = url,
        engineId = engineId,
        engineName = engineName,
        format = format,
        quality = quality,
        headers = headers,
        refusal = reason
    )

    /**
     * Plans a browser download with the Suhub engine only. Every successful plan carries a
     * Suhub route tag (hls, pair, dash or direct); when the engine cannot take the link the
     * plan comes back with a refusal reason instead of a yt-dlp fallback.
     */
    fun plan(
        pageUrl: String,
        mediaUrl: String,
        chosen: MediaVariant?,
        variants: List<MediaVariant>,
        resourceKind: ResourceKind,
        resourceFormat: String,
        engineId: String = ""
    ): DownloadPlan {
        val engine = SiteEngines.byId(engineId)
            ?: SiteEngines.engineForUrl(mediaUrl)
            ?: SiteEngines.engineForUrl(pageUrl)
        val headers = engine?.headers ?: listOf(
            SiteEngines.HEADER_REFERER, SiteEngines.HEADER_UA, SiteEngines.HEADER_COOKIE
        )
        val engineName = engine?.name ?: SiteEngines.FALLBACK_NAME
        val variant = chosen ?: bestVariant(variants)
        if (variant != null && !variantAvailable(variant)) {
            return refused(
                url = mediaUrl,
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = variantFormat(variant),
                quality = qualityOf(variant),
                headers = headers,
                reason = variant.refusal.ifBlank { FormatSelect.NO_VARIANT }
            )
        }
        val variantUrl = variant?.url.orEmpty()
        val url = variantUrl.takeIf { it.isNotBlank() && BrowserUrl.isHttp(it) } ?: mediaUrl
        val format = variant?.let { variantFormat(it) } ?: resourceFormat.ifBlank { MediaDetect.formatOf(url) }
        val quality = qualityOf(variant)
        val isAudio = variant?.audioOnly == true || resourceKind == ResourceKind.AUDIO

        // Our own HLS engine.
        val hls = MediaDetect.isHls(url) ||
            (variant != null && variant.format.equals("HLS", ignoreCase = true)) ||
            (variant == null && resourceFormat.equals("HLS", ignoreCase = true) && !MediaDetect.isDash(mediaUrl))
        if (hls) {
            val audioUrl = if (variant != null) audioUrlFor(variant, variants) else ""
            return DownloadPlan(
                kind = PlanKind.HLS,
                url = url,
                formatId = RouteCodec.hls(audioUrl),
                audioUrl = audioUrl,
                engineId = engine?.id ?: SiteEngines.HLS.id,
                engineName = if (engine == null) SiteEngines.HLS.name else engineName,
                format = "HLS",
                quality = quality,
                headers = headers
            )
        }

        // Our own DASH engine.
        if (MediaDetect.isDash(url) || format.equals("DASH", ignoreCase = true)) {
            return DownloadPlan(
                kind = PlanKind.DASH,
                url = url,
                formatId = RouteCodec.dash(variant?.height ?: 0),
                engineId = engine?.id ?: SiteEngines.DASH.id,
                engineName = engine?.name ?: SiteEngines.DASH.name,
                format = "DASH",
                quality = quality,
                headers = headers
            )
        }

        if (engine?.id == "youtube") {
            val direct = variant != null && variantUrl.isNotBlank() && BrowserUrl.isHttp(variantUrl) &&
                !variantUrl.startsWith(pageUrl, ignoreCase = true)
            if (direct && variant != null) {
                val videoOnly = !variant.audioOnly && !MediaDetect.hasAudioCodec(variant.codecs)
                if (videoOnly) {
                    val bestAudio = variants.filter {
                        it.audioOnly && variantAvailable(it) && BrowserUrl.isHttp(it.url)
                    }.maxByOrNull { it.bandwidthKbps }
                    if (bestAudio != null) {
                        return DownloadPlan(
                            kind = PlanKind.PAIR,
                            url = variantUrl,
                            formatId = RouteCodec.pair(bestAudio.url),
                            audioUrl = bestAudio.url,
                            engineId = "youtube",
                            engineName = "YouTube",
                            format = format.ifBlank { "MP4" },
                            quality = quality,
                            headers = headers
                        )
                    }
                }
                return DownloadPlan(
                    kind = PlanKind.DIRECT,
                    url = variantUrl,
                    formatId = RouteCodec.DIRECT,
                    engineId = "youtube",
                    engineName = "YouTube",
                    format = format.ifBlank { "MP4" },
                    quality = quality,
                    headers = headers
                )
            }
            return refused(
                url = variantUrl.takeIf { BrowserUrl.isHttp(it) } ?: mediaUrl,
                engineId = "youtube",
                engineName = "YouTube",
                format = format.ifBlank { "MP4" },
                quality = quality,
                headers = headers,
                reason = "Signature required: this YouTube format has no direct URL, not supported by the Suhub engine"
            )
        }

        if (variant != null && variantUrl.isNotBlank() && BrowserUrl.isHttp(variantUrl)) {
            // A site engine's own direct stream (TikTok, Instagram, X, Facebook).
            return DownloadPlan(
                kind = PlanKind.DIRECT,
                url = variantUrl,
                formatId = RouteCodec.DIRECT,
                audioUrl = "",
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = format.ifBlank { MediaDetect.formatOf(variantUrl) },
                quality = quality,
                headers = headers
            )
        }
        val ext = MediaDetect.extensionOf(url).lowercase(Locale.US)
        if (ext in directExts || resourceKind == ResourceKind.IMAGE || !MediaDetect.isManifest(mediaUrl)) {
            return DownloadPlan(
                kind = PlanKind.DIRECT,
                url = url,
                formatId = RouteCodec.DIRECT,
                audioUrl = "",
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = format.ifBlank { ext.uppercase(Locale.US) },
                quality = quality,
                headers = headers
            )
        }
        return refused(
            url = url,
            engineId = engine?.id.orEmpty(),
            engineName = engineName,
            format = format,
            quality = quality,
            headers = headers,
            reason = "Unsupported stream: the Suhub engine cannot download this link"
        )
    }
}
