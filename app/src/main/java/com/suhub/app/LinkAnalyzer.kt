package com.suhub.app

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class LinkFacts(
    val title: String,
    val uploader: String,
    val durationSec: Long,
    val formatsCount: Int,
    val bestFormats: List<String>,
    val subtitleLangs: List<String>,
    val playlistCount: Int
)

data class HeadFacts(
    val status: Int,
    val contentType: String,
    val contentLength: Long,
    val acceptsRanges: Boolean
)

data class AnalyzeResult(
    val url: String,
    val facts: LinkFacts?,
    val head: HeadFacts?,
    val raw: String,
    val note: String?
)

/** Link analyzer: the yt-dlp answer as it comes back, plus a direct HTTP HEAD probe. */
object LinkAnalyzer {
    private const val RAW_LIMIT = 24000

    fun analyze(context: Context, url: String): AnalyzeResult {
        var facts: LinkFacts? = null
        var raw = ""
        var note: String? = null
        if (!Engine.isReady) {
            note = "Engine is not ready"
        } else {
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("-J")
                request.addOption("--flat-playlist")
                request.addOption("--no-warnings")
                request.addOption("--user-agent", PreviewReader.USER_AGENT)
                val response = YoutubeDL.getInstance().execute(request, null, null)
                raw = response.out ?: ""
                facts = parse(url, raw)
                if (facts == null) note = "Could not read the engine answer"
            } catch (t: Throwable) {
                note = (t.message ?: "Engine could not read this link").lineSequence().firstOrNull()?.trim()
            }
        }
        val head = head(url)
        if (facts == null && note == null && head == null) note = "Could not read this link"
        return AnalyzeResult(
            url = url,
            facts = facts,
            head = head,
            raw = if (raw.length > RAW_LIMIT) raw.take(RAW_LIMIT) + "\n..." else raw,
            note = note
        )
    }

    fun head(url: String): HeadFacts? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as? HttpURLConnection ?: return null
            conn.requestMethod = "HEAD"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", PreviewReader.USER_AGENT)
            val status = conn.responseCode
            val type = conn.contentType.orEmpty()
            val length = conn.contentLengthLong
            val ranges = conn.getHeaderField("Accept-Ranges")?.lowercase()?.contains("bytes") == true ||
                conn.getHeaderField("Content-Range")?.isNotEmpty() == true
            HeadFacts(status, type, if (length < 0) 0L else length, ranges)
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    fun parse(url: String, json: String): LinkFacts? {
        return try {
            val root = JSONObject(json)
            val entries = root.optJSONArray("entries")
            val isPlaylist = root.optString("_type", "") == "playlist" ||
                (entries != null && !root.has("formats"))
            val playlistCount = if (isPlaylist && entries != null) entries.length() else 0
            var node = root
            if (isPlaylist && entries != null && entries.length() > 0) {
                val first = entries.optJSONObject(0)
                if (first != null) node = first
            }
            val formats = MediaFormats.parse(node)
            val video = MediaFormats.video(formats)
            val best = video.take(3).map { it.label }.ifEmpty { formats.take(3).map { it.label } }
            val subtitles = LinkedHashSet<String>()
            listOf("subtitles", "automatic_captions").forEach { key ->
                val obj = node.optJSONObject(key)
                if (obj != null) {
                    val it = obj.keys()
                    while (it.hasNext()) {
                        val lang = it.next().trim()
                        if (lang.isNotEmpty() && lang != "live_chat") subtitles.add(lang)
                    }
                }
            }
            val title = node.optString("title", "").ifBlank { root.optString("title", url) }
            val uploader = listOf("uploader", "channel", "creator")
                .map { node.optString(it, "") }
                .firstOrNull { it.isNotBlank() } ?: root.optString("uploader", "")
            val duration = node.optDouble("duration", 0.0).toLong()
            LinkFacts(
                title = title,
                uploader = uploader,
                durationSec = duration,
                formatsCount = formats.size,
                bestFormats = best,
                subtitleLangs = subtitles.toList().sorted(),
                playlistCount = playlistCount
            )
        } catch (_: Throwable) {
            null
        }
    }
}
