package com.deadshot.ai.core.skills

import kotlinx.coroutines.CancellationException

import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.network.ConnectivityState

enum class SkillAvailability { READY, NEEDS_SETUP, UNAVAILABLE }
enum class SkillExecutionStatus { SUCCEEDED, FAILED, BLOCKED, NEEDS_SETUP, QUEUED }

data class SkillHealthResult(val availability: SkillAvailability, val reason: String? = null)

data class SkillExecutionRequest(
    val taskId: String,
    val capabilityId: String,
    val payload: String,
    val connectivity: ConnectivityState
)

data class SkillExecutionResult(
    val taskId: String,
    val capabilityId: String,
    val status: SkillExecutionStatus,
    val message: String,
    val artifactId: String? = null,
    val evidenceReference: String? = null,
    val verified: Boolean = false
)

interface ExecutableSkill {
    val capabilityId: String
    suspend fun healthCheck(): SkillHealthResult
    suspend fun execute(request: SkillExecutionRequest): SkillExecutionResult
}

/** Only handlers registered against a real capability and compiled motion profile are executable. */
class ExecutableSkillRegistry(
    private val capabilities: CapabilityRegistry,
    private val motionProfiles: MotionProfileCatalog,
    private val sentinel: SentinelPolicyGateway
) {
    private val handlers = LinkedHashMap<String, ExecutableSkill>()

    @Synchronized fun register(handler: ExecutableSkill) {
        val descriptor = capabilities.find(handler.capabilityId)
            ?: error("Skill has no registered capability descriptor.")
        val profileId = descriptor.motionProfileId
            ?: error("Skill has no compiled motion profile.")
        require(motionProfiles.get(profileId) != null) { "Skill motion profile is unavailable." }
        require(handlers.putIfAbsent(handler.capabilityId, handler) == null) {
            "Executable skill handler is already registered."
        }
    }

    @Synchronized fun activeSkillIds(): Set<String> = handlers.keys.toSet()

    suspend fun execute(request: SkillExecutionRequest): SkillExecutionResult {
        if (request.taskId.isBlank() || request.payload.isBlank() || request.payload.length > MAX_INPUT_CHARS) {
            return blocked(request, "Skill input is invalid or exceeds the configured limit.")
        }
        val descriptor = capabilities.find(request.capabilityId)
            ?: return blocked(request, "Capability is not registered.")
        val handler = synchronized(this) { handlers[request.capabilityId] }
            ?: return blocked(request, "No executable handler is registered.")
        if (descriptor.riskLevel != com.deadshot.ai.core.capability.RiskLevel.LOW ||
            descriptor.requiresOwnerApproval || !sentinel.allows(descriptor)) {
            return blocked(request, "Sentinel policy denied this action; a verified approval workflow is not available.")
        }
        when (descriptor.offlineBehavior) {
            OfflineBehavior.QUEUE_ONLY -> return SkillExecutionResult(
                request.taskId, request.capabilityId, SkillExecutionStatus.QUEUED,
                "Capability is queued until its required connection is available."
            )
            OfflineBehavior.NETWORK_REQUIRED -> if (request.connectivity != ConnectivityState.ONLINE_READY) {
                return blocked(request, "A validated internet connection is required; no offline fallback is available.")
            }
            OfflineBehavior.FULL_LOCAL, OfflineBehavior.DEGRADED_LOCAL -> Unit
        }
        val health = try {
            handler.healthCheck()
        } catch (cancelled: CancellationException) {
            // Cancellation is a control signal, not a health failure. Propagating it
            // lets Stop/Cancel reach the owning mission and prevents false failure
            // receipts from being emitted for work the owner deliberately stopped.
            throw cancelled
        } catch (_: Exception) {
            return blocked(request, "Skill health check failed.")
        }
        when (health.availability) {
            SkillAvailability.READY -> Unit
            SkillAvailability.NEEDS_SETUP -> return SkillExecutionResult(
                request.taskId, request.capabilityId, SkillExecutionStatus.NEEDS_SETUP,
                health.reason ?: "Skill requires setup."
            )
            SkillAvailability.UNAVAILABLE -> return blocked(request, health.reason ?: "Skill is unavailable.")
        }
        return try {
            val result = handler.execute(request)
            require(result.taskId == request.taskId && result.capabilityId == request.capabilityId) {
                "Skill returned a mismatched task or capability identity."
            }
            if (result.status == SkillExecutionStatus.SUCCEEDED) {
                require(result.verified && !result.evidenceReference.isNullOrBlank() && !result.artifactId.isNullOrBlank()) {
                    "A successful skill must return a verified artifact and evidence reference."
                }
            }
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            SkillExecutionResult(
                request.taskId, request.capabilityId, SkillExecutionStatus.FAILED,
                failure.message ?: "Skill execution failed."
            )
        }
    }

    private fun blocked(request: SkillExecutionRequest, reason: String) = SkillExecutionResult(
        request.taskId, request.capabilityId, SkillExecutionStatus.BLOCKED, reason
    )

    companion object { private const val MAX_INPUT_CHARS = 16_000 }
}
