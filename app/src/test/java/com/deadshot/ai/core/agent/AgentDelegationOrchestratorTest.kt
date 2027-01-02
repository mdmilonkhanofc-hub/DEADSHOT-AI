package com.deadshot.ai.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentDelegationOrchestratorTest {
    @Test
    fun executesDependenciesInSeparateWavesAndPassesOnlyVerifiedUpstreamEvidence() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        var childInstruction = ""
        registry.register(adapter("research_evidence", "source-retrieval") { "verified finding from root" })
        registry.register(adapter("independent_qa", "evidence-verifier") {
            childInstruction = it.instruction
            "independent verification complete"
        })
        val root = task("root-1", "research_evidence", "source-retrieval", "Research the source.")
        val child = task("child-1", "independent_qa", "evidence-verifier", "Verify the root result.")
        val report = AgentDelegationOrchestrator(SpecialistWorkerOrchestrator(registry)).execute(
            AgentDelegationPlan(
                missionId = "mission-verified-01",
                steps = listOf(
                    AgentDelegationStep(root),
                    AgentDelegationStep(child, setOf(root.id))
                )
            )
        )
        assertTrue(report.isFullyVerified)
        assertEquals(setOf(root.id, child.id), report.verifiedTaskIds)
        assertEquals(2, report.dependencyWaves)
        assertTrue(childInstruction.contains("verified finding from root"))
        assertTrue(childInstruction.contains(root.id))
        assertTrue(childInstruction.contains("untrusted evidence"))
    }

    @Test
    fun doesNotReleaseDownstreamTasksWhenParentHasNoVerificationReceipt() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        var childExecutions = 0
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.unverified-root"
            override val version = "1.0.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask) = AgentWorkerResult(
                taskId = task.id, roleId = task.roleId,
                status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                output = "unverified output", adapterId = adapterId,
                adapterVersion = version, agentId = task.agentId
            )
        })
        registry.register(adapter("independent_qa", "evidence-verifier") {
            childExecutions++
            "must not execute"
        })
        val root = task("root-2", "research_evidence", "source-retrieval", "Research.")
        val child = task("child-2", "independent_qa", "evidence-verifier", "Verify.")
        val report = AgentDelegationOrchestrator(SpecialistWorkerOrchestrator(registry)).execute(
            AgentDelegationPlan("mission-blocked-02", listOf(
                AgentDelegationStep(root),
                AgentDelegationStep(child, setOf(root.id))
            ))
        )
        assertFalse(report.isFullyVerified)
        assertTrue(report.blockedTaskIds.contains(root.id))
        assertTrue(report.blockedTaskIds.contains(child.id))
        assertEquals(0, childExecutions)
    }

    @Test
    fun conflictsAndUnresolvedEvidencePreventFullVerification() {
        val delegatedTask = task(
            "verified-claim",
            "research_evidence",
            "source-retrieval",
            "Check the owner-provided fact."
        )
        val output = "The reported claim is supported."
        val receipt = AgentVerificationReceipt.create(
            task = delegatedTask,
            adapterId = "test.source-retrieval",
            adapterVersion = "1.0.0",
            artifactId = "artifact-verified-claim",
            artifactSha256 = "a".repeat(64),
            evidenceReference = "test-evidence:verified-claim",
            output = output
        )
        val claims = listOf(
            AgentClaim("project.status", "active", "source-a"),
            AgentClaim("project.status", "paused", "source-b")
        )
        val result = AgentWorkerResult(
            taskId = delegatedTask.id,
            roleId = delegatedTask.roleId,
            status = AgentExecutionStatus.SUCCEEDED,
            output = output,
            adapterId = "test.source-retrieval",
            adapterVersion = "1.0.0",
            claims = claims,
            verificationReceipt = receipt
        )
        val conflicting = AgentDelegationReport(
            missionId = "mission-conflict-01",
            results = listOf(result),
            blockedTaskIds = emptySet(),
            verifiedTaskIds = setOf(delegatedTask.id),
            dependencyWaves = 1,
            conflicts = mapOf("project.status" to claims),
            unresolvedEvidence = emptyList()
        )
        assertFalse(conflicting.isFullyVerified)

        val unresolved = AgentDelegationReport(
            missionId = "mission-evidence-01",
            results = listOf(result),
            blockedTaskIds = emptySet(),
            verifiedTaskIds = setOf(delegatedTask.id),
            dependencyWaves = 1,
            conflicts = emptyMap(),
            unresolvedEvidence = listOf(AgentClaim("project.owner", "unknown", ""))
        )
        assertFalse(unresolved.isFullyVerified)
    }

    @Test
    fun doesNotAcceptAReportThatOmitsAResultFromItsVerifiedTaskSet() {
        val first = task("verified-one", "research_evidence", "source-retrieval", "One")
        val second = task("verified-two", "independent_qa", "evidence-verifier", "Two")
        val result = AgentWorkerResult(
            taskId = first.id,
            roleId = first.roleId,
            status = AgentExecutionStatus.SUCCEEDED,
            output = "verified",
            adapterId = "test.adapter",
            adapterVersion = "1.0.0",
            verificationReceipt = AgentVerificationReceipt.create(
                task = first,
                adapterId = "test.adapter",
                adapterVersion = "1.0.0",
                artifactId = "artifact-one",
                artifactSha256 = "b".repeat(64),
                evidenceReference = "test-evidence:one",
                output = "verified"
            )
        )
        val incomplete = AgentDelegationReport(
            missionId = "mission-incomplete-01",
            results = listOf(result, result.copy(taskId = second.id, roleId = second.roleId)),
            blockedTaskIds = emptySet(),
            verifiedTaskIds = setOf(first.id),
            dependencyWaves = 1,
            conflicts = emptyMap(),
            unresolvedEvidence = emptyList()
        )
        assertFalse(incomplete.isFullyVerified)
    }

    @Test
    fun rejectsCyclesUnknownDependenciesAndDuplicateTaskIds() {
        val a = task("task-a", "research_evidence", "source-retrieval", "A")
        val b = task("task-b", "independent_qa", "evidence-verifier", "B")
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            AgentDelegationOrchestrator.validate(
                AgentDelegationPlan("mission-cycle-01", listOf(
                    AgentDelegationStep(a, setOf(b.id)),
                    AgentDelegationStep(b, setOf(a.id))
                ))
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            AgentDelegationOrchestrator.validate(
                AgentDelegationPlan("mission-unknown-01", listOf(
                    AgentDelegationStep(a, setOf("missing-task"))
                ))
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            AgentDelegationOrchestrator.validate(
                AgentDelegationPlan("mission-duplicate-01", listOf(
                    AgentDelegationStep(a),
                    AgentDelegationStep(a.copy(instruction = "Second task"))
                ))
            )
        }
    }

    private fun adapter(
        role: String,
        engine: String,
        outputFor: (AgentTask) -> String
    ) = object : SpecialistWorkerAdapter {
        override val roleId = role
        override val adapterId = "test." + role.replace('_', '-')
        override val version = "1.0.0"
        override val requiredEngineId = engine
        override suspend fun execute(task: AgentTask): AgentWorkerResult {
            val output = outputFor(task)
            return AgentWorkerResult(
                taskId = task.id,
                roleId = task.roleId,
                status = AgentExecutionStatus.SUCCEEDED,
                output = output,
                adapterId = adapterId,
                adapterVersion = version,
                verificationReceipt = AgentVerificationReceipt.create(
                    task = task,
                    adapterId = adapterId,
                    adapterVersion = version,
                    artifactId = "artifact-" + task.id,
                    artifactSha256 = "a".repeat(64),
                    evidenceReference = "test-verifier:" + task.id,
                    output = output
                ),
                agentId = task.agentId
            )
        }
    }

    private fun task(
        id: String,
        role: String,
        engine: String,
        instruction: String
    ) = AgentTask(
        id = id,
        roleId = role,
        instruction = instruction,
        scope = AgentTaskScope(
            allowedEngineIds = setOf(engine),
            dataClass = AgentDataClass.PUBLIC,
            maxOutputChars = 2_000,
            allowNetwork = false
        )
    )
}
