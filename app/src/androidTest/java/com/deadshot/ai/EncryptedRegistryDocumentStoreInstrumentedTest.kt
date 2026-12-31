package com.deadshot.ai

import java.security.KeyStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EncryptedRegistryDocumentStoreInstrumentedTest {
    @Test
    fun missingKeystoreKeyNeverCreatesReplacementOrChangesCiphertext() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString().replace("-", "")
        val fileName = "registry-$token.json.enc"
        val keyAlias = "deadshot.registry.test.$token"
        val file = File(context.noBackupFilesDir, "dynamic-registry/$fileName")
        val store = EncryptedRegistryDocumentStore(context, fileName, keyAlias)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

        try {
            store.write(JSONArray().put(JSONObject().put("id", "preserved-$token")))
            assertTrue("Encrypted registry file was not created.", file.isFile)
            val originalCiphertext = file.readBytes()

            keyStore.deleteEntry(keyAlias)
            assertFalse("Test key alias should be removed before reading.", keyStore.containsAlias(keyAlias))

            org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                store.read()
            }

            assertFalse(
                "Reading an existing ciphertext must not generate a replacement key.",
                keyStore.containsAlias(keyAlias)
            )
            assertArrayEquals("Failed read must not modify encrypted registry bytes.", originalCiphertext, file.readBytes())
        } finally {
            keyStore.deleteEntry(keyAlias)
            file.delete()
            File(file.absolutePath + ".bak").delete()
        }
    }
}
