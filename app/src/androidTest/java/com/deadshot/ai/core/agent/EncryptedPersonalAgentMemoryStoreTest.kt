package com.deadshot.ai.core.agent

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedPersonalAgentMemoryStoreTest {
    @Test
    fun eachAgentReadsOnlyItsOwnKeystoreProtectedPartition() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedPersonalAgentMemoryStore(context)
        val nexa = store.partition("nexa")
        val muse = store.partition("muse")

        nexa.clear()
        muse.clear()

        nexa.append(role = "owner", text = "NEXA-only private task context")
        nexa.append(role = "agent", text = "NEXA-only response context")
        muse.append(role = "owner", text = "MUSE-only creative brief")

        val nexaTurns = nexa.recent()
        val museTurns = muse.recent()

        assertEquals(2, nexaTurns.size)
        assertEquals(1, museTurns.size)
        assertEquals("NEXA-only private task context", nexaTurns.first().text)
        assertEquals("MUSE-only creative brief", museTurns.first().text)
        assertTrue(nexaTurns.none { it.text.contains("MUSE-only") })
        assertTrue(museTurns.none { it.text.contains("NEXA-only") })

        val encryptedFile = java.io.File(context.filesDir, "secure/agent-memory/nexa.v1")
        val encryptedBytes = encryptedFile.readBytes()
        val storedText = String(encryptedBytes, Charsets.UTF_8)
        assertFalse("Encrypted Agent memory must not contain plaintext owner content.", storedText.contains("NEXA-only"))
        val keystore = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertNotNull(keystore.getKey("deadshot.agent-memory.nexa.v1", null))
        assertNotNull(keystore.getKey("deadshot.agent-memory.muse.v1", null))

        nexa.clear()
        assertTrue(nexa.recent().isEmpty())
        assertEquals(1, muse.recent().size)
        muse.clear()
    }
}
