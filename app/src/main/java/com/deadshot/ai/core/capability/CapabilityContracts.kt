package com.deadshot.ai.core.capability

enum class OfflineBehavior {
    FULL_LOCAL,
    DEGRADED_LOCAL,
    QUEUE_ONLY,
    NETWORK_REQUIRED
}

enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

data class CapabilityDescriptor(
    val id: String,
    val title: String,
    val offlineBehavior: OfflineBehavior,
    val riskLevel: RiskLevel,
    val requiresOwnerApproval: Boolean
)

class CapabilityRegistry(descriptors: List<CapabilityDescriptor>) {
    private val entries = descriptors.associateBy { it.id }

    init {
        require(entries.size == descriptors.size) { "Capability IDs must be unique." }
    }

    fun find(id: String): CapabilityDescriptor? = entries[id]
    fun all(): List<CapabilityDescriptor> = entries.values.toList()
}

/**
 * Minimal fail-closed policy for the first local capability.
 * High-risk/approval-dependent actions remain denied until a real approval workflow is wired.
 */
class SentinelPolicyGateway {
    fun allows(item: CapabilityDescriptor): Boolean =
        item.id.isNotBlank() &&
            item.riskLevel == RiskLevel.LOW &&
            !item.requiresOwnerApproval
}
