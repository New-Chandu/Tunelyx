package com.chandyou.tunelyx.discord

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the user's Discord Gateway token exclusively inside hardware/OS-backed AES-256-GCM
 * encryption via [AndroidKeyStore], isolated in its own non-backed-up SharedPreferences vault.
 */
class DiscordSecureStore(context: Context) {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "tunelyx_discord_rpc_aes_key"
        private const val VAULT_PREFS_NAME = "tunelyx_discord_vault"
        private const val KEY_CIPHERTEXT = "enc_token_v1"
        private const val KEY_IV = "enc_iv_v1"
        private const val GCM_TAG_BITS = 128

        fun isValidTokenFormat(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.length < 24 || trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) {
                return false
            }
            // Standard Discord tokens contain dot-delimited base64 sections or mfa prefix
            return trimmed.count { it == '.' } >= 2 || trimmed.startsWith("mfa.")
        }
    }

    private val vaultPrefs = context.applicationContext.getSharedPreferences(VAULT_PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun saveToken(rawToken: String): Boolean {
        val clean = rawToken.trim()
        if (!isValidTokenFormat(clean)) return false
        return try {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val encrypted = cipher.doFinal(clean.toByteArray(StandardCharsets.UTF_8))
            val iv = cipher.iv
            vaultPrefs.edit()
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun loadToken(): String? {
        val encB64 = vaultPrefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val ivB64 = vaultPrefs.getString(KEY_IV, null) ?: return null
        return try {
            val secretKey = getExistingSecretKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP))
            val token = String(plainBytes, StandardCharsets.UTF_8).trim()
            plainBytes.fill(0)
            token.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun hasToken(): Boolean = !vaultPrefs.getString(KEY_CIPHERTEXT, null).isNullOrBlank()

    @Synchronized
    fun clearToken() {
        vaultPrefs.edit().clear().commit()
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Exception) {
            // Safe cleanup even if keystore entry wasn't initialized
        }
    }

    private fun getExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
