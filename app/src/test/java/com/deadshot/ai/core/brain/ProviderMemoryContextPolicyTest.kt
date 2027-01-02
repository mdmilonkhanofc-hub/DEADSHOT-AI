package com.deadshot.ai.core.brain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderMemoryContextPolicyTest {
    @Test
    fun encryptedOwnerMemoryAndRetrievedEvidenceAreAttachedOnlyToLocalProviders() {
        assertTrue(ProviderMemoryContextPolicy.shouldAttachLocalContext(providerIsLocal = true))
        assertFalse(ProviderMemoryContextPolicy.shouldAttachLocalContext(providerIsLocal = false))
    }
}
