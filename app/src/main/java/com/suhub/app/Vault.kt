package com.suhub.app

import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/**
 * At-rest encryption for sensitive app files with one AES-256-GCM key held by the Android
 * Keystore. Stored values carry a [MAGIC] prefix; a plain value without it is read as it is so
 * older files keep opening and are sealed on their next save.
 */
object Vault {
    const val MAGIC = "SHV1:"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "suhub_vault_key"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    @Volatile
    private var cached: SecretKey? = null

    @Synchronized
    private fun secretKey(): SecretKey? {
        cached?.let { return it }
        return try {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            val existing = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            val created = existing ?: run {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                generator.init(
                    KeyGenParameterSpec.Builder(
                        ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                )
                generator.generateKey()
            }
            cached = created
            created
        } catch (_: Throwable) {
            null
        }
    }

    fun isEncrypted(stored: String): Boolean = stored.startsWith(MAGIC)

    /** Seals a string into "SHV1:" + base64(iv + ciphertext), or null when the keystore fails. */
    fun seal(plain: String): String? {
        return try {
            val key = secretKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            MAGIC + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Throwable) {
            null
        }
    }

    /** Opens a sealed string, or null when it is not sealed or cannot be opened. */
    fun open(sealed: String): String? {
        if (!isEncrypted(sealed)) return null
        return try {
            val key = secretKey() ?: return null
            val raw = Base64.decode(sealed.removePrefix(MAGIC), Base64.NO_WRAP)
            if (raw.size <= IV_LEN) return null
            val iv = raw.copyOfRange(0, IV_LEN)
            val encrypted = raw.copyOfRange(IV_LEN, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    /** Plain or sealed stored text back to the original; null only when sealed data fails to open. */
    fun unseal(stored: String): String? = if (isEncrypted(stored)) open(stored) else stored

    fun readText(file: File): String? {
        if (!file.isFile) return null
        return try {
            unseal(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    /** Writes sealed text only; fails instead of silently storing private data in plaintext. */
    fun writeText(file: File, text: String) {
        val sealed = seal(text) ?: throw java.io.IOException("Vault is unavailable")
        file.writeText(sealed, Charsets.UTF_8)
    }
}
