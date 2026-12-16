package com.suhub.app.db

import java.util.Base64

/** A reversible stand-in for the Vault so column sealing can be tested on the JVM. */
object FakeCrypto : FieldCrypto {
    private const val PREFIX = "F1:"

    override fun seal(plain: String): String =
        PREFIX + Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))

    override fun open(stored: String): String? {
        if (!stored.startsWith(PREFIX)) return stored
        return try {
            String(Base64.getDecoder().decode(stored.removePrefix(PREFIX)), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    fun sealed(value: String): Boolean = value.startsWith(PREFIX)
}
