package com.example.ai.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialStorage {
    fun putString(key: String, value: String)
    fun getString(key: String): String?
    fun remove(key: String)
}

interface KeyCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(encoded: String): String?
}

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher.
 */
class AndroidKeystoreCipher(
    private val keyAlias: String = "neurosphere_ai_vault_key"
) : KeyCipher {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    override fun decrypt(encoded: String): String? {
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

class SharedPrefsCredentialStorage(
    context: Context,
    prefsName: String = "neurosphere_secure_vault"
) : CredentialStorage {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).commit()
    }

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun remove(key: String) {
        prefs.edit().remove(key).commit()
    }
}

/**
 * Stores user-entered AI provider keys encrypted via Android Keystore.
 * Never logs secrets, never exports credentials in scene files, and provides secret redaction.
 */
class SecureCredentialVault(
    private val storage: CredentialStorage,
    private val cipher: KeyCipher
) {
    companion object {
        private const val KEY_PREFIX = "provider_key_"
        private val SECRET_PATTERNS = listOf(
            Regex("AIza[0-9A-Za-z_-]{20,}"),
            Regex("sk-[A-Za-z0-9_-]{16,}"),
            Regex("gsk_[A-Za-z0-9_-]{16,}"),
            Regex("hf_[A-Za-z0-9]{16,}"),
            Regex("(?i)(bearer\\s+)[A-Za-z0-9._-]{12,}")
        )

        fun create(context: Context): SecureCredentialVault {
            return SecureCredentialVault(
                storage = SharedPrefsCredentialStorage(context),
                cipher = AndroidKeystoreCipher()
            )
        }

        fun redactSecrets(input: String): String {
            var sanitized = input
            for (pattern in SECRET_PATTERNS) {
                sanitized = pattern.replace(sanitized) { match ->
                    if (match.groupValues.size > 1 && match.groupValues[1].isNotEmpty()) {
                        "${match.groupValues[1]}[REDACTED]"
                    } else {
                        "[REDACTED_KEY]"
                    }
                }
            }
            return sanitized
        }

        fun maskKeyPreview(apiKey: String?): String {
            val trimmed = apiKey?.trim().orEmpty()
            if (trimmed.isEmpty()) return "Not set"
            if (trimmed.length <= 8) return "••••••••"
            return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
        }
    }

    fun storeApiKey(providerId: String, apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            deleteApiKey(providerId)
            return
        }
        val encrypted = cipher.encrypt(trimmed)
        storage.putString("$KEY_PREFIX$providerId", encrypted)
    }

    fun getApiKey(providerId: String): String? {
        val encoded = storage.getString("$KEY_PREFIX$providerId") ?: return null
        return cipher.decrypt(encoded)
    }

    fun hasApiKey(providerId: String): Boolean {
        return !storage.getString("$KEY_PREFIX$providerId").isNullOrEmpty()
    }

    fun deleteApiKey(providerId: String) {
        storage.remove("$KEY_PREFIX$providerId")
    }
}
