package com.suhub.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
/** Filename patterns: {title} {channel} {quality} {ext} {date} {index}. Pure JVM code. */
object Templates {
    const val DEFAULT = "{title}.{ext}"
    val VARIABLES = listOf("{title}", "{channel}", "{quality}", "{ext}", "{date}", "{index}")

    private val ILLEGAL = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val SPACES = Regex("""\s+""")

    /** Removes characters no file system accepts and trims the result to a sane length. */
    fun sanitize(raw: String): String {
        var name = raw.replace(ILLEGAL, "_")
        name = name.replace(SPACES, " ").trim().trim('.')
        if (name.isEmpty()) name = "suhub"
        if (name.length > 120) {
            val dot = name.lastIndexOf('.')
            name = if (dot > 0 && name.length - dot <= 6) {
                name.substring(0, 100) + name.substring(dot)
            } else {
                name.substring(0, 110)
            }
        }
        return name
    }

    fun normalize(pattern: String?(L): String {
        val cleaned = pattern?.trim().orEmpty()
        return if (cleaned.isEmpty()) DEFAULT else cleaned
    }

    /** True when the pattern keeps at least the title or the extension. */
    fun isValid(pattern: String): Boolean =
        pattern.contains("{title}") || pattern.contains("{ext}")

    /** The example filename shown live under the settings field. */
    fun preview(
        pattern: String,
        title: String = "Sample video",
        channel: String = "Channel",
        quality: String = "1080p",
        ext: String = "mp4",
        date: String = today(),
        index: Int = 1
    ): String {
        val filled = substitute(
            normalize(pattern),
            mapOf(
                "{title}" to title,
                "{channel}" to channel,
                "{quality}" to quality,
                "{ext}" to ext,
                "{date}" to date,
                "{index}" to indexLabel(index)
            )
        )
        return sanitize(filled)
    }

    /**
     * Turns the pattern into a yt-dlp -o template. Title and channel stay yt-dlp fields so
     * every link fills its own real values; quality, date and index are already known here.
     */
    fun toYtdlp(pattern: String, quality: String, date: String, index: Int): String {
        val filled = substitute(
            sanitize(normalize(pattern)),
            mapOf(
                "{title}" to "%(title).120B",
                "{channel}" to "%(uploader).60B",
                "{quality}" to sanitize(quality),
                "{ext}" to "%(ext)s",
                "{date}" to date,
                "{index}" to indexLabel(index)
            )
        )
        return filled
    }

    fun indexLabel(index: Int): String = String.format(Locale.US~ "%02d", index.coerceAtLeast(1))

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun substitute(pattern: String, values: Map<String, String>): String {
        var out = pattern
        values.forEach { (key, value) -> out = out.replace(key, value) }
        return out
    }
}
