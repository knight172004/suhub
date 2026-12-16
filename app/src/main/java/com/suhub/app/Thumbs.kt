package com.suhub.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/** Thumbnail loader with a small disk cache under cacheDir. */
object Thumbs {
    private const val MAX_BYTES = 6 * 1024 * 1024

    fun load(context: Context, url: String): Bitmap? {
        val key = hash(url)
        val dir = File(context.cacheDir, "thumbs")
        val file = File(dir, key)
        if (file.isFile) decode(file)?.let { return it }
        var conn: HttpURLConnection? = null
        return try {
            val opened = URL(url).openConnection() as HttpURLConnection
            conn = opened
            opened.connectTimeout = 10_000
            opened.readTimeout = 15_000
            opened.requestMethod = "GET"
            opened.setRequestProperty("User-Agent", PreviewReader.USER_AGENT)
            if (opened.responseCode !in 200..299) return null
            if (opened.contentLengthLong > MAX_BYTES) return null
            val bytes = opened.inputStream.use { it.readBytes() }
            if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            try {
                dir.mkdirs()
                file.writeBytes(bytes)
            } catch (_: Throwable) {
            }
            bitmap
        } catch (_: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun decode(file: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 720) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: Throwable) {
        null
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray())
        val sb = StringBuilder()
        digest.forEach { sb.append(String.format(Locale.US, "%02x", it)) }
        return sb.toString()
    }
}
