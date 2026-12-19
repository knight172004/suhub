package com.suhub.app

import com.suhub.app.browser.MediaDetect
import java.util.Locale
import kotlin.math.ceil

/** One chosen DASH representation resolved into a playlist our segment fetcher can download. */
data class DashPick(
    val representationId: String = "",
    val segments: List<String> = emptyList(),
    val initUri: String = "",
    val durationSec: Long = 0L,
    val mime: String = "",
    val refusal: String = ""
)

/**
 * Our own DASH engine (no yt-dlp): reads an MPD, picks the representation the user asked for
 * (height for video, highest bitrate for audio), resolves SegmentTemplate, SegmentList,
 * SegmentTimeline or a plain BaseURL file into the exact segment URLs, and refuses DRM.
 */
object DashEngine {
    private val attrRe = Regex("([A-Za-z0-9:_-]+)\\s*=\\s*\"([^\"]*)\"")

    private class Rep(
        val id: String,
        val bandwidth: Int,
        val width: Int,
        val height: Int,
        val codecs: String,
        val mime: String,
        val audioOnly: Boolean,
        val body: String,
        val setBody: String,
        val setAttrs: String
    )

    private fun attrsOf(raw: String): Map<String, String> {
        val out = HashMap<String, String>()
        attrRe.findAll(raw).forEach { m -> out.putIfAbsent(m.groupValues[1], m.groupValues[2]) }
        return out
    }

    private fun audioCodec(codecs: String): Boolean {
        val c = codecs.lowercase(Locale.US)
        return c.contains("mp4a") || c.contains("opus") || c.contains("ac-3") || c.contains("ec-3") || c.contains("vorbis")
    }

    private fun videoCodec(codecs: String): Boolean {
        val c = codecs.lowercase(Locale.US)
        return c.startsWith("avc") || c.startsWith("hev") || c.startsWith("hvc") || c.startsWith("vp") ||
            c.startsWith("av0") || c.startsWith("mp4v")
    }

    private fun parseReps(text: String): List<Rep> {
        val out = ArrayList<Rep>()
        val setRe = Regex("<AdaptationSet\\b([^>]*)>(.*?)</AdaptationSet>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        setRe.findAll(text).forEach { sm ->
            val setAttrs = sm.groupValues[1]
            val setBody = sm.groupValues[2]
            val sa = attrsOf(setAttrs)
            val setMime = sa["MIMETYPE"].orEmpty()
            val setType = sa["CONTENTTYPE"].orEmpty().lowercase(Locale.US)
            val setCodecs = sa["CODECS"].orEmpty()
            val repRe = Regex("<Representation\\b([^>]*)(?:/>|>(.*?)</Representation>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            repRe.findAll(setBody).forEach { rm ->
                val a = attrsOf(rm.groupValues[1])
                val body = rm.groupValues.getOrNull(2).orEmpty()
                val mime = a["MIMETYPE"].orEmpty().ifBlank { setMime }.lowercase(Locale.US)
                val codecs = a["CODECS"].orEmpty().ifBlank { setCodecs }
                val width = a["WIDTH"]?.toIntOrNull() ?: 0
                val height = a["HEIGHT"]?.toIntOrNull() ?: 0
                val bandwidth = a["BANDWIDTH"]?.toIntOrNull() ?: 0
                if (mime.startsWith("image/") || setType == "image") return@forEach
                val looksVideo = videoCodec(codecs)
                val audioOnly = mime.startsWith("audio/") || setType == "audio" ||
                    (!looksVideo && height == 0 && width == 0 && audioCodec(codecs))
                if (mime.startsWith("video/") == false && mime.startsWith("audio/") == false &&
                    !looksVideo && !audioCodec(codecs)
                ) return@forEach
                out.add(
                    Rep(
                        id = a["ID"].orEmpty().ifBlank { "rep-" + out.size },
                        bandwidth = bandwidth,
                        width = width,
                        height = height,
                        codecs = codecs,
                        mime = mime,
                        audioOnly = audioOnly,
                        body = body,
                        setBody = setBody,
                        setAttrs = setAttrs
                    )
                )
            }
        }
        return out
    }

