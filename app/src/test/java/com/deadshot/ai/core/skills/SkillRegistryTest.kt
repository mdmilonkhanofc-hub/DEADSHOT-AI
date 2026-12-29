package com.deadshot.ai.core.skills

import com.deadshot.ai.core.capability.CapabilityDescriptor
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.network.ConnectivityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SkillRegistryTest {

    @Test fun registrationListenerReceivesExistingAndFutureSkills() {
        val registry = SkillRegistry()
        val observed = mutableListOf<String>()
        registry.addRegistrationListener { observed += it.id }
        val skill = object : DeadshotSkill {
            override val id = "research.dynamic"
            override val displayName = "Dynamic Research"
            override suspend fun execute(task: com.deadshot.ai.core.brain.BrainTask) = Result.success("ok")
        }
        registry.register(skill)
        assertEquals(listOf("research.dynamic"), observed)
        assertSame(skill, registry.find("research.dynamic"))
    }

    @Test fun unknownAndUnregisteredSkillsAreBlocked() {
        val registry = ExecutableSkillRegistry(CapabilityRegistry(emptyList()), MotionProfileCatalog(), SentinelPolicyGateway())
        val result = kotlinx.coroutines.runBlocking {
            registry.execute(SkillExecutionRequest("task-1", "unknown.skill", "payload", ConnectivityState.ONLINE_READY))
        }
        assertEquals(SkillExecutionStatus.BLOCKED, result.status)
    }

    @Test fun onlyMotionBoundCapabilitiesCanRegister() {
        val caps = CapabilityRegistry(listOf(
            CapabilityDescriptor("notes.create", "Notes", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false)
        ))
        val registry = ExecutableSkillRegistry(caps, MotionProfileCatalog(), SentinelPolicyGateway())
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

    private fun motionBoundRegistry(handler: ExecutableSkill): ExecutableSkillRegistry {
        val capabilities = CapabilityRegistry(emptyList())
        val profiles = MotionProfileCatalog()
        SkillRegistrationService(SkillMotionCompiler(), profiles, capabilities).register(
            manifest = SkillMotionManifest(
                capabilityId = handler.capabilityId,
                capabilityVersion = "1.0.0",
                profileClass = MotionProfileClass.FILE,
                states = SkillMotionState.entries.toSet(),
                events = SkillMotionEvent.entries.toSet(),
                progressSource = "test.execution-events;test.verification-receipt",
                accessibilityLabels = SkillMotionState.entries.associateWith { it.name },
                reducedMotionFallback = MotionIntensity.REDUCED,
                lowResourceProfile = MotionIntensity.REDUCED,
                testVectors = listOf(
                    SkillMotionTestVector(
                        listOf(
                            SkillMotionEvent.START,
                            SkillMotionEvent.STEP_STARTED,
                            SkillMotionEvent.VERIFICATION_STARTED,
                            SkillMotionEvent.VERIFIED
                        ),
                        SkillMotionState.SUCCESS
                    )
                )
            ),
            title = "Test skill",
            offlineBehavior = OfflineBehavior.FULL_LOCAL,
            riskLevel = RiskLevel.LOW,
            requiresOwnerApproval = false
        )
        return ExecutableSkillRegistry(capabilities, profiles, SentinelPolicyGateway()).also {
            it.register(handler)
        }
    }

    private fun validRequest() = SkillExecutionRequest(
        "task-cancel-test", "notes.create", "test payload", ConnectivityState.OFFLINE_LOCAL
    )

    @Test fun cancellationDuringHealthCheckPropagatesToOwner() {
        val cancellation = CancellationException("owner stopped task")
        val registry = motionBoundRegistry(object : ExecutableSkill {
            override val capabilityId = "notes.create"
            override suspend fun healthCheck(): SkillHealthResult = throw cancellation
            override suspend fun execute(request: SkillExecutionRequest) =
                SkillExecutionResult(request.taskId, request.capabilityId, SkillExecutionStatus.SUCCEEDED,
                    "done", "artifact", "evidence:test", true)
        })

        val thrown = assertThrows(CancellationException::class.java) {
            runBlocking { registry.execute(validRequest()) }
        }
        assertSame(cancellation, thrown)
    }

    @Test fun cancellationDuringExecutionPropagatesToOwner() {
        val cancellation = CancellationException("owner stopped task")
        val registry = motionBoundRegistry(object : ExecutableSkill {
            override val capabilityId = "notes.create"
            override suspend fun healthCheck() = SkillHealthResult(SkillAvailability.READY)
            override suspend fun execute(request: SkillExecutionRequest): SkillExecutionResult =
                throw cancellation
        })

        val thrown = assertThrows(CancellationException::class.java) {
            runBlocking { registry.execute(validRequest()) }
        }
        assertSame(cancellation, thrown)
    }

}
