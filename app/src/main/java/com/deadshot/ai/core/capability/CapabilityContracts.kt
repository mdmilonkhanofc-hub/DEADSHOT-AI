package com.deadshot.ai.core.capability

enum class OfflineBehavior { FULL_LOCAL, DEGRADED_LOCAL, QUEUE_ONLY, NETWORK_REQUIRED }
enum class RiskLevel { LOW, MEDIUM, HIGH, CRITICAL }

data class CapabilityDescriptor(
    val id: String,
    val title: String,
    val offlineBehavior: OfflineBehavior,
    val riskLevel: RiskLevel,
    val requiresOwnerApproval: Boolean,
    val version: String = "1.0.0",
    val motionProfileId: String? = null
)

class CapabilityRegistry(descriptors: List<CapabilityDescriptor>) {
    private val entries = LinkedHashMap<String, CapabilityDescriptor>()
    init {
        descriptors.forEach { descriptor ->
            require(entries.putIfAbsent(descriptor.id, descriptor) == null) { "Capability IDs must be unique." }
        }
    }
    @Synchronized fun register(descriptor: CapabilityDescriptor) {
        require(descriptor.id.isNotBlank()) { "Capability ID is required." }
        require(descriptor.version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Capability version must be semantic." }
        require(entries.putIfAbsent(descriptor.id, descriptor) == null) { "Capability is already registered: " + descriptor.id }
    }
    @Synchronized fun unregister(id: String) { entries.remove(id) }
    @Synchronized fun find(id: String): CapabilityDescriptor? = entries[id]
    @Synchronized fun all(): List<CapabilityDescriptor> = entries.values.toList()

    /**
     * Binds a compiled motion profile without changing the capability's risk,
     * approval or offline policy. The expected version prevents stale binding.
     */
    @Synchronized fun bindMotionProfile(id: String, expectedVersion: String, profileId: String) {
        require(profileId.isNotBlank()) { "Motion profile ID is required." }
        val current = requireNotNull(entries[id]) { "Capability is not registered: " + id }
        require(current.version == expectedVersion) { "Capability version changed during motion provisioning." }
        require(current.motionProfileId == null || current.motionProfileId == profileId) {
            "Capability already has a different motion profile."
        }
        entries[id] = current.copy(motionProfileId = profileId)
    }
}

/** Independent deterministic enforcement point. Unknown and approval-dependent actions deny. */
class SentinelPolicyGateway {
    fun allows(item: CapabilityDescriptor): Boolean =
        item.id.isNotBlank() && item.riskLevel == RiskLevel.LOW && !item.requiresOwnerApproval
}
