package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.security.ApiKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ApiKeyVaultInstrumentedTest {
    @Test
    fun apiKeysRoundTripThroughEncryptedVaultAndCanBeRemoved() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val providerId = "test." + UUID.randomUUID().toString().replace("-", "")
        val secret = "test-secret-" + UUID.randomUUID().toString()

        try {
            vault.put(providerId, secret)

            assertEquals(secret, vault.getForAdapter(providerId))
            assertTrue(vault.listProviderIds().contains(providerId))

            vault.remove(providerId)

            assertNull(vault.getForAdapter(providerId))
            assertFalse(vault.listProviderIds().contains(providerId))
        } finally {
            vault.remove(providerId)
        }
    }

    @Test
    fun concurrentProviderKeyWritesDoNotLoseEntries() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = ApiKeyVault(context)
        val prefix = "phase3-${UUID.randomUUID().toString().take(8)}"
        val providerIds = (0 until 8).map { "$prefix-$it" }
        val expected = providerIds.associateWith { "test-secret-value-$it-0123456789" }

        try {
            coroutineScope {
                providerIds.map { providerId ->
                    async(Dispatchers.IO) { ApiKeyVault(context).put(providerId, expected.getValue(providerId)) }
                }.awaitAll()
            }

            assertEquals(providerIds.toSet(), vault.listProviderIds().intersect(providerIds.toSet()))
            providerIds.forEach { providerId ->
                assertNotNull("Missing provider key: $providerId", vault.getForAdapter(providerId))
                assertEquals(expected.getValue(providerId), vault.getForAdapter(providerId))
            }
        } finally {
            providerIds.forEach { providerId -> vault.remove(providerId) }
        }
    }
}
