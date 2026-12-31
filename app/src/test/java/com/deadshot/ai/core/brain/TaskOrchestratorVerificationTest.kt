package com.deadshot.ai.core.brain

import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.skills.DeadshotSkill
import com.deadshot.ai.core.skills.DynamicSkillExecutionGate
import com.deadshot.ai.core.skills.SkillRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskOrchestratorVerificationTest {
    @Test fun dynamicSkillManifestCannotBeDowngradedToPublicInput() = runBlocking {
        val registry = SkillRegistry()
        var observedSensitivity: DataSensitivity? = null
        registry.register(object : DeadshotSkill {
            override val id = "test.skill"
            override val displayName = "Sensitivity test skill"
            override suspend fun execute(task: BrainTask): Result<String> {
                observedSensitivity = task.sensitivity
                return Result.success("local result")
            }
        })
        val gate = object : DynamicSkillExecutionGate {
            override fun isManaged(skillId: String) = true
            override fun isActive(skillId: String) = true
            override fun requiresOwnerApprovalPerExecution(skillId: String) = false
            override fun requiredSensitivity(skillId: String) = DataSensitivity.CONFIDENTIAL
        }

        val result = TaskOrchestrator(registry, dynamicSkillGate = gate)
            .execute(task().copy(sensitivity = DataSensitivity.PUBLIC))

        assertEquals(TaskStatus.FAILED, result.status) // Dynamic Skills must also provide an independent verifier.
        assertEquals(DataSensitivity.CONFIDENTIAL, observedSensitivity)
    }

    @Test fun dynamicSkillParallelExecutionRequiresManifestAndAdapterOptIn() {
        val registry = SkillRegistry()
        registry.register(object : DeadshotSkill {
            override val id = "parallel.dynamic.skill"
            override val displayName = "Parallel dynamic skill"
            override val supportsConcurrentExecution = true
            override suspend fun execute(task: BrainTask): Result<String> = Result.success("output")
        })
        var manifestParallelSafe = false
        val gate = object : DynamicSkillExecutionGate {
            override fun isManaged(skillId: String) = true
            override fun isActive(skillId: String) = true
            override fun requiresOwnerApprovalPerExecution(skillId: String) = false
            override fun requiredSensitivity(skillId: String) = DataSensitivity.PUBLIC
            override fun supportsConcurrentExecution(skillId: String) = manifestParallelSafe
        }
        val orchestrator = TaskOrchestrator(registry, dynamicSkillGate = gate)

        assertFalse(orchestrator.isParallelExecutionSafe("parallel.dynamic.skill"))
        manifestParallelSafe = true
        assertTrue(orchestrator.isParallelExecutionSafe("parallel.dynamic.skill"))
    }

    @Test fun dynamicManifestGroupAffinityOverridesCallerGroup() = runBlocking {
        val registry = SkillRegistry()
        var observedGroup: BrainGroup? = null
        registry.register(object : DeadshotSkill {
            override val id = "test.skill"
            override val displayName = "Group affinity test skill"
            override suspend fun execute(task: BrainTask): Result<String> {
                observedGroup = task.group
                return Result.success("group-aware output")
            }
        })
        val gate = object : DynamicSkillExecutionGate {
            override fun isManaged(skillId: String) = true
            override fun isActive(skillId: String) = true
            override fun requiresOwnerApprovalPerExecution(skillId: String) = false
            override fun groupFor(skillId: String) = BrainGroup.ENGINEERING
        }

        val result = TaskOrchestrator(registry, dynamicSkillGate = gate)
            .execute(task().copy(group = BrainGroup.GENERAL))

        // A Dynamic Skill also needs an independent verifier before VERIFIED success.
        assertEquals(TaskStatus.FAILED, result.status)
        assertEquals(BrainGroup.ENGINEERING, observedGroup)
    }

    @Test fun successfulExecutionWithoutVerifierIsNotVerified() = runBlocking {
        val registry = SkillRegistry()
        registry.register(fakeSkill(verifier = null))
        val result = TaskOrchestrator(registry).execute(task())

        assertEquals(TaskStatus.SUCCEEDED_UNVERIFIED, result.status)
        assertNull(result.verificationReceipt)
    }

    @Test fun verificationReceiptCannotBeReusedAcrossProviderGroups() {
        val generalTask = task().copy(group = BrainGroup.GENERAL)
        val engineeringTask = generalTask.copy(group = BrainGroup.ENGINEERING)
        val receipt = SkillVerificationReceipt.create(
            task = generalTask,
            output = "same output",
            verifierId = "test.readback",
            verifierVersion = "1.0.0",
            artifactId = "group-bound-artifact",
            artifactSha256 = "d".repeat(64),
            evidenceReference = "db-readback:group-bound-artifact"
        )

        assertFalse(receipt.matches(engineeringTask, "same output"))
    }

    @Test fun exactTaskAndOutputBoundReceiptIsRequiredForVerifiedSuccess() = runBlocking {
        val request = task()
        val registry = SkillRegistry()
        registry.register(fakeSkill { task, output ->
            SkillVerificationReceipt.create(
                task = task,
                output = output,
                verifierId = "test.room-readback",
                verifierVersion = "1.0.0",
                artifactId = "note-42",
                artifactSha256 = "b".repeat(64),
                evidenceReference = "db-readback:note:42"
            )
        })

        val result = TaskOrchestrator(registry).execute(request)
        assertEquals(TaskStatus.SUCCEEDED, result.status)
        assertNotNull(result.verificationReceipt)
    }

    @Test fun verificationReceiptCannotBeReusedAcrossSensitivityScopes() {
        val publicTask = task().copy(sensitivity = DataSensitivity.PUBLIC)
        val personalTask = publicTask.copy(sensitivity = DataSensitivity.PERSONAL)
        val receipt = SkillVerificationReceipt.create(
            task = publicTask,
            output = "same output",
            verifierId = "test.readback",
            verifierVersion = "1.0.0",
            artifactId = "artifact-scope",
            artifactSha256 = "a".repeat(64),
            evidenceReference = "db-readback:artifact-scope"
        )

        assertFalse(receipt.matches(personalTask, "same output"))
    }

    @Test fun receiptForDifferentInputCannotVerifyCurrentExecution() = runBlocking {
        val registry = SkillRegistry()
        registry.register(fakeSkill { task, output ->
            SkillVerificationReceipt.create(
                task = task.copy(instruction = "a different request"),
                output = output,
                verifierId = "test.readback",
                verifierVersion = "1.0.0",
                artifactId = "artifact-1",
                artifactSha256 = "c".repeat(64),
                evidenceReference = "db-readback:artifact-1"
            )
        })

        val result = TaskOrchestrator(registry).execute(task())
        assertEquals(TaskStatus.FAILED, result.status)
        assertNull(result.verificationReceipt)
    }

    private fun task() = BrainTask(
        id = "test-task-1",
        instruction = "Create a local test note.",
        skillId = "test.skill",
        actionKind = ActionKind.CREATE_LOCAL_DRAFT
    )

    private fun fakeSkill(
        verifier: (suspend (BrainTask, String) -> SkillVerificationReceipt?)? = null
    ) = object : DeadshotSkill {
        override val id = "test.skill"
        override val displayName = "Verification test skill"

        override suspend fun execute(task: BrainTask): Result<String> =
            Result.success("Persisted note note-42")

        override suspend fun verifyExecution(
            task: BrainTask,
            output: String
        ): SkillVerificationReceipt? = verifier?.invoke(task, output)
    }
}
