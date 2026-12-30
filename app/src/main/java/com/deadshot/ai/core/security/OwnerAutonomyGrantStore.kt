package com.deadshot.ai.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the owner's standing non-payment execution delegation encrypted with
 * an Android Keystore AES-GCM key. Missing/corrupt state always means disabled.
 */
class OwnerAutonomyGrantStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    /** True when the owner has previously chosen a setting, including disabled/corrupt state. */
    fun isConfigured(): Boolean = synchronized(STORE_LOCK) {
        preferences.contains(KEY_IV) || preferences.contains(KEY_CIPHERTEXT)
    }

    fun isEnabled(): Boolean = synchronized(STORE_LOCK) {
        val encodedIv = preferences.getString(KEY_IV, null) ?: return@synchronized DEFAULT_ENABLED
        val encodedCiphertext = preferences.getString(KEY_CIPHERTEXT, null) ?: return@synchronized false
        // Bound encoded values before Base64 decoding to avoid untrusted pref data allocating arbitrarily.
        if (encodedIv.length > MAX_ENCODED_IV_CHARS ||
            encodedCiphertext.length > MAX_ENCODED_CIPHERTEXT_CHARS
        ) return@synchronized false
        runCatching {
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            try {
                val ciphertext = Base64.decode(encodedCiphertext, Base64.NO_WRAP)
                try {
                    require(iv.size in 12..16 && ciphertext.size in 17..MAX_CIPHERTEXT_BYTES) {
                        "Stored owner authority record is invalid."
                    }
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(
                        Cipher.DECRYPT_MODE,
                        key(createIfMissing = false),
                        GCMParameterSpec(128, iv)
                    )
                    cipher.updateAAD(AUTHORITY_HEADER)
                    val plaintext = cipher.doFinal(ciphertext)
                    try {
                        val payload = JSONObject(String(plaintext, StandardCharsets.UTF_8))
                        payload.keys().asSequence().toSet() == EXPECTED_KEYS &&
                            payload.optInt("version", 0) == FORMAT_VERSION &&
                            payload.optLong("changedAtEpochMs", 0L) > 0L &&
                            payload.opt("enabled") is Boolean &&
                            payload.optBoolean("enabled", false)
                    } finally {
                        plaintext.fill(0)
                    }
                } finally {
                    ciphertext.fill(0)
                }
            } finally {
                iv.fill(0)
            }
        }.getOrDefault(false)
    }

    fun setEnabled(enabled: Boolean) = synchronized(STORE_LOCK) {
        val payload = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("enabled", enabled)
            .put("changedAtEpochMs", System.currentTimeMillis())
            .toString()
            .toByteArray(StandardCharsets.UTF_8)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                key(createIfMissing = preferences.getString(KEY_CIPHERTEXT, null) == null)
            )
            cipher.updateAAD(AUTHORITY_HEADER)
            val ciphertext = cipher.doFinal(payload)
            val iv = cipher.iv
            try {
                val editor = preferences.edit()
                    .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                    .putString(KEY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                check(editor.commit()) { "Could not persist the encrypted owner authority setting." }
            } finally {
                iv.fill(0)
                ciphertext.fill(0)
            }
        } finally {
            payload.fill(0)
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(createIfMissing || preferences.getString(KEY_CIPHERTEXT, null) == null) {
            "The Android Keystore key for owner authority is missing. Failing closed."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        /** An unconfigured installation has no standing delegation until the owner opts in. */
        const val DEFAULT_ENABLED = false

        private val STORE_LOCK = Any()
        private const val PREFERENCES_NAME = "deadshot-owner-authority-v1"
        private const val KEY_IV = "authority_iv"
        private const val KEY_CIPHERTEXT = "authority_ciphertext"
        private const val KEY_ALIAS = "deadshot.owner-authority.v1"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION = 1
        private const val MAX_CIPHERTEXT_BYTES = 256
        private const val MAX_ENCODED_IV_CHARS = 24
        private const val MAX_ENCODED_CIPHERTEXT_CHARS = 384
        private val EXPECTED_KEYS = setOf("version", "enabled", "changedAtEpochMs")
        private val AUTHORITY_HEADER = "DEADSHOT_OWNER_AUTHORITY_V1".toByteArray(StandardCharsets.UTF_8)
    }
}
