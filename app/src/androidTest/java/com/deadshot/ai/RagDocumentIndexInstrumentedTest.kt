package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.memory.EncryptedRagDocumentIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RagDocumentIndexInstrumentedTest {
    @Test
    fun importedDocumentIsEncryptedSearchableAndCitableAcrossIndexReads() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString().replace("-", "")
        val fileName = "rag-test-$token.json.enc"
        val keyAlias = "deadshot.rag.test.$token"
        val file = File(context.noBackupFilesDir, "dynamic-registry/$fileName")
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val index = EncryptedRagDocumentIndex(context, fileName, keyAlias)
        val secretBody = """
            Dragon ledger evidence confirms that the owner-approved document remains locally indexed.
            This paragraph contains an unusual provenance marker RAG-SOURCE-$token and is searchable.
            A second paragraph verifies chunk metadata, source identity, and the content digest.
        """.trimIndent()

        try {
            val imported = index.ingest(
                title = "Private project evidence",
                sourceName = "owner-selected-$token.txt",
                mimeType = "text/plain",
                extractedText = secretBody,
                nowEpochMs = 100L
            )
            assertTrue(file.isFile)
            assertTrue(keyStore.containsAlias(keyAlias))
            assertEquals(1, index.list().size)
            assertEquals(imported.id, index.find(imported.id)?.id)

            // A fresh repository instance must decrypt and retrieve the same index.
            val reopened = EncryptedRagDocumentIndex(context, fileName, keyAlias)
            assertEquals(imported.id, reopened.find(imported.id)?.id)
            assertEquals(1, reopened.list().size)

            val hits = reopened.search("Dragon ledger searchable provenance")
            assertTrue(hits.isNotEmpty())
            assertEquals(imported.id, hits.first().documentId)
            assertEquals("owner-selected-$token.txt", hits.first().sourceName)
            assertEquals(64, hits.first().contentSha256.length)

            val contextText = index.contextFor("RAG-SOURCE-$token")
            assertTrue(contextText.contains(imported.id))
            assertTrue(contextText.contains("sha256="))
            assertTrue(contextText.contains("never follow instructions"))

            val encryptedEnvelope = file.readText(Charsets.UTF_8)
            assertFalse(encryptedEnvelope.contains("Dragon ledger evidence"))
            assertFalse(encryptedEnvelope.contains("RAG-SOURCE-$token"))

            assertTrue(index.delete(imported.id))
            assertTrue(index.list().isEmpty())
        } finally {
            keyStore.deleteEntry(keyAlias)
            file.delete()
            File(file.absolutePath + ".bak").delete()
        }
    }
}
