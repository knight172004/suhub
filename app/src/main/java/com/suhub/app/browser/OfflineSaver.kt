package com.suhub.app.browser

import android.content.Context
import android.util.Base64
import android.webkit.CookieManager
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Downloads the page's images and inlines them into the saved HTML as data URIs. */
object OfflineSaver {
    private const val MAX_IMAGE_BYTES = 4_000_000
    private const val MAX_IMAGES = 60
    private const val PIXEL =
        "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"

    fun inlineImages(
        context: Context,
        baseUrl: String,
        html: String,
        images: List<String>,
        userAgent: String
    ): String {
        if (html.isBlank()) return html
        var out = html
        val count = minOf(images.size, MAX_IMAGES)
        for (i in 0 until count) {
            val url = images[i]
            val data = if (BrowserUrl.isHttp(url)) fetch(context, url, baseUrl, userAgent) else null
            out = out.replace("suhub-img-$i", data ?: PIXEL)
        }
        return out
    }

    private fun fetch(context: Context, url: String, baseUrl: String, userAgent: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                userAgent.ifBlank { UserAgentChoice.DESKTOP }
            )
            if (baseUrl.isNotBlank()) conn.setRequestProperty("Referer", baseUrl)
            if (!url.startsWith("data:")) {
                val cookie = try { CookieManager.getInstance().getCookie(url) } catch (_: Throwable) { null }
                if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
            }
            if (conn.responseCode !in 200..299) return null
            val type = conn.contentType?.substringBefore(';')?.trim()?.lowercase()
            val mime = if (type != null && type.startsWith("image/")) type else guessMime(url)
            val bytes = readLimited(conn) ?: return null
            if (bytes.isEmpty()) return null
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mime;base64,$encoded"
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun readLimited(conn: HttpURLConnection): ByteArray? {
        val input = conn.inputStream ?: return null
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_IMAGE_BYTES) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun guessMime(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".png") -> "image/png"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".gif") -> "image/gif"
            path.endsWith(".svg") -> "image/svg+xml"
            else -> "image/jpeg"
        }
    }
}
