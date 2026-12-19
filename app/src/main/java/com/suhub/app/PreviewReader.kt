package com.suhub.app

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** What a pasted link turns out to be. */
sealed class LinkProbeResult {
    data class Single(val preview: Preview) : LinkProbeResult()
    data class Playlist(val info: PlaylistInfo) : LinkProbeResult()
}

/** Formats and subtitles read from a full yt-dlp probe, with the engine's own error line when it fails. */
data class FormatProbe(
    val formats: List<FormatOption> = emptyList(),
    val subtitleLangs: List<String> = emptyList(),
    val durationSec: Long = 0L,
    val error: String = ""
)

/** Reads a link with yt-dlp's -J and keeps what the result card and pickers show. */
object PreviewReader {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /**
     * True for channel, playlist and search URLs that need --flat-playlist so listing them
     * does not resolve every video. A single video link is probed in full so its formats
     * come back in the same answer.
     */
    fun isPlaylistUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        // A watch, shorts or youtu.be link is one video even when it carries a list= parameter.
        if (lower.contains("youtube.com/watch") || lower.contains("youtu.be/") ||
            lower.contains("youtube.com/shorts/") || lower.contains("youtube.com/live/")
        ) return false
        if (lower.contains("list=")) return true
        return lower.contains("/playlist") || lower.contains("/channel/") || lower.contains("/@") ||
            lower.contains("/c/") || lower.contains("/user/") || lower.contains("/results") ||
            lower.contains("/feed/") || lower.contains("/videos")
    }

    /** The listing options for a link: -J always, --flat-playlist only for playlist-like URLs. */
    fun probeArgs(url: String): List<String> {
        val args = ArrayList<String>()
        args.add("-J")
        if (isPlaylistUrl(url)) args.add("--flat-playlist") else args.add("--no-playlist")
        args.add("--no-warnings")
        return args
    }

    /** Full format extraction options: the same single-video rules as the probe. */
    fun formatArgs(url: String): List<String> = probeArgs(url)

    /** The first real engine error line, without the ERROR: prefix, for the format sheet. */
    fun errorLine(raw: String?): String {
        val line = raw.orEmpty().replace("\r", "").lineSequence()
            .map { it.trim().removePrefix("ERROR:").trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("WARNING:") }
        return line?.take(220) ?: "Could not read the formats from the engine"
    }

    /** A read of the link; playlists are listed flat so they do not resolve every video. */
    fun probe(context: Context, url: String): LinkProbeResult? {
        val request = YoutubeDLRequest(url)
        for (option in probeArgs(url)) request.addOption(option)
        request.addOption("--user-agent", USER_AGENT)
        val response = YoutubeDL.getInstance().execute(request, null, null)
        return parseResult(url, response.out)
    }

    /**
     * Full extraction without --flat-playlist: yt-dlp's own format list for the link, or the
     * engine's actual error line so the sheet can show it with a Retry.
     */
    fun formats(context: Context, url: String): FormatProbe {
        return try {
            val request = YoutubeDLRequest(url)
            for (option in formatArgs(url)) request.addOption(option)
            request.addOption("--user-agent", USER_AGENT)
            val response = YoutubeDL.getInstance().execute(request, null, null)
            val out = response.out ?: ""
            val parsed = try {
                parse(url, out)
            } catch (_: Throwable) {
                null
            }
            if (parsed == null) {
                FormatProbe(error = errorLine(out))
            } else {
                FormatProbe(parsed.formats, parsed.subtitleLangs, parsed.durationSec)
            }
        } catch (t: Throwable) {
            FormatProbe(error = errorLine(t.message))
        }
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
        val hasFormats = (root.optJSONArray("formats")?.length() ?: 0) > 0
        if (!hasFormats && root.has("entries")) {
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
