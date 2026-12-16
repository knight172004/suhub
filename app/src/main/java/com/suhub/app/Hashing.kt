package com.suhub.app

import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/** MD5 and SHA-256 for arbitrary files and buffers; pure JVM so it can be tested. */
object Hashing {
    fun md5(bytes: ByteArray): String = hex(digest("MD5").digest(bytes))
    fun sha256(bytes: ByteArray): String = hex(digest("SHA-256").digest(bytes))

    data class Both(val md5: String, val sha256: String)

    fun both(bytes: ByteArray): Both = Both(md5(bytes), sha256(bytes))

    fun both(input: InputStream, totalBytes: Long = -1L, onProgress: (Float) -> Unit = {}): Both {
        val md = digest("MD5")
        val sha = digest("SHA-256")
        val buf = ByteArray(128 * 1024)
        var readTotal = 0L
        var lastReport = 0L
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            md.update(buf, 0, n)
            sha.update(buf, 0, n)
            readTotal += n
            if (totalBytes > 0L && readTotal - lastReport >= 512 * 1024) {
                lastReport = readTotal
                onProgress((readTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
            }
        }
        onProgress(1f)
        return Both(hex(md.digest()), hex(sha.digest()))
    }

    fun file(file: File, onProgress: (Float) -> Unit = {}): Both? = try {
        file.inputStream().use { both(it, file.length(), onProgress) }
    } catch (_: Throwable) {
        null
    }

    private fun digest(algo: String): MessageDigest = MessageDigest.getInstance(algo)

    fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) out.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
        return out.toString()
    }
}
