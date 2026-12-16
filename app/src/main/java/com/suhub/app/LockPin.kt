package com.suhub.app

import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** PIN hashing for the app lock: salted PBKDF2, pure JVM so it can be tested. */
object LockPin {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8
    private const val ITERATIONS = 12000
    private const val KEY_BITS = 256

    fun validPin(pin: String): Boolean =
        pin.length in MIN_LENGTH..MAX_LENGTH && pin.all { it.isDigit() }

    fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return hex(bytes)
    }

    fun hash(pin: String, saltHex: String): String {
        val salt = unhex(saltHex)
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            hex(factory.generateSecret(spec).encoded)
        } catch (_: Throwable) {
            val fallback = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            hex(fallback.generateSecret(spec).encoded)
        } finally {
            spec.clearPassword()
        }
    }

    fun verify(pin: String, saltHex: String, expectedHex: String): Boolean {
        if (saltHex.isEmpty() || expectedHex.isEmpty()) return false
        if (!validPin(pin)) return false
        val actual = try {
            hash(pin, saltHex)
        } catch (_: Throwable) {
            return false
        }
        return constantTimeEquals(actual, expectedHex.lowercase(Locale.US))
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private fun hex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) out.append(String.format(Locale.US, "%02x", b.toInt() and 0xff))
        return out.toString()
    }

    private fun unhex(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            out[i] = (((if (hi < 0) 0 else hi) shl 4) or (if (lo < 0) 0 else lo)).toByte()
        }
        return out
    }
}
