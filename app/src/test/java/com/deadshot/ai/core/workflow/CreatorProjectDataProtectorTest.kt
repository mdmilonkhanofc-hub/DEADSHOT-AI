package com.deadshot.ai.core.workflow

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class CreatorProjectDataProtectorTest {
    private fun newKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun encryptAndDecryptRoundTripUsesExistingKey() {
        val key = newKey()
        val keyRequests = mutableListOf<Boolean>()
        val protector = AesGcmCreatorProjectDataProtector { createIfMissing ->
            keyRequests += createIfMissing
            key
        }
        val plaintext = "private creator workflow state".toByteArray()

        val encrypted = protector.encrypt(plaintext)
        val decrypted = protector.decrypt(encrypted)

        assertArrayEquals(plaintext, decrypted)
        assertTrue(keyRequests.first())
        assertFalse(keyRequests.last())
    }

    @Test
    fun decryptDoesNotRequestReplacementWhenKeyIsMissing() {
        val key = newKey()
        var keyAvailable = true
        val protector = AesGcmCreatorProjectDataProtector { createIfMissing ->
            if (!keyAvailable && !createIfMissing) {
                throw IOException("Keystore key is missing.")
            }
            key
        }
        val encrypted = protector.encrypt("preserve this data".toByteArray())
        keyAvailable = false

        try {
            protector.decrypt(encrypted)
            throw AssertionError("Expected missing-key failure.")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("missing"))
        }
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() {
        val key = newKey()
        val protector = AesGcmCreatorProjectDataProtector { key }
        val encrypted = protector.encrypt("authenticated data".toByteArray())
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 0x01).toByte()

        try {
            protector.decrypt(encrypted)
            throw AssertionError("Expected AES-GCM authentication failure.")
        } catch (_: javax.crypto.AEADBadTagException) {
            // Expected: altered ciphertext must not produce plaintext.
        }
    }

    @Test
    fun aesGcmRoundTripsPayloadsLargerThanTheFormer250KbCap() {
        val key = newKey()
        val protector = AesGcmCreatorProjectDataProtector { key }
        val plaintext = ByteArray(300_123) { (it % 251).toByte() }

        val encrypted = protector.encrypt(plaintext)
        val decrypted = protector.decrypt(encrypted)

        assertArrayEquals(plaintext, decrypted)
    }
}
