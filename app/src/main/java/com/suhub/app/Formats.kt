package com.suhub.app

import org.json.JSONObject
import java.util.Locale

enum class FormatKind { VIDEO, AUDIO }

/** One real format yt-dlp reports for a link. Pure data so it can be tested on the JVM. */
data class FormatOption(
    val id: String,
    val kind: FormatKind,
    val ext: String,
    val height: Int = 0,
    val bitrateKbps: Int = 0,
    val sizeBytes: Long = 0L,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val sha256: String = "",
    val md5: String = ""
) {
    /** What yt-dlp is asked for. A video-only format is merged with the best audio. */
    val selector: String
        get() = if (kind == FormatKind.VIDEO && !hasAudio) "$id+ba/b" else id

    val resolution: String
        get() = if (height > 0) "${height}p" else ""

    /** The value the filename template's {quality} placeholder gets for this choice. */
    val qualityLabel: String
        get() = when (kind) {
            FormatKind.VIDEO -> resolution.ifBlank { ext.ifBlank { "video" } }
            FormatKind.AUDIO -> if (bitrateKbps > 0) "${bitrateKbps}kbps" else "audio"
        }

    val label: String
        get() = when (kind) {
            FormatKind.VIDEO -> listOf(
                resolution.ifBlank { "Video" },
                ext,
                if (bitrateKbps > 0) "${bitrateKbps}k" else "",
                if (hasAudio) "with audio" else "video only"
            ).filter { it.isNotBlank() }.joinToString(" · ")
            FormatKind.AUDIO -> listOf(
                if (bitrateKbps > 0) "${bitrateKbps}kbps" else "Audio",
                ext
            ).filter { it.isNotBlank() }.joinToString(" · ")
        }
}

/** Parses, groups and sorts the formats yt-dlp returns. Pure JVM code. */
object MediaFormats {

    fun parse(root: JSONObject): List<FormatOption> {
        val formats = root.optJSONArray("formats") ?: return emptyList()
        val out = ArrayList<FormatOption>()
        val seen = HashSet<String>()
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val id = f.optString("format_id", "").trim()
            if (id.isEmpty() || !seen.add(id)) continue
            val ext = f.optString("ext", "").trim().lowercase(Locale.US)
            if (ext.isEmpty() || ext == "mhtml" || ext == "storyboard") continue
            val vcodec = f.optString("vcodec", "none")
            val acodec = f.optString("acodec", "none")
            val hasVideo = vcodec.isNotEmpty() && vcodec != "none"
            val hasAudio = acodec.isNotEmpty() && acodec != "none"
            if (!hasVideo && !hasAudio) continue
            val height = f.optInt("height", 0).let { h ->
                if (h > 0) h else parseHeight(f.optString("resolution", ""))
            }
            val abr = f.optInt("abr", 0)
            val tbr = f.optInt("tbr", 0)
            val bitrate = when {
                hasVideo -> if (tbr > 0) tbr else 0
                abr > 0 -> abr
                tbr > 0 -> tbr
                else -> 0
            }
            val size = sizeOf(f)
            val hashes = f.optJSONObject("hashes")
            val sha256 = Checksum.cleanHex(
                f.optString("sha256", "").ifBlank { hashes?.optString("sha256", "") ?: "" },
                64
            )
            val md5 = Checksum.cleanHex(
                f.optString("md5", "").ifBlank { hashes?.optString("md5", "") ?: "" },
                32
            )
            val kind = if (hasVideo) FormatKind.VIDEO else FormatKind.AUDIO
            out.add(
                FormatOption(
                    id = id,
                    kind = kind,
                    ext = ext,
                    height = if (hasVideo) height else 0,
                    bitrateKbps = bitrate,
                    sizeBytes = size,
                    hasVideo = hasVideo,
                    hasAudio = hasAudio,
                    sha256 = sha256,
                    md5 = md5
                )
            )
        }
        return out
    }

    fun video(options: List<FormatOption>): List<FormatOption> =
        options.filter { it.hasVideo }.sortedWith(
            compareByDescending<FormatOption> { it.height }
                .thenByDescending { if (it.hasAudio) 1 else 0 }
                .thenByDescending { it.bitrateKbps }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.id }
        )

    fun audio(options: List<FormatOption>): List<FormatOption> =
        options.filter { it.hasAudio && !it.hasVideo }.sortedWith(
            compareByDescending<FormatOption> { it.bitrateKbps }
                .thenByDescending { it.sizeBytes }
                .thenBy { it.id }
        )

    fun bestVideo(options: List<FormatOption>): FormatOption? = video(options).firstOrNull()

    fun bestAudio(options: List<FormatOption>): FormatOption? = audio(options).firstOrNull()

    fun defaultFor(mode: Mode, options: List<FormatOption>): FormatOption? =
        if (mode == Mode.AUDIO) bestAudio(options) ?: bestVideo(options)
        else bestVideo(options)

    fun parseHeight(resolution: String): Int {
        if (resolution.isBlank()) return 0
        val p = Regex("""(\d{3,4})p""").find(resolution.lowercase(Locale.US))
        if (p != null) return p.groupValues[1].toIntOrNull() ?: 0
        val x = Regex("""\d+x(\d+)""").find(resolution.lowercase(Locale.US))
        return x?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun sizeOf(f: JSONObject): Long {
        val exact = f.optLong("filesize", 0L)
        if (exact > 0L) return exact
        val approx = f.optLong("filesize_approx", 0L)
        return if (approx > 0L) approx else 0L
    }
}
