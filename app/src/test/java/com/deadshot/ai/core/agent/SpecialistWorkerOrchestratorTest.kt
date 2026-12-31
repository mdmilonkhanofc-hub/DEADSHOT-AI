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
        assertEquals(AgentRoleCatalog.core.size, AgentRoleCatalog.all.size)
        assertEquals(AgentRoleCatalog.core.size, AgentRoleCatalog.all.map { it.id }.distinct().size)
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

    @Test fun nonPublicWorkerEgressRequiresOwnerApprovalAndExplicitOrigins() = runBlocking {
        listOf(AgentDataClass.PERSONAL, AgentDataClass.CONFIDENTIAL, AgentDataClass.HIGHLY_CONFIDENTIAL)
            .forEach { dataClass ->
                var executions = 0
                val registry = SpecialistWorkerRegistry()
                registry.register(object : SpecialistWorkerAdapter {
                    override val roleId = "research_evidence"
                    override val adapterId = "test.scoped-egress"
                    override val version = "1.0"
                    override val requiredEngineId = "source-retrieval"
                    override suspend fun execute(task: AgentTask): AgentWorkerResult {
                        executions++
                        return AgentWorkerResult(
                            taskId = task.id,
                            roleId = task.roleId,
                            status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                            output = "Scoped provider output.",
                            adapterId = adapterId,
                            adapterVersion = version
                        )
                    }
                })
                val orchestrator = SpecialistWorkerOrchestrator(registry)
                val baseScope = AgentTaskScope(
                    allowedEngineIds = setOf("source-retrieval"),
                    dataClass = dataClass,
                    maxOutputChars = 1_000,
                    allowNetwork = true,
                    allowedOrigins = setOf("api.groq.com"),
                    ownerApprovedDataTransfer = false
                )

                val unapproved = orchestrator.execute(listOf(task().copy(scope = baseScope))).single()
                assertEquals("$dataClass transfer without owner approval must be blocked",
                    AgentExecutionStatus.BLOCKED, unapproved.status)
                assertEquals(0, executions)

                val emptyOrigins = orchestrator.execute(
                    listOf(task().copy(scope = baseScope.copy(ownerApprovedDataTransfer = true, allowedOrigins = emptySet())))
                ).single()
                assertEquals("$dataClass transfer without an origin allowlist must be blocked",
                    AgentExecutionStatus.BLOCKED, emptyOrigins.status)
                assertEquals(0, executions)

                val approved = orchestrator.execute(
                    listOf(task().copy(scope = baseScope.copy(ownerApprovedDataTransfer = true)))
                ).single()
                assertEquals("$dataClass transfer with explicit owner approval and origin scope may execute",
                    AgentExecutionStatus.SUCCEEDED_UNVERIFIED, approved.status)
                assertEquals(1, executions)
            }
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

    @Test fun dynamicAgentTaskMustPassIdentityAndMemoryGateAndReleasePermit() = runBlocking {
        val roleId = "dynamic.test_worker"
        AgentRoleCatalog.registerDynamic(
            AgentRoleDefinition(
                id = roleId,
                displayName = "Dynamic Test Worker",
                domain = AgentDomain.RESEARCH,
                purpose = "Test dynamic worker admission.",
                requiredEngines = listOf("test-engine"),
                evidenceRequirements = listOf("test-receipt")
            )
        )
        AgentRoleSkillBindings.registerDynamic(AgentRoleSkillBinding(roleId, "test_dynamic_skill"))
        try {
            var acquired = 0
            var released = 0
            val gate = object : DynamicAgentExecutionGate {
                override fun validateTask(task: AgentTask): String? =
                    if (task.agentId == "test-agent" &&
                        task.scope.memoryNamespace == "agent:test-agent"
                    ) null else "wrong dynamic identity or namespace"

                override suspend fun acquireTaskPermit(task: AgentTask): Boolean {
                    acquired++
                    return true
                }

                override fun releaseTaskPermit(task: AgentTask) {
                    released++
                }
            }
            val workerRegistry = SpecialistWorkerRegistry()
            workerRegistry.register(object : SpecialistWorkerAdapter {
                override val roleId = roleId
                override val adapterId = "test.dynamic-worker"
                override val version = "1.0.0"
                override val requiredEngineId = "test-engine"

                override suspend fun execute(task: AgentTask) = AgentWorkerResult(
                    taskId = task.id,
                    roleId = task.roleId,
                    status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                    output = "unverified test output",
                    adapterId = adapterId,
                    adapterVersion = version,
                    agentId = task.agentId
                )
            })
            val task = AgentTask(
                id = "dynamic-task-001",
                roleId = roleId,
                instruction = "Run isolated test task.",
                scope = AgentTaskScope(
                    allowedEngineIds = setOf("test-engine"),
                    dataClass = AgentDataClass.PUBLIC,
                    maxOutputChars = 2_000,
                    allowNetwork = false,
                    memoryNamespace = "agent:test-agent"
                ),
                agentId = "test-agent"
            )
            val result = SpecialistWorkerOrchestrator(
                workerRegistry,
                dynamicAgentGate = gate
            ).execute(listOf(task)).single()

            assertEquals(AgentExecutionStatus.SUCCEEDED_UNVERIFIED, result.status)
            assertEquals("test-agent", result.agentId)
            assertEquals(1, acquired)
            assertEquals(1, released)
        } finally {
            AgentRoleSkillBindings.unregisterDynamic(roleId)
            AgentRoleCatalog.unregisterDynamic(roleId)
        }
    }

    @Test fun dynamicAgentTaskWithWrongMemoryNamespaceIsBlockedBeforePermitAcquisition() = runBlocking {
        val roleId = "dynamic.test_isolation"
        AgentRoleCatalog.registerDynamic(
            AgentRoleDefinition(
                id = roleId,
                displayName = "Dynamic Isolation Test",
                domain = AgentDomain.RESEARCH,
                purpose = "Test dynamic namespace rejection.",
                requiredEngines = listOf("test-engine"),
                evidenceRequirements = listOf("test-receipt")
            )
        )
        AgentRoleSkillBindings.registerDynamic(AgentRoleSkillBinding(roleId, "test_isolation_skill"))
        try {
            var acquired = 0
            val gate = object : DynamicAgentExecutionGate {
                override fun validateTask(task: AgentTask): String? =
                    if (task.scope.memoryNamespace == "agent:expected") null else "memory namespace mismatch"
                override suspend fun acquireTaskPermit(task: AgentTask): Boolean {
                    acquired++
                    return true
                }
                override fun releaseTaskPermit(task: AgentTask) = Unit
            }
            val workerRegistry = SpecialistWorkerRegistry()
            workerRegistry.register(object : SpecialistWorkerAdapter {
                override val roleId = roleId
                override val adapterId = "test.dynamic-isolation"
                override val version = "1.0.0"
                override val requiredEngineId = "test-engine"
                override suspend fun execute(task: AgentTask) = error("Blocked task must not execute.")
            })
            val task = AgentTask(
                id = "dynamic-task-002",
                roleId = roleId,
                instruction = "Must remain blocked.",
                scope = AgentTaskScope(
                    setOf("test-engine"), AgentDataClass.PUBLIC, 2_000, false,
                    memoryNamespace = "agent:wrong"
                ),
                agentId = "wrong-agent"
            )
            val result = SpecialistWorkerOrchestrator(
                workerRegistry,
                dynamicAgentGate = gate
            ).execute(listOf(task)).single()

            assertEquals(AgentExecutionStatus.BLOCKED, result.status)
            assertEquals(0, acquired)
        } finally {
            AgentRoleSkillBindings.unregisterDynamic(roleId)
            AgentRoleCatalog.unregisterDynamic(roleId)
        }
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
