package com.suhub.app.db

import android.content.Context
import com.suhub.app.Vault
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Seals one sensitive column value at rest. */
interface FieldCrypto {
    fun seal(plain: String): String
    fun open(stored: String): String?
}

/** Uses the Keystore-backed Vault directly, one Keystore round trip per value. */
object VaultFieldCrypto : FieldCrypto {
    override fun seal(plain: String): String = Vault.seal(plain) ?: throw IllegalStateException("Vault is unavailable")
    override fun open(stored: String): String? = Vault.unseal(stored)
}

/**
 * A random AES-256-GCM data key kept in SharedPreferences wrapped by the Vault, so sealing
 * many small columns costs one Keystore unwrap instead of one round trip per column.
 */
class EnvelopeCrypto(context: Context) : FieldCrypto {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val key: SecretKey by lazy { loadOrCreateKey() }

    private fun loadOrCreateKey(): SecretKey {
        val stored = prefs.getString(KEY_DATA, null)
        if (!stored.isNullOrEmpty()) {
            // Never replace a stored key that cannot be opened: rotating it would make every
            // sealed row unreadable. Fail until the keystore opens it again.
            val opened = Vault.unseal(stored) ?: throw IllegalStateException("Field key is unreadable")
            val raw = try {
                Base64.getDecoder().decode(opened)
            } catch (_: Throwable) {
                ByteArray(0)
            }
            if (raw.size != 32) throw IllegalStateException("Field key is invalid")
            return SecretKeySpec(raw, "AES")
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val wrapped = Vault.seal(encoded) ?: throw IllegalStateException("Vault is unavailable")
        try {
            prefs.edit().putString(KEY_DATA, wrapped).apply()
        } catch (_: Throwable) {
        }
        return SecretKeySpec(bytes, "AES")
    }

    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return MAGIC + Base64.getEncoder().encodeToString(combined)
    }

    override fun open(stored: String): String? {
        if (!stored.startsWith(MAGIC)) return stored
        return try {
            val raw = Base64.getDecoder().decode(stored.removePrefix(MAGIC))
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

    companion object {
        const val MAGIC = "SHF1:"
        private const val PREFS = "suhub_fields"
        private const val KEY_DATA = "vault_key"
        private const val IV_LEN = 12
        private const val TAG_BITS = 128
    }
}

/** The crypto the column mappers use; swapped for tests. */
object FieldCryptoHolder {
    @Volatile
    var crypto: FieldCrypto = VaultFieldCrypto

    @Synchronized
    fun init(context: Context) {
        if (crypto === VaultFieldCrypto) {
            crypto = EnvelopeCrypto(context.applicationContext)
        }
    }
}

fun sealField(value: String): String {
    if (value.isEmpty()) return value
    return FieldCryptoHolder.crypto.seal(value)
}

fun openField(value: String): String {
    if (value.isEmpty()) return value
    return FieldCryptoHolder.crypto.open(value) ?: ""
}
