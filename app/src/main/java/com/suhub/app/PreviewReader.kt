package com.suhub.app

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject

/** What a pasted link turns out to be. */
sealed class LinkProbeResult {
    data class Single(val preview: Preview) : LinkProbeResult()
    data class Playlist(val info: PlaylistInfo) : LinkProbeResult()
}

/** Reads a link with yt-dlp's -J and keeps what the result card and pickers show. */
object PreviewReader {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /** A flat read so a playlist answers with its entries without resolving each video. */
    fun probe(context: Context, url: String): LinkProbeResult? {
        val request = YoutubeDLRequest(url)
        request.addOption("-J")
        request.addOption("--flat-playlist")
        request.addOption("--no-warnings")
        request.addOption("--user-agent", USER_AGENT)
        val response = YoutubeDL.getInstance().execute(request, null, null)
        return parseResult(url, response.out)
    }

    fun read(context: Context, url: String): Preview? = when (val result = probe(context, url)) {
        is LinkProbeResult.Single -> result.preview
        is LinkProbeResult.Playlist -> null
        null -> null
    }

    fun parseResult(url: String, json: String): LinkProbeResult? {
        PlaylistParse.parse(json, url)?.let { return LinkProbeResult.Playlist(it) }
        val preview = parse(url, json) ?: return null
        return LinkProbeResult.Single(preview)
    }

    fun parse(url: String, json: String): Preview? {
        var root = JSONObject(json)
        if (!root.has("formats") && root.has("entries")) {
            val entries = root.optJSONArray("entries")
            val first = if (entries != null && entries.length() > 0) entries.optJSONObject(0) else null
            if (first != null) root = first
        }

        val formats = MediaFormats.parse(root)
        val best = MediaFormats.bestVideo(formats)
        var bestSize = best?.sizeBytes ?: 0L
        if (bestSize <= 0L) bestSize = root.optLong("filesize_approx", 0L)
        val title = root.optString("title", "").ifBlank { url }
        val channel = listOf("uploader", "channel", "creator")
            .map { root.optString(it, "") }
            .firstOrNull { it.isNotBlank() } ?: ""

        return Preview(
            url = url,
            title = title,
            channel = channel,
            durationSec = root.optDouble("duration", 0.0).toLong(),
            sizeBytes = bestSize,
            thumbUrl = thumbOf(root),
            bestFormatId = best?.selector,
            formats = formats,
            subtitleLangs = subtitleLangs(root)
        )
    }

    private fun subtitleLangs(root: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        val manual = root.optJSONObject("subtitles")
        val auto = root.optJSONObject("automatic_captions")
        if (manual != null) {
            val keys = manual.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isNotEmpty() && key != "live_chat") out.add(key)
            }
        }
        if (auto != null) {
            val keys = auto.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isNotEmpty() && key != "live_chat") out.add(key)
            }
        }
        return out.toList().sorted()
    }

    private fun thumbOf(root: JSONObject): String? {
        val direct = root.optString("thumbnail", "")
        if (direct.isNotBlank()) return direct
        val list: JSONArray = root.optJSONArray("thumbnails") ?: return null
        var best: String? = null
        var bestWidth = -1
        for (i in 0 until list.length()) {
            val t = list.optJSONObject(i) ?: continue
            val url = t.optString("url", "")
            if (url.isBlank()) continue
            val width = t.optInt("width", 0)
            if (width >= bestWidth) {
                bestWidth = width
                best = url
            }
        }
        return best
    }
}
