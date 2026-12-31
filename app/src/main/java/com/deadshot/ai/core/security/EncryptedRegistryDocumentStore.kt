package com.deadshot.ai.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted, versioned JSON-array persistence for non-secret dynamic Skill/Agent manifests.
 * AtomicFile prevents partial document replacement. A corrupt document or lost Keystore key
 * throws an error and is never silently interpreted as an empty registry.
 */
class EncryptedRegistryDocumentStore(
    context: Context,
    fileName: String,
    private val keyAlias: String
) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.noBackupFilesDir, "dynamic-registry").apply {
        check(isDirectory || mkdirs()) { "Cannot create private dynamic-registry directory." }
    }
    private val atomicFile = AtomicFile(File(directory, fileName))

    init {
        require(fileName.matches(Regex("[a-z0-9._-]{1,80}\\.json.enc"))) {
            "Invalid encrypted registry file name."
        }
        require(keyAlias.matches(Regex("[A-Za-z0-9._-]{8,120}"))) {
            "Invalid Android Keystore alias."
        }
    }

    @Synchronized
    fun read(): JSONArray {
        val baseFile = atomicFile.baseFile
        if (!hasStoredDocument()) return JSONArray()
        return try {
            val envelope = JSONObject(String(atomicFile.readFully(), StandardCharsets.UTF_8))
            require(envelope.getInt("version") == FORMAT_VERSION) {
                "Encrypted registry envelope has an unsupported version."
            }
            val iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)
            val ciphertext = Base64.decode(envelope.getString("ciphertext"), Base64.NO_WRAP)
            require(iv.size == GCM_IV_BYTES && ciphertext.size >= GCM_TAG_BYTES) {
                "Encrypted registry envelope has invalid lengths."
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getKey(createIfMissing = false), GCMParameterSpec(GCM_TAG_BITS, iv))
            val cleartext = cipher.doFinal(ciphertext)
            JSONArray(String(cleartext, StandardCharsets.UTF_8))
        } catch (failure: Exception) {
            throw IllegalStateException(
                "Dynamic registry could not be decrypted or parsed. No registry data was replaced.",
                failure
            )
        }
    }

    @Synchronized
    fun write(document: JSONArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Android Keystore requires randomized encryption to generate the GCM IV itself.
        // Supplying an IV here is rejected by Keystore and risks IV reuse if mishandled.
        cipher.init(Cipher.ENCRYPT_MODE, getKey(createIfMissing = !hasStoredDocument()))
        val iv = requireNotNull(cipher.iv) { "Android Keystore did not generate a GCM IV." }
        require(iv.size == GCM_IV_BYTES) { "Android Keystore generated an invalid GCM IV." }
        val ciphertext = cipher.doFinal(document.toString().toByteArray(StandardCharsets.UTF_8))
        val envelope = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        val bytes = envelope.toString().toByteArray(StandardCharsets.UTF_8)
        val stream = atomicFile.startWrite()
        try {
            stream.write(bytes)
            atomicFile.finishWrite(stream)
        } catch (failure: Exception) {
            atomicFile.failWrite(stream)
            throw IllegalStateException("Could not atomically persist the dynamic registry.", failure)
        }
    }

    private fun hasStoredDocument(): Boolean {
        val base = atomicFile.baseFile
        return base.exists() || File(base.absolutePath + ".bak").exists()
    }

    private fun getKey(createIfMissing: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !hasStoredDocument()) {
            "The Android Keystore key for an existing dynamic registry is missing. Refusing to replace it."
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = 16
        const val FORMAT_VERSION = 1
    }
}
