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
        assertEquals(15, AgentRoleCatalog.all.size)
        assertEquals(15, AgentRoleCatalog.all.map { it.id }.distinct().size)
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
            override suspend fun execute(task: AgentTask) = AgentWorkerResult(
                task.id, task.roleId, AgentExecutionStatus.SUCCEEDED, "Found one source.",
                adapterId, version, listOf(AgentClaim("claim-1", "value", "source:1"))
            )
        })
        val result = SpecialistWorkerOrchestrator(registry).execute(listOf(task())).single()
        assertEquals(AgentExecutionStatus.SUCCEEDED, result.status)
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
        val results = listOf(
            AgentWorkerResult("a", "research_evidence", AgentExecutionStatus.SUCCEEDED, "A", "r1", "1",
                listOf(AgentClaim("claim", "yes", "source:1"))),
            AgentWorkerResult("b", "independent_qa", AgentExecutionStatus.SUCCEEDED, "B", "r2", "1",
                listOf(AgentClaim("claim", "no", "source:2")))
        )
        val aggregated = IndependentResultAggregator.aggregate(results)
        assertTrue(aggregated.conflicts.containsKey("claim"))
    }

    private fun task() = AgentTask(
        id = "task-1", roleId = "research_evidence", instruction = "Find evidence.",
        scope = AgentTaskScope(setOf("source-retrieval"), AgentDataClass.PUBLIC, 1000, true, setOf("api.crossref.org"))
    )
}
