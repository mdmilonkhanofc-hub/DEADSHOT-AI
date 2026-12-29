package com.deadshot.ai.core.agent

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialistWorkerOrchestratorTest {
    @Test fun catalogContainsBackendOnlySpecialistRoles() {
        assertEquals(16, AgentRoleCatalog.all.size)
        assertEquals(16, AgentRoleCatalog.all.map { it.id }.distinct().size)
        assertEquals(AgentRoleCatalog.all.map { it.id }.toSet(), AgentRoleSkillBindings.all.map { it.roleId }.toSet())
    }

    @Test fun missingAdapterIsBlockedInsteadOfPretendingToRun() = runBlocking {
        val orchestrator = SpecialistWorkerOrchestrator(SpecialistWorkerRegistry())
        val result = orchestrator.execute(listOf(task())).single()
        assertEquals(AgentExecutionStatus.BLOCKED, result.status)
    }

    @Test fun adapterMustMatchIdentityAndScopedEngine() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.research"
            override val version = "1.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask): AgentWorkerResult {
                val output = "Found one source."
                return AgentWorkerResult(
                    task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, output,
                    adapterId, version, listOf(AgentClaim("claim-1", "value", "source:1")),
                    verificationReceipt = verifiedReceipt(task, adapterId, version, output)
                )
            }
        })
        val result = SpecialistWorkerOrchestrator(registry).execute(listOf(task())).single()
        assertEquals(AgentExecutionStatus.SUCCEEDED, result.status)
    }

    @Test fun adapterCannotClaimVerifiedSuccessWithoutReceipt() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.unverified-research"
            override val version = "1.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask) = AgentWorkerResult(
                task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, "Claimed without proof.",
                adapterId, version
            )
        })
        val result = SpecialistWorkerOrchestrator(registry).execute(listOf(task())).single()
        assertEquals(AgentExecutionStatus.FAILED, result.status)
    }

    @Test fun verifiedReceiptCannotBeReplayedWithDifferentTaskScope() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.scope-bound-research"
            override val version = "1.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask): AgentWorkerResult {
                val output = "Verified source record."
                val alteredScopeTask = task.copy(
                    scope = task.scope.copy(
                        dataClass = AgentDataClass.CONFIDENTIAL,
                        allowNetwork = false,
                        allowedOrigins = emptySet()
                    )
                )
                return AgentWorkerResult(
                    task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, output,
                    adapterId, version,
                    verificationReceipt = AgentVerificationReceipt.create(
                        alteredScopeTask, adapterId, version,
                        "artifact-" + task.id, "a".repeat(64),
                        "test-verifier:" + task.id, output
                    )
                )
            }
        })
        val result = SpecialistWorkerOrchestrator(registry).execute(listOf(task())).single()
        assertEquals(AgentExecutionStatus.FAILED, result.status)
    }

    @Test fun workerDeadlineReturnsTimedOutResult() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.slow-research"
            override val version = "1.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask): AgentWorkerResult {
                delay(10_000L)
                return AgentWorkerResult(
                    task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, "late",
                    adapterId, version
                )
            }
        })
        val result = SpecialistWorkerOrchestrator(registry)
            .execute(listOf(task().copy(timeoutMillis = 100L))).single()
        assertEquals(AgentExecutionStatus.TIMED_OUT, result.status)
    }

    @Test fun parentTimeoutPropagatesInsteadOfBecomingWorkerTimeout() = runBlocking {
        val registry = SpecialistWorkerRegistry()
        registry.register(object : SpecialistWorkerAdapter {
            override val roleId = "research_evidence"
            override val adapterId = "test.cancellable-research"
            override val version = "1.0"
            override val requiredEngineId = "source-retrieval"
            override suspend fun execute(task: AgentTask): AgentWorkerResult {
                delay(10_000L)
                return AgentWorkerResult(
                    task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, "late",
                    adapterId, version
                )
            }
        })

        var parentTimedOut = false
        try {
            withTimeout(100L) {
                SpecialistWorkerOrchestrator(registry)
                    .execute(listOf(task().copy(timeoutMillis = 10_000L)))
            }
        } catch (_: TimeoutCancellationException) {
            parentTimedOut = true
        }
        assertTrue("The parent deadline must remain cancellation, not a worker TIMED_OUT result.", parentTimedOut)
    }

    @Test fun aggregatorPreservesConflictingClaims() {
        val firstTask = task()
        val secondTask = AgentTask(
            id = "task-2",
            roleId = "independent_qa",
            instruction = "Check the claim.",
            scope = AgentTaskScope(setOf("evidence-verifier"), AgentDataClass.PUBLIC, 1_000, false)
        )
        val firstOutput = "A"
        val secondOutput = "B"
        val results = listOf(
            AgentWorkerResult(
                firstTask.id, firstTask.roleId, AgentExecutionStatus.SUCCEEDED, firstOutput, "r1", "1",
                listOf(AgentClaim("claim", "yes", "source:1")),
                verificationReceipt = verifiedReceipt(firstTask, "r1", "1", firstOutput)
            ),
            AgentWorkerResult(
                secondTask.id, secondTask.roleId, AgentExecutionStatus.SUCCEEDED, secondOutput, "r2", "1",
                listOf(AgentClaim("claim", "no", "source:2")),
                verificationReceipt = verifiedReceipt(secondTask, "r2", "1", secondOutput)
            )
        )
        val aggregated = IndependentResultAggregator.aggregate(results)
        assertTrue(aggregated.conflicts.containsKey("claim"))
    }

    private fun verifiedReceipt(
        task: AgentTask,
        adapterId: String,
        version: String,
        output: String
    ) = AgentVerificationReceipt.create(
        task = task,
        adapterId = adapterId,
        adapterVersion = version,
        artifactId = "artifact-" + task.id,
        artifactSha256 = "a".repeat(64),
        evidenceReference = "test-verifier:" + task.id,
        output = output
    )

    private fun task() = AgentTask(
        id = "task-1", roleId = "research_evidence", instruction = "Find evidence.",
        scope = AgentTaskScope(setOf("source-retrieval"), AgentDataClass.PUBLIC, 1000, true, setOf("api.crossref.org"))
    )
}
