package com.deadshot.ai.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-GCM vault; AES-256 key material is generated and retained by Android Keystore.
 * If an existing vault loses its Keystore key, decryption fails closed instead of silently
 * generating a replacement key and making the original ciphertext unrecoverable.
 */
class ApiKeyVault(context: Context) {
    private val file = File(context.applicationContext.filesDir, "secure/provider-keys.v1")
    private val alias = "deadshot.provider-vault.v1"

    suspend fun put(providerId: String, apiKey: String) = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            validateId(providerId)
            val value = apiKey.trim()
            require(value.length in 8..8192) { "API key length is invalid." }
            val values = readValues()
            require(values.has(providerId) || values.length() < MAX_PROVIDER_KEYS) {
                "Provider vault has reached the configured credential limit."
            }
            values.put(providerId, value)
            writeValues(values)
        }
    }

    suspend fun remove(providerId: String) = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            validateId(providerId)
            val values = readValues()
            values.remove(providerId)
            writeValues(values)
        }
    }

    suspend fun listProviderIds(): Set<String> = withContext(Dispatchers.IO) {
        fileMutex.withLock { readValues().keys().asSequence().toSet() }
    }

    /** Only provider adapters should call this method; never log the returned secret. */
    suspend fun getForAdapter(providerId: String): String? = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            validateId(providerId)
            readValues().optString(providerId).takeIf { it.isNotBlank() }
        }
    }

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{0,63}"))) { "Invalid provider ID." }
    }

    private fun readValues(): JSONObject {
        if (!file.exists()) return JSONObject()
        require(file.length() in MIN_VAULT_BYTES.toLong()..MAX_VAULT_BYTES.toLong()) {
            "Encrypted provider vault size is invalid."
        }
        val bytes = file.readBytes()
        return try {
            require(bytes.size in MIN_VAULT_BYTES..MAX_VAULT_BYTES && bytes[0].toInt() == FORMAT_VERSION) {
                "Encrypted provider vault has an unsupported format."
            }
            val buffer = ByteBuffer.wrap(bytes)
            buffer.get()
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted provider vault is invalid."
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key(createIfMissing = false), GCMParameterSpec(128, iv))
                val plaintext = cipher.doFinal(ciphertext)
                try {
                    val values = JSONObject(String(plaintext, Charsets.UTF_8))
                    require(values.length() <= MAX_PROVIDER_KEYS) {
                        "Provider vault contains too many credentials."
                    }
                    val ids = values.keys()
                    while (ids.hasNext()) {
                        val id = ids.next()
                        validateId(id)
                        val secret = values.optString(id)
                        require(secret.length in 8..MAX_API_KEY_CHARS) {
                            "Provider vault contains an invalid credential value."
                        }
                    }
                    values
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun writeValues(values: JSONObject) {
        require(values.length() <= MAX_PROVIDER_KEYS) {
            "Provider vault has reached the configured credential limit."
        }
        val plaintext = values.toString().toByteArray(Charsets.UTF_8)
        var temporary: File? = null
        try {
            require(plaintext.size <= MAX_VAULT_BYTES - 64) {
                "Provider vault data exceeds the encrypted storage limit."
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
            val ciphertext = cipher.doFinal(plaintext)
            try {
                val encoded = ByteBuffer.allocate(2 + cipher.iv.size + ciphertext.size)
                    .put(FORMAT_VERSION.toByte()).put(cipher.iv.size.toByte()).put(cipher.iv).put(ciphertext).array()
                try {
                    require(encoded.size <= MAX_VAULT_BYTES) {
                        "Encrypted provider vault exceeds the storage limit."
                    }
                    val parent = file.parentFile ?: error("Vault directory is unavailable.")
                    if (!parent.exists() && !parent.mkdirs()) error("Vault directory could not be created.")
                    val temp = File.createTempFile("." + file.name + ".", ".tmp", parent)
                    temporary = temp
                    FileOutputStream(temp).use {
                        it.write(encoded)
                        it.fd.sync()
                    }
                    Os.rename(temp.absolutePath, file.absolutePath)
                } finally {
                    encoded.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            plaintext.fill(0)
            temporary?.let { if (it.exists()) it.delete() }
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for the existing provider vault is missing. Refusing to replace it."
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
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
        private val fileMutex = Mutex()
        private const val FORMAT_VERSION = 1
        private const val MIN_VAULT_BYTES = 30
        private const val MAX_VAULT_BYTES = 1024 * 1024
        private const val MAX_PROVIDER_KEYS = 64
        private const val MAX_API_KEY_CHARS = 8_192
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
