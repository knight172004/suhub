package com.suhub.app

import com.suhub.app.browser.BrowserUrl
import com.suhub.app.browser.MediaDetect
import com.suhub.app.browser.MediaVariant
import com.suhub.app.browser.ResourceKind
import com.suhub.app.browser.SiteEngines
import java.util.Locale

enum class PlanKind { HLS, DASH, PAIR, DIRECT, YTDLP }

/** How a chosen variant or media link will be downloaded, with the engine that owns it. */
data class DownloadPlan(
    val kind: PlanKind = PlanKind.YTDLP,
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
 * Engine tag carried on every queue task's formatId. Two engines live side by side:
 * the app engine (yt-dlp, for Home and pasted links) and the Suhub browser engine
 * (site engines + our own HLS/DASH/pair downloader, for everything from the browser).
 * Auto lets a browser task fall back to yt-dlp only when its own Suhub route fails.
 */
object RouteCodec {
    const val HLS = "suhub-hls"
    const val PAIR = "suhub-pair"
    const val DASH = "suhub-dash"
    const val DIRECT = "suhub-direct"
    const val YTDLP = "suhub-ytdlp"
    const val AUTO = "suhub-auto"
    private const val SEP = "|"

    private fun tagged(tag: String, payload: String): String =
        if (payload.isBlank()) tag else tag + SEP + payload

    fun hls(audioUrl: String = ""): String = tagged(HLS, audioUrl)
    fun pair(audioUrl: String = ""): String = tagged(PAIR, audioUrl)
    fun dash(height: Int = 0): String = tagged(DASH, if (height > 0) height.toString() else "")
    fun ytdlp(format: String = ""): String = tagged(YTDLP, format)
    fun auto(inner: String): String = tagged(AUTO, inner)

    fun tag(formatId: String?): String {
        val f = formatId.orEmpty()
        return if (f.contains(SEP)) f.substringBefore(SEP) else f
    }

    fun payload(formatId: String?): String {
        val f = formatId.orEmpty()
        val i = f.indexOf(SEP)
        return if (i < 0) "" else f.substring(i + 1)
    }

    fun isHls(formatId: String?): Boolean = tag(formatId) == HLS
    fun isPair(formatId: String?): Boolean = tag(formatId) == PAIR
    fun isDash(formatId: String?): Boolean = tag(formatId) == DASH
    fun isDirect(formatId: String?): Boolean = tag(formatId) == DIRECT
    fun isYtdlp(formatId: String?): Boolean = tag(formatId) == YTDLP
    fun isAuto(formatId: String?): Boolean = tag(formatId) == AUTO
    fun isSuhub(formatId: String?): Boolean =
        tag(formatId) in setOf(HLS, PAIR, DASH, DIRECT, AUTO)

    fun audioUrl(formatId: String?): String =
        if (isHls(formatId) || isPair(formatId)) payload(formatId) else ""

    fun inner(formatId: String?): String = payload(formatId)

    fun dashHeight(formatId: String?): Int = payload(formatId).toIntOrNull() ?: 0

    /** The yt-dlp format selector carried by a task, or null when the task is not a yt-dlp task. */
    fun ytdlpFormat(formatId: String?): String? {
        val f = formatId.orEmpty()
        if (isYtdlp(formatId)) return payload(formatId).takeIf { it.isNotBlank() }
        if (f.isBlank() || isSuhub(formatId)) return null
        return f
    }

    /** The engine a task is tagged with: suhub, ytdlp or auto. */
    fun engineOf(formatId: String?): String = when {
        isAuto(formatId) -> "auto"
        isSuhub(formatId) -> "suhub"
        else -> "ytdlp"
    }

    fun engineLabel(formatId: String?): String = when (engineOf(formatId)) {
        "auto" -> "Auto"
        "suhub" -> "Suhub engine"
        else -> "yt-dlp"
    }
}

/**
 * Picks the engine and download route for a chosen variant:
 * Suhub browser engine by default (our HLS, DASH and direct/pair downloaders), the yt-dlp
 * app engine only when yt-dlp is chosen or Auto falls back, and never a silent crossing.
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

    fun sizeLabel(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = 1024.0
        return when {
            bytes < kb -> bytes.toString() + " B"
            bytes < kb * kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            bytes < kb * kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
            else -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
        }
    }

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

    private fun youtubeFormat(selector: String, variant: MediaVariant?, variants: List<MediaVariant>): String {
        if (selector.isBlank()) return FormatSelect.VIDEO
        if (variant == null) return selector
        if (variant.audioOnly) return selector
        if (MediaDetect.hasAudioCodec(variant.codecs)) return selector
        val bestAudio = variants.filter {
            it.audioOnly && variantAvailable(it) && it.selector.isNotBlank()
        }.maxByOrNull { it.bandwidthKbps }?.selector
        return if (bestAudio != null) selector + "+" + bestAudio else selector
    }

    private fun qualityOf(v: MediaVariant?): String {
        if (v == null) return ""
        if (v.height > 0) return v.height.toString() + "p"
        if (v.bandwidthKbps > 0) return v.bandwidthKbps.toString() + "k"
        return if (v.audioOnly) "audio" else ""
    }

    private fun ytdlpPlan(
        url: String,
        format: String,
        formatLabel: String,
        quality: String,
        headers: List<String>,
        wrappedAuto: Boolean = false
    ): DownloadPlan {
        val inner = RouteCodec.ytdlp(format)
        return DownloadPlan(
            kind = PlanKind.YTDLP,
            url = url,
            formatId = if (wrappedAuto) RouteCodec.auto(inner) else inner,
            engineId = "ytdlp",
            engineName = "yt-dlp",
            format = formatLabel,
            quality = quality,
            headers = headers
        )
    }

    /**
     * [engineChoice]: "suhub" (Suhub engine only, refuse when it cannot), "ytdlp" (yt-dlp only)
     * or "auto" (Suhub engine, with a yt-dlp fallback only for this task when chosen).
     */
    fun plan(
        pageUrl: String,
        mediaUrl: String,
        chosen: MediaVariant?,
        variants: List<MediaVariant>,
        resourceKind: ResourceKind,
        resourceFormat: String,
        engineId: String = "",
        engineChoice: String = "auto"
    ): DownloadPlan {
        val choice = if (engineChoice == "suhub" || engineChoice == "ytdlp") engineChoice else "auto"
        val engine = SiteEngines.byId(engineId)
            ?: SiteEngines.engineForUrl(mediaUrl)
            ?: SiteEngines.engineForUrl(pageUrl)
        val headers = engine?.headers ?: listOf(
            SiteEngines.HEADER_REFERER, SiteEngines.HEADER_UA, SiteEngines.HEADER_COOKIE
        )
        val engineName = engine?.name ?: SiteEngines.FALLBACK_NAME
        val variant = chosen ?: bestVariant(variants)
        if (variant != null && !variantAvailable(variant)) {
            return DownloadPlan(
                kind = PlanKind.YTDLP,
                url = mediaUrl,
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = variantFormat(variant),
                headers = headers,
                refusal = variant.refusal.ifBlank { FormatSelect.NO_VARIANT }
            )
        }
        val variantUrl = variant?.url.orEmpty()
        val url = variantUrl.takeIf { it.isNotBlank() && BrowserUrl.isHttp(it) } ?: mediaUrl
        val format = variant?.let { variantFormat(it) } ?: resourceFormat.ifBlank { MediaDetect.formatOf(url) }
        val quality = qualityOf(variant)
        val isAudio = variant?.audioOnly == true || resourceKind == ResourceKind.AUDIO
        val target = pageUrl.takeIf { BrowserUrl.isHttp(it) } ?: url

        // yt-dlp chosen explicitly: the app engine does the download.
        if (choice == "ytdlp") {
            val rawSelector = variant?.selector?.takeIf { it.isNotBlank() }
                ?: if (engine?.id == "youtube") FormatSelect.VIDEO else FormatSelect.selector(isAudio, null)
            val selector = if (engine?.id == "youtube") youtubeFormat(rawSelector, variant, variants) else rawSelector
            return ytdlpPlan(
                url = if (engine?.id == "youtube") target else url,
                format = selector,
                formatLabel = format.ifBlank { "MP4" },
                quality = quality,
                headers = headers
            )
        }

        fun wrap(inner: String): String = if (choice == "auto") RouteCodec.auto(inner) else inner

        fun autoFallback(refusal: String, selector: String? = null): DownloadPlan {
            if (choice == "auto") {
                return ytdlpPlan(
                    url = if (engine?.id == "youtube") target else url,
                    format = selector ?: FormatSelect.selector(isAudio, null),
                    formatLabel = format.ifBlank { "MP4" },
                    quality = quality,
                    headers = headers
                )
            }
            return DownloadPlan(
                kind = PlanKind.YTDLP,
                url = url,
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = format,
                quality = quality,
                headers = headers,
                refusal = refusal
            )
        }

        // Our own HLS engine.
        val hls = MediaDetect.isHls(url) ||
            (variant != null && variant.format.equals("HLS", ignoreCase = true)) ||
            (variant == null && resourceFormat.equals("HLS", ignoreCase = true) && !MediaDetect.isDash(mediaUrl))
        if (hls) {
            val audioUrl = if (variant != null) audioUrlFor(variant, variants) else ""
            return DownloadPlan(
                kind = PlanKind.HLS,
                url = url,
                formatId = wrap(RouteCodec.hls(audioUrl)),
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
                formatId = wrap(RouteCodec.dash(variant?.height ?: 0)),
                engineId = engine?.id ?: SiteEngines.DASH.id,
                engineName = engine?.name ?: SiteEngines.DASH.name,
                format = "DASH",
                quality = quality,
                headers = headers
            )
        }

        if (engine?.id == "youtube") {
            val selector = variant?.selector.orEmpty().ifBlank { itagFromUrl(url) }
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
                            formatId = wrap(RouteCodec.pair(bestAudio.url)),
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
                    formatId = wrap(RouteCodec.DIRECT),
                    engineId = "youtube",
                    engineName = "YouTube",
                    format = format.ifBlank { "MP4" },
                    quality = quality,
                    headers = headers
                )
            }
            return autoFallback(
                "Signature required: this YouTube format has no direct URL; pick Auto or yt-dlp",
                selector = if (selector.isBlank()) FormatSelect.VIDEO else youtubeFormat(selector, variant, variants)
            )
        }

        if (variant != null && variantUrl.isNotBlank() && BrowserUrl.isHttp(variantUrl)) {
            // A site engine's own direct stream (TikTok, Instagram, X, Facebook).
            return DownloadPlan(
                kind = PlanKind.DIRECT,
                url = variantUrl,
                formatId = wrap(RouteCodec.DIRECT),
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
                formatId = wrap(RouteCodec.DIRECT),
                audioUrl = "",
                engineId = engine?.id.orEmpty(),
                engineName = engineName,
                format = format.ifBlank { ext.uppercase(Locale.US) },
                quality = quality,
                headers = headers
            )
        }
        return autoFallback("Unsupported stream for the Suhub engine")
    }
}
