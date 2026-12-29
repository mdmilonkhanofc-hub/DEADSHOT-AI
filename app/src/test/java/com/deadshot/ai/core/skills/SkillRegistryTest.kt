package com.deadshot.ai.core.skills

import com.deadshot.ai.core.capability.CapabilityDescriptor
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.motion.MotionProfileCatalog
import com.deadshot.ai.core.network.ConnectivityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRegistryTest {
    @Test fun unknownAndUnregisteredSkillsAreBlocked() {
        val registry = SkillRegistry(CapabilityRegistry(emptyList()), MotionProfileCatalog(), SentinelPolicyGateway())
        val result = kotlinx.coroutines.runBlocking {
            registry.execute(SkillExecutionRequest("task-1", "unknown.skill", "payload", ConnectivityState.ONLINE_READY))
        }
        assertEquals(SkillExecutionStatus.BLOCKED, result.status)
    }

    @Test fun onlyMotionBoundCapabilitiesCanRegister() {
        val caps = CapabilityRegistry(listOf(
            CapabilityDescriptor("notes.create", "Notes", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false)
        ))
        val registry = SkillRegistry(caps, MotionProfileCatalog(), SentinelPolicyGateway())
        val handler = object : ExecutableSkill {
            override val capabilityId = "notes.create"
            override suspend fun healthCheck() = SkillHealthResult(SkillAvailability.READY)
            override suspend fun execute(request: SkillExecutionRequest) = SkillExecutionResult(
                request.taskId, request.capabilityId, SkillExecutionStatus.SUCCEEDED,
                "done", "artifact", "evidence:verified", true
            )
        }
        assertTrue(runCatching { registry.register(handler) }.isFailure)
    }
}
