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
    private val UNSAFE_CHARS = Regex("""[^A-Za-z0-9._-]+""")
    private val MULTI_UNDERSCORE = Regex("""_+""")

    /**
     * Restrict file names: keeps only ASCII letters, digits, dot, underscore and hyphen, and turns
     * every other run of characters (spaces, accents, non-Latin letters) into one underscore.
     * Used when the restrict file names switch is on so the name is accepted everywhere.
     */
    fun restrict(raw: String): String {
        val dot = raw.lastIndexOf('.')
        val hasExt = dot > 0 && raw.length - dot <= 6 && raw.substring(dot + 1).all { it.isLetterOrDigit() }
        val stemRaw = if (hasExt) raw.substring(0, dot) else raw
        val extRaw = if (hasExt) raw.substring(dot + 1) else ""
        var stem = stemRaw.replace(UNSAFE_CHARS, "_").replace(MULTI_UNDERSCORE, "_").trim('_', ' ')
        if (stem.isEmpty()) stem = "suhub"
        val ext = extRaw.replace(UNSAFE_CHARS, "")
        return if (ext.isEmpty()) stem else stem + "." + ext
    }

    /** Removes characters no file system accepts and trims the result to a sane length. */
    fun sanitize(raw: String, restricted: Boolean = false): String {
        var name = raw.replace(ILLEGAL, "_")
        name = name.replace(SPACES, " ").trim().trim('.')
        if (restricted) name = restrict(name)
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

    fun normalize(pattern: String?): String {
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
        index: Int = 1,
        restricted: Boolean = false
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
        return sanitize(filled, restricted)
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

    fun indexLabel(index: Int): String = String.format(Locale.US, "%02d", index.coerceAtLeast(1))

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun substitute(pattern: String, values: Map<String, String>): String {
        var out = pattern
        values.forEach { (key, value) -> out = out.replace(key, value) }
        return out
    }
}
