package com.suhub.app

import java.util.Locale

/**
 * Format selection rules for yt-dlp downloads. HLS and DASH manifests can list image
 * renditions (webp/jpg/png) next to or instead of video; the old "bv*+ba/b" selector let
 * the generic extractor pick a webp image and fail with "Unable to download webp".
 * The selectors here always require a real video codec and skip image extensions, and an
 * image-only failure is reported as no downloadable video variant with the formats seen.
 */
object FormatSelect {
    val imageExts = setOf("webp", "jpg", "jpeg", "png", "gif", "avif", "bmp", "heic", "svg")

    private const val SKIP_IMAGES =
        "[ext!=webp][ext!=jpg][ext!=jpeg][ext!=png][ext!=gif][ext!=avif][ext!=bmp][ext!=heic][ext!=svg]"

    /** Video: a real video track plus audio, with image extensions excluded at every fallback. */
    const val VIDEO =
        "bestvideo" + SKIP_IMAGES + "[vcodec!=none][vcodec!=images]+bestaudio/best" + SKIP_IMAGES +
            "[vcodec!=none][vcodec!=images]/best" + SKIP_IMAGES

    /** Audio: audio only, with image extensions excluded so a cover image is never picked. */
    const val AUDIO =
        "bestaudio" + SKIP_IMAGES + "/best" + SKIP_IMAGES

    const val NO_VARIANT = "No downloadable video variant"

    fun selector(audio: Boolean, custom: String?): String {
        val chosen = custom?.trim().orEmpty()
        if (chosen.isNotEmpty()) return chosen
        return if (audio) AUDIO else VIDEO
    }

    fun isImageExt(ext: String?): Boolean =
        ext?.trim()?.lowercase(Locale.US)?.let { it in imageExts } == true

    /** True for HLS and DASH manifest links, with or without a query string. */
    fun isStream(url: String?): Boolean {
        val clean = url?.trim()?.lowercase(Locale.US).orEmpty()
        if (clean.isEmpty()) return false
        val path = clean.substringBefore('?').substringBefore('#')
        return path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    private val imageWord = Regex("""\b(webp|jpe?g|png|gif|avif|bmp|heic|svg)\b""", RegexOption.IGNORE_CASE)

    /** Image extensions the engine or manifest error text mentions, in order, without duplicates. */
    fun mentionedImages(raw: String?): List<String> {
        val out = LinkedHashSet<String>()
        for (m in imageWord.findAll(raw.orEmpty())) {
            val ext = m.groupValues[1].lowercase(Locale.US).replace("jpeg", "jpg")
            if (ext in imageExts) out.add(ext)
        }
        return out.toList()
    }

    /** True when yt-dlp failed because only image formats (or no video format) were available. */
    fun isImageOnlyError(raw: String?): Boolean {
        val lower = raw.orEmpty().replace("\r", "").lowercase(Locale.US)
        if (lower.isEmpty()) return false
        if (lower.contains("requested format is not available")) return true
        if (lower.contains("no video formats found")) return true
        val mentionsImage = mentionedImages(lower).isNotEmpty()
        if (mentionsImage && (lower.contains("unable to download") || lower.contains("unsupported") ||
                lower.contains("no video") || lower.contains("only image") || lower.contains("not a video"))
        ) {
            return true
        }
        return false
    }

    /** The refusal line for an image-only failure, with the variants the manifest listed when known. */
    fun refusalMessage(raw: String?, variants: List<String> = emptyList()): String {
        val listed = if (variants.isNotEmpty()) variants else mentionedImages(raw).map { "image/$it" }
        return if (listed.isEmpty()) NO_VARIANT else NO_VARIANT + " · manifest lists: " + listed.joinToString(", ")
    }

    /**
     * yt-dlp HLS downloader preference: ffmpeg when it is ready, otherwise the native downloader.
     * A standalone boolean flag with no value; passing "true" beside it made yt-dlp read "true"
     * as the URL ("[generic] 'true' is not a valid URL").
     */
    fun hlsPreferArg(ffmpegReady: Boolean): String =
        if (ffmpegReady) "--hls-prefer-ffmpeg" else "--hls-prefer-native"
}
