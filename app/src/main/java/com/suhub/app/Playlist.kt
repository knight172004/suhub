package com.suhub.app

import org.json.JSONArray
import org.json.JSONObject

data class PlaylistEntry(
    val index: Int,
    val url: String,
    val title: String,
    val durationSec: Long = 0L,
    val sizeBytes: Long = 0L,
    val thumbUrl: String? = null,
    val channel: String = ""
)

data class PlaylistInfo(
    val title: String,
    val entries: List<PlaylistEntry>
) {
    val count: Int get() = entries.size
    val totalDurationSec: Long get() = entries.sumOf { it.durationSec }
    val totalSizeBytes: Long get() = entries.sumOf { it.sizeBytes }
    val knownSizeCount: Int get() = entries.count { it.sizeBytes > 0L }
}

/** Parses a yt-dlp --flat-playlist -J result. A single video returns null. Pure JVM code. */
object PlaylistParse {

    fun parse(json: String, fallbackUrl: String = ""): PlaylistInfo? {
        val root = try {
            JSONObject(json)
        } catch (_: Throwable) {
            return null
        }
        val type = root.optString("_type", "")
        if (type != "playlist" && type != "multi_video") return null
        val array: JSONArray = root.optJSONArray("entries") ?: return null
        if (array.length() == 0) return null
        val entries = ArrayList<PlaylistEntry>()
        for (i in 0 until array.length()) {
            val e = array.optJSONObject(i) ?: continue
            val url = entryUrl(e, fallbackUrl)
            if (url.isBlank()) continue
            val title = e.optString("title", "").ifBlank {
                e.optString("fulltitle", "").ifBlank { "Item " + (i + 1) }
            }
            entries.add(
                PlaylistEntry(
                    index = i + 1,
                    url = url,
                    title = title,
                    durationSec = e.optDouble("duration", 0.0).toLong().coerceAtLeast(0L),
                    sizeBytes = sizeOf(e),
                    thumbUrl = thumbOf(e),
                    channel = listOf("uploader", "channel", "creator")
                        .map { e.optString(it, "") }
                        .firstOrNull { it.isNotBlank() }
                        ?: ""
                )
            )
        }
        if (entries.isEmpty()) return null
        val title = root.optString("title", "").ifBlank { "Playlist" }
        return PlaylistInfo(title = title, entries = entries)
    }

    private fun entryUrl(e: JSONObject, fallbackUrl: String): String {
        val page = e.optString("webpage_url", "").trim()
        if (page.startsWith("http://") || page.startsWith("https://")) return page
        val raw = e.optString("url", "").trim()
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        val id = e.optString("id", "").trim()
        val videoId = raw.ifBlank { id }
        val fallbackHost = fallbackUrl.substringAfter("://").substringBefore("/").lowercase()
        if (videoId.isNotBlank() && (fallbackHost.contains("youtube") || fallbackHost.contains("youtu.be"))) {
            return "https://www.youtube.com/watch?v=" + videoId
        }
        return ""
    }

    private fun sizeOf(e: JSONObject): Long {
        val exact = e.optLong("filesize", 0L)
        if (exact > 0L) return exact
        val approx = e.optLong("filesize_approx", 0L)
        return if (approx > 0L) approx else 0L
    }

    private fun thumbOf(e: JSONObject): String? {
        val direct = e.optString("thumbnail", "").trim()
        if (direct.isNotBlank()) return direct
        val list = e.optJSONArray("thumbnails") ?: return null
        var best: String? = null
        var bestWidth = -1
        for (i in 0 until list.length()) {
            val t = list.optJSONObject(i) ?: continue
            val url = t.optString("url", "").trim()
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
