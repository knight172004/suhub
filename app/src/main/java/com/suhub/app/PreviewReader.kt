package com.suhub.app

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject

/** Reads a link with yt-dlp's -J and keeps what the result card shows. */
object PreviewReader {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    fun read(context: Context, url: String): Preview? {
        val request = YoutubeDLRequest(url)
        request.addOption("-J")
        request.addOption("--no-warnings")
        request.addOption("--no-playlist")
        request.addOption("--user-agent", USER_AGENT)
        val response = YoutubeDL.getInstance().execute(request, null, null)
        return parse(url, response.out)
    }

    fun parse(url: String, json: String): Preview? {
        var root = JSONObject(json)
        if (!root.has("formats") && root.has("entries")) {
            val entries = root.optJSONArray("entries")
            val first = if (entries != null && entries.length() > 0) entries.optJSONObject(0) else null
            if (first != null) root = first
        }

        val formats = root.optJSONArray("formats")
        var bestHeight = -1
        var bestSize = 0L
        var bestFormatId: String? = null

        if (formats != null) {
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val ext = f.optString("ext", "")
                if (ext.isEmpty() || ext == "mhtml" || ext == "storyboard") continue
                val vcodec = f.optString("vcodec", "none")
                val acodec = f.optString("acodec", "none")
                val hasVideo = vcodec.isNotEmpty() && vcodec != "none"
                val hasAudio = acodec.isNotEmpty() && acodec != "none"
                if (!hasVideo || !hasAudio) continue
                val height = f.optInt("height", 0)
                val size = sizeOf(f)
                if (height > bestHeight || (height == bestHeight && size > bestSize)) {
                    bestHeight = height
                    bestSize = size
                    bestFormatId = f.optString("format_id", "").ifBlank { null }
                }
            }
        }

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
            bestFormatId = bestFormatId
        )
    }

    private fun sizeOf(f: JSONObject): Long {
        val exact = f.optLong("filesize", 0L)
        if (exact > 0L) return exact
        val approx = f.optLong("filesize_approx", 0L)
        return if (approx > 0L) approx else 0L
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