    private fun tagValue(body: String, tag: String): String {
        val m = Regex("<" + tag + "\\b([^>]*?)/?>", RegexOption.IGNORE_CASE).find(body) ?: return ""
        return m.groupValues[1]
    }

    private fun tagBody(body: String, tag: String): String {
        val m = Regex("<" + tag + "\\b[^>]*>(.*?)</" + tag + ">", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(body) ?: return ""
        return m.groupValues[1]
    }

    private fun fillTemplate(template: String, repId: String, bandwidth: Int, number: Long, time: Long): String {
        var out = template
            .replace("\$RepresentationID\$", repId)
            .replace("\$Bandwidth\$", bandwidth.toString())
        out = out.replace("\$Number%05d\$", String.format(Locale.US, "%05d", number))
        out = out.replace("\$Number\$", number.toString())
        out = out.replace("\$Time\$", time.toString())
        return out
    }

    private fun resolveSegments(text: String, baseUrl: String, rep: Rep, durationSec: Long): DashPick {
        val combined = rep.body + "\n" + rep.setBody
        val baseTag = tagBody(combined, "BaseURL").trim()
        val mediaBase = if (baseTag.isNotBlank()) MediaDetect.resolveUrl(baseUrl, baseTag) ?: baseUrl else baseUrl
        val initTag = tagValue(combined, "Initialization")
        val initSource = attrsOf(initTag)["sourceURL"].orEmpty().ifBlank {
            Regex("sourceURL\\s*=\\s*\"([^\"]+)\"").find(tagBody(rep.body, "Initialization"))?.groupValues?.get(1).orEmpty()
        }
        val template = tagValue(combined, "SegmentTemplate")
        val listBody = tagBody(combined, "SegmentList")
        val timeline = tagBody(rep.body.ifBlank { rep.setBody }, "SegmentTimeline")
        val initUri = if (initSource.isNotBlank()) MediaDetect.resolveUrl(mediaBase, initSource).orEmpty() else ""
        val segments = ArrayList<String>()
        if (template.isNotBlank()) {
            val ta = attrsOf(template)
            val media = ta["media"].orEmpty()
            val init = ta["initialization"].orEmpty()
            val timescale = ta["timescale"]?.toLongOrNull() ?: 1L
            val duration = ta["duration"]?.toLongOrNull() ?: 0L
            val startNumber = ta["startNumber"]?.toLongOrNull() ?: 1L
            var initFinal = initUri
            if (initFinal.isBlank() && init.isNotBlank()) {
                initFinal = MediaDetect.resolveUrl(mediaBase, fillTemplate(init, rep.id, rep.bandwidth, startNumber, 0L)).orEmpty()
            }
            if (timeline.isNotBlank()) {
                val segs = Regex("<S\\b([^>]*)/?>", RegexOption.IGNORE_CASE).findAll(timeline).toList()
                var time = 0L
                var number = startNumber
                for (s in segs) {
                    val a = attrsOf(s.groupValues[1])
                    val d = a["d"]?.toLongOrNull() ?: 0L
                    val r = a["r"]?.toIntOrNull() ?: 0
                    val t = a["t"]?.toLongOrNull()
                    if (t != null) time = t
                    for (i in 0..r) {
                        segments.add(MediaDetect.resolveUrl(mediaBase, fillTemplate(media, rep.id, rep.bandwidth, number, time)).orEmpty())
                        time += d
                        number += 1L
                    }
                }
            } else if (duration > 0L && durationSec > 0L && media.isNotBlank()) {
                val count = ceil(durationSec.toDouble() * timescale.toDouble() / duration.toDouble()).toInt().coerceAtLeast(1)
                for (i in 0 until count) {
                    val number = startNumber + i
                    val t = i.toLong() * duration
                    segments.add(MediaDetect.resolveUrl(mediaBase, fillTemplate(media, rep.id, rep.bandwidth, number, t)).orEmpty())
                }
            } else if (media.isNotBlank() && !media.contains("\$Number") && !media.contains("\$Time")) {
                segments.add(MediaDetect.resolveUrl(mediaBase, fillTemplate(media, rep.id, rep.bandwidth, startNumber, 0L)).orEmpty())
            }
            return DashPick(rep.id, segments.filter { it.isNotBlank() }, initFinal, durationSec, rep.mime)
        }
        if (listBody.isNotBlank()) {
            val init = tagBody(listBody, "Initialization")
            val initFinal = initUri.ifBlank {
                val u = Regex("sourceURL\\s*=\\s*\"([^\"]+)\"").find(init)?.groupValues?.get(1).orEmpty()
                if (u.isBlank()) "" else MediaDetect.resolveUrl(mediaBase, u).orEmpty()
            }
            Regex("<SegmentURL\\b([^>]*)/?>", RegexOption.IGNORE_CASE).findAll(listBody).forEach { m ->
                val media = attrsOf(m.groupValues[1])["media"].orEmpty()
                if (media.isNotBlank()) {
                    MediaDetect.resolveUrl(mediaBase, media)?.let { segments.add(it) }
                }
            }
            return DashPick(rep.id, segments, initFinal, durationSec, rep.mime)
        }
        if (baseTag.isNotBlank()) {
            segments.add(mediaBase)
            return DashPick(rep.id, segments, "", durationSec, rep.mime)
        }
        return DashPick(rep.id, emptyList(), "", durationSec, rep.mime, "Unavailable manifest: DASH representation has no segment URLs")
    }

    /**
     * Picks the representation: for video the one at the requested height (or the closest lower
     * one), for audio the highest bitrate, then resolves its segment URLs.
     */
    fun pick(text: String, baseUrl: String, height: Int, audioOnly: Boolean): DashPick {
        if (text.isBlank()) return DashPick(refusal = MediaDetect.REFUSE_MANIFEST)
        if (!text.contains("<MPD", ignoreCase = true)) {
            return DashPick(refusal = if (text.trimStart().startsWith("<")) MediaDetect.REFUSE_NOT_STREAM else MediaDetect.REFUSE_MANIFEST)
        }
        val drm = MediaDetect.drmReason(text)
        if (drm.isNotBlank()) return DashPick(refusal = drm)
        val reps = parseReps(text)
        if (reps.isEmpty()) return DashPick(refusal = FormatSelect.NO_VARIANT)
        val candidates = reps.filter { if (audioOnly) it.audioOnly else !it.audioOnly }
        if (candidates.isEmpty()) {
            val listed = reps.map { if (it.audioOnly) "audio/" + it.codecs else "video/" + it.codecs }
            return DashPick(refusal = FormatSelect.refusalMessage(null, listed))
        }
        val chosen = if (audioOnly) {
            candidates.maxByOrNull { it.bandwidth }!!
        } else if (height > 0) {
            candidates.filter { it.height in 1..height }.maxByOrNull { it.height * 100000 + it.bandwidth }
                ?: candidates.filter { it.height > 0 }.minByOrNull { it.height }
                ?: candidates.maxByOrNull { it.bandwidth }!!
        } else {
            candidates.maxByOrNull { it.height * 100000 + it.bandwidth }!!
        }
        val durationText = Regex("mediaPresentationDuration\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1).orEmpty()
        val durationSec = if (durationText.isBlank()) 0L else MediaDetect.isoDuration(durationText)
        return resolveSegments(text, baseUrl, chosen, durationSec)
    }

    fun pickForChosen(text: String, baseUrl: String, chosen: com.suhub.app.browser.MediaVariant): DashPick {
        val reps = parseReps(text)
        val match = reps.firstOrNull { !chosen.audioOnly && chosen.height > 0 && it.height == chosen.height && !it.audioOnly }
            ?: reps.firstOrNull { !chosen.audioOnly && it.bandwidth / 1000 == chosen.bandwidthKbps && !it.audioOnly }
        return pick(text, baseUrl, match?.height ?: chosen.height, chosen.audioOnly)
    }
}
