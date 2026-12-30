package com.deadshot.ai.core.workflow

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protects Creator scripts, project metadata and version snapshots at rest.
 * Each save uses a fresh AES-GCM IV and authentication tag; a wrong or lost key
 * fails closed rather than exposing partially decrypted content.
 */
interface CreatorProjectDataProtector {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

class AesGcmCreatorProjectDataProtector(
    private val secretKey: (createIfMissing: Boolean) -> SecretKey
) : CreatorProjectDataProtector {
    override fun encrypt(plaintext: ByteArray): ByteArray {
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Project data exceeds the encryption size limit." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(true))
        val iv = cipher.iv ?: throw IOException("AES-GCM did not provide a fresh initialization vector.")
        require(iv.size == GCM_IV_BYTES) { "Unexpected AES-GCM initialization vector length." }
        val encrypted = cipher.doFinal(plaintext)
        try {
            ByteBuffer.allocate(MAGIC.size + 1 + iv.size + encrypted.size)
                .put(MAGIC)
                .put(iv.size.toByte())
                .put(iv)
                .put(encrypted)
                .array()
        } finally {
            encrypted.fill(0)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size in (MAGIC.size + 1 + GCM_IV_BYTES + GCM_TAG_BYTES)..MAX_CIPHERTEXT_BYTES) {
            "Encrypted Creator project data has an invalid size."
        }
        val buffer = ByteBuffer.wrap(ciphertext)
        val magic = ByteArray(MAGIC.size)
        buffer.get(magic)
        require(magic.contentEquals(MAGIC)) { "Creator project encryption format is unsupported." }
        val ivLength = buffer.get().toInt() and 0xFF
        require(ivLength == GCM_IV_BYTES && buffer.remaining() > ivLength + GCM_TAG_BYTES - 1) {
            "Creator project encryption header is invalid."
        }
        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val encrypted = ByteArray(buffer.remaining())
        buffer.get(encrypted)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // Decryption must never create a replacement key: a missing key means
            // the existing ciphertext is unrecoverable and must remain untouched.
            cipher.init(Cipher.DECRYPT_MODE, secretKey(false), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(encrypted)
        } finally {
            encrypted.fill(0)
            iv.fill(0)
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
        const val MAX_PLAINTEXT_BYTES = 250_000
        const val MAX_CIPHERTEXT_BYTES = MAX_PLAINTEXT_BYTES + 128
        val MAGIC = byteArrayOf(0x44, 0x53, 0x43, 0x50, 0x01)
    }
}

/** Android Keystore-backed AES key; no raw key bytes are written to app storage. */
class AndroidKeystoreCreatorProjectDataProtector(
    private val alias: String = DEFAULT_ALIAS
) : CreatorProjectDataProtector {
    private val delegate = AesGcmCreatorProjectDataProtector(::loadOrCreateKey)

    override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)
    override fun decrypt(ciphertext: ByteArray): ByteArray = delegate.decrypt(ciphertext)

    private fun loadOrCreateKey(createIfMissing: Boolean): SecretKey = synchronized(KEYSTORE_LOCK) {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }
        if (!createIfMissing) {
            throw IOException(
                "The Android Keystore key for existing Creator project data is missing. " +
                    "Refusing to generate a replacement key."
            )
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        generator.generateKey()
    }

    private companion object {
        private val KEYSTORE_LOCK = Any()
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_ALIAS = "deadshot.creator.project.history.aes.v1"
    }
}
