package com.suhub.app

import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/** A hash the source itself published for the exact file being downloaded. */
data class SourceHash(val algo: String, val hex: String)

/**
 * Checksum checks that only run when the source gave a hash for the exact bytes: the format
 * metadata yt-dlp reports, and the digest headers of a direct HTTP download. Everything else
 * shows nothing on the row.
 */
object Checksum {
    const val SHA256 = "sha256"
    const val MD5 = "md5"
    const val RESULT_OK = "ok"
    const val MISMATCH = "Checksum mismatch"

    fun newDigest(algo: String): MessageDigest? = try {
        MessageDigest.getInstance(if (algo == SHA256) "SHA-256" else "MD5")
    } catch (_: Throwable) {
        null
    }

    fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            out.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
        }
        return out.toString()
    }

    /** Lowercase hex of exactly [length] characters, or empty when the value does not qualify. */
    fun cleanHex(value: String?, length: Int): String {
        val v = value?.trim()?.lowercase(Locale.US) ?: return ""
        if (v.length != length) return ""
        return if (v.all { it in "0123456789abcdef" }) v else ""
    }

    /** The hash on a yt-dlp format object, sha256 first then md5. */
    fun formatHash(sha256: String?, md5: String?): SourceHash? {
        val s = cleanHex(sha256, 64)
        if (s.isNotEmpty()) return SourceHash(SHA256, s)
        val m = cleanHex(md5, 32)
        if (m.isNotEmpty()) return SourceHash(MD5, m)
        return null
    }

    fun encode(hash: SourceHash): String = hash.algo + ":" + hash.hex

    fun decode(value: String?): SourceHash? {
        val raw = value?.trim().orEmpty()
        val at = raw.indexOf(':')
        if (at <= 0) return null
        val algo = raw.substring(0, at).lowercase(Locale.US)
        return when (algo) {
            SHA256 -> {
                val h = cleanHex(raw.substring(at + 1), 64)
                if (h.isEmpty()) null else SourceHash(SHA256, h)
            }
            MD5 -> {
                val h = cleanHex(raw.substring(at + 1), 32)
                if (h.isEmpty()) null else SourceHash(MD5, h)
            }
            else -> null
        }
    }

    fun matches(hash: SourceHash, actualHex: String): Boolean =
        hash.hex.equals(actualHex.trim(), ignoreCase = true)

    /** Content-MD5 on HTTP: base64 of the 16 byte MD5. */
    fun fromContentMd5(value: String?): SourceHash? {
        val bytes = decodeBase64(value) ?: return null
        if (bytes.size != 16) return null
        return SourceHash(MD5, hex(bytes))
    }

    /** Digest (RFC 3230), Repr-Digest (RFC 9530) and x-goog-hash: name=base64 pairs. */
    fun fromDigestHeader(value: String?): SourceHash? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        for (part in raw.split(',')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val name = part.substring(0, eq).trim().lowercase(Locale.US)
            var encoded = part.substring(eq + 1).trim()
            if (encoded.length >= 2 && encoded.startsWith(":") && encoded.endsWith(":")) {
                encoded = encoded.substring(1, encoded.length - 1)
            }
            val algo = when (name) {
                "sha-256", "sha256" -> SHA256
                "md5" -> MD5
                else -> continue
            }
            val bytes = decodeBase64(encoded) ?: continue
            val size = if (algo == SHA256) 32 else 16
            if (bytes.size == size) return SourceHash(algo, hex(bytes))
        }
        return null
    }

    /** The first usable hash among the digest headers of a direct download. */
    fun fromHeaders(contentMd5: String?, reprDigest: String?, digest: String?, googHash: String?): SourceHash? =
        fromContentMd5(contentMd5)
            ?: fromDigestHeader(reprDigest)
            ?: fromDigestHeader(digest)
            ?: fromDigestHeader(googHash)

    fun fileHex(file: File, algo: String): String? {
        return try {
            val digest = newDigest(algo) ?: return null
            file.inputStream().use { input ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            hex(digest.digest())
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeBase64(value: String?): ByteArray? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return try {
            Base64.getDecoder().decode(raw)
        } catch (_: Throwable) {
            null
        }
    }
}
