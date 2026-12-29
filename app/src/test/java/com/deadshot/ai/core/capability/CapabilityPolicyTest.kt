package com.deadshot.ai.core.capability

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityPolicyTest {
    @Test
    fun registryRejectsDuplicateCapabilityIds() {
        val descriptor = CapabilityDescriptor(
            "notes.create", "Create note", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false
        )
        val error = runCatching {
            CapabilityRegistry(listOf(descriptor, descriptor))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun sentinelAllowsOnlyLowRiskWithoutApproval() {
        val sentinel = SentinelPolicyGateway()
        val low = CapabilityDescriptor(
            "notes.create", "Create note", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false
        )
        val high = CapabilityDescriptor(
            "message.send", "Send message", OfflineBehavior.NETWORK_REQUIRED, RiskLevel.HIGH, true
        )
        assertTrue(sentinel.allows(low))
        assertFalse(sentinel.allows(high))
    }
}
