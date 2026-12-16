package com.suhub.app.browser

import org.json.JSONObject
import java.util.Locale

data class ReaderPage(
    val title: String,
    val paragraphs: List<String>,
    val images: List<String>
)

/** Turns the page HTML the reader script grabbed into a clean title, paragraphs and image URLs. */
object ReaderExtract {
    private val REMOVED_TAGS = listOf(
        "script", "style", "noscript", "svg", "nav", "header", "footer",
        "aside", "form", "iframe", "button", "select", "textarea"
    )
    private val TITLE_TAG = Regex("(?is)<title[^>]*>(.*?)</title>")
    private val H1_TAG = Regex("(?is)<h1[^>]*>(.*?)</h1>")
    private val P_TAG = Regex("(?is)<p[^>]*>(.*?)</p>")
    private val IMG_TAG = Regex("(?is)<img\\b[^>]*?src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>")
    private val TAGS = Regex("(?is)<[^>]+>")
    private val SPACES = Regex("\\s+")
    private val NUM_ENTITY = Regex("&#(x?[0-9a-fA-F]+);")

    fun parsePayload(json: String): ReaderPage {
        return try {
            val o = JSONObject(json)
            extract(
                title = o.optString("title", ""),
                html = o.optString("html", ""),
                baseUrl = o.optString("base", "")
            )
        } catch (_: Throwable) {
            ReaderPage("", emptyList(), emptyList())
        }
    }

    fun extract(title: String, html: String, baseUrl: String): ReaderPage {
        if (html.isBlank()) return ReaderPage(cleanText(title), emptyList(), emptyList())
        var body = html
        REMOVED_TAGS.forEach { tag ->
            body = body.replace(Regex("(?is)<$tag\\b[^>]*>.*?</$tag>"), " ")
            body = body.replace(Regex("(?is)<$tag\\b[^>]*/>"), " ")
        }

        val heading = cleanText(title)
        val titleTag = TITLE_TAG.find(html)?.groupValues?.getOrNull(1)?.let { cleanText(stripTags(it)) }.orEmpty()
        val h1 = H1_TAG.find(body)?.groupValues?.getOrNull(1)?.let { cleanText(stripTags(it)) }.orEmpty()
        val finalTitle = heading.ifBlank { titleTag }.ifBlank { h1 }

        val images = LinkedHashSet<String>()
        IMG_TAG.findAll(html).forEach { match ->
            val resolved = resolveUrl(baseUrl, match.groupValues[1])
            if (resolved.startsWith("http://") || resolved.startsWith("https://")) {
                if (images.size < 8) images.add(resolved)
            }
        }

        val paragraphs = ArrayList<String>()
        P_TAG.findAll(body).forEach { match ->
            val text = cleanText(stripTags(match.groupValues[1]))
            if (text.length >= 2 && paragraphs.size < 300) paragraphs.add(text)
        }
        if (paragraphs.isEmpty()) {
            val plain = cleanText(stripTags(body))
            if (plain.isNotEmpty()) {
                plain.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(300).forEach { paragraphs.add(it) }
            }
        }
        return ReaderPage(finalTitle, paragraphs, images.toList())
    }

    private fun stripTags(html: String): String = TAGS.replace(html, " ")

    private fun cleanText(raw: String): String {
        val decoded = decodeEntities(raw)
        val collapsed = SPACES.replace(decoded, " ").trim()
        return if (collapsed.length > 60000) collapsed.substring(0, 60000) else collapsed
    }

    private fun decodeEntities(text: String): String {
        var out = NUM_ENTITY.replace(text) { match ->
            val value = match.groupValues[1]
            val code = try {
                if (value.startsWith("x", ignoreCase = true)) value.substring(1).toInt(16) else value.toInt()
            } catch (_: Throwable) {
                -1
            }
            if (code > 0 && code <= 0x10FFFF) String(Character.toChars(code)) else match.value
        }
        out = out
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        return out
    }

    fun resolveUrl(baseUrl: String, raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val lower = s.lowercase(Locale.US)
        if (lower.startsWith("data:") || lower.startsWith("javascript:") || lower.startsWith("blob:")) return ""
        if (lower.startsWith("http://") || lower.startsWith("https://")) return s
        if (!BrowserUrl.isHttp(baseUrl)) return ""
        if (s.startsWith("//")) {
            val scheme = if (baseUrl.lowercase(Locale.US).startsWith("http://")) "http:" else "https:"
            return scheme + s
        }
        val schemeEnd = baseUrl.indexOf("://")
        if (schemeEnd < 0) return ""
        val after = baseUrl.substring(schemeEnd + 3)
        val slash = after.indexOf('/')
        val hostPart = if (slash < 0) after else after.substring(0, slash)
        val origin = baseUrl.substring(0, schemeEnd + 3 + hostPart.length)
        if (s.startsWith("/")) return origin + s
        val noHash = baseUrl.substringBefore('#').substringBefore('?')
        val dirEnd = noHash.lastIndexOf('/')
        val schemeAndHostEnd = origin.length
        val dir = if (dirEnd >= schemeAndHostEnd) noHash.substring(0, dirEnd + 1) else origin + "/"
        return dir + s
    }
}
