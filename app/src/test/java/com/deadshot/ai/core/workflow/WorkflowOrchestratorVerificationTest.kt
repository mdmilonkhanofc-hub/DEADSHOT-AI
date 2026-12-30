package com.deadshot.ai.core.workflow

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.brain.TaskOrchestrator
import com.deadshot.ai.core.brain.TaskStatus
import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.skills.DeadshotSkill
import com.deadshot.ai.core.skills.DynamicSkillExecutionGate
import com.deadshot.ai.core.skills.SkillRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class WorkflowOrchestratorVerificationTest {
    @Test fun concurrentStepsUsingTheSameSkillAreSerialized() = runBlocking {
        val registry = SkillRegistry()
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        registry.register(object : DeadshotSkill {
            override val id = "shared.skill"
            override val displayName = "Shared skill adapter"
            override val supportsConcurrentExecution = true
            override suspend fun execute(task: BrainTask): Result<String> {
                val current = active.incrementAndGet()
                maximumActive.updateAndGet { previous -> maxOf(previous, current) }
                return try {
                    delay(40L)
                    Result.success("output for ${task.id}")
                } finally {
                    active.decrementAndGet()
                }
            }
            override suspend fun verifyExecution(
                task: BrainTask,
                output: String
            ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                task = task,
                output = output,
                verifierId = "test.shared.readback",
                verifierVersion = "1.0.0",
                artifactId = "artifact-${task.id}",
                artifactSha256 = "a".repeat(64),
                evidenceReference = "readback:${task.id}"
            )
        })
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val plan = WorkflowPlan(
            id = "workflow-same-skill",
            title = "Same Skill serialization",
            steps = listOf(
                WorkflowStepSpec("one", "shared.skill", "Run shared step one."),
                WorkflowStepSpec("two", "shared.skill", "Run shared step two.")
            )
        )

        val result = workflow.execute(plan, sensitivity = DataSensitivity.PUBLIC)

        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertEquals(1, maximumActive.get())
    }

    @Test fun workflowParallelismNeverExceedsThreeSkillAdapters() = runBlocking {
        val registry = SkillRegistry()
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        val firstThreeEntered = CompletableDeferred<Unit>()
        val skillIds = listOf("cap.skill.one", "cap.skill.two", "cap.skill.three", "cap.skill.four")
        skillIds.forEach { skillId ->
            registry.register(object : DeadshotSkill {
                override val id = skillId
                override val displayName = skillId
                override val supportsConcurrentExecution = true
                override suspend fun execute(task: BrainTask): Result<String> {
                    val current = active.incrementAndGet()
                    maximumActive.updateAndGet { previous -> maxOf(previous, current) }
                    if (current >= 3) firstThreeEntered.complete(Unit)
                    return try {
                        withTimeout(1_000L) { firstThreeEntered.await() }
                        Result.success("output from $skillId")
                    } finally {
                        active.decrementAndGet()
                    }
                }
                override suspend fun verifyExecution(
                    task: BrainTask,
                    output: String
                ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.$skillId.readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-$skillId",
                    artifactSha256 = "b".repeat(64),
                    evidenceReference = "readback:$skillId"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val plan = WorkflowPlan(
            id = "workflow-parallel-cap",
            title = "Skill concurrency cap",
            steps = skillIds.mapIndexed { index, skillId ->
                WorkflowStepSpec("step-$index", skillId, "Run independent step $index.")
            }
        )

        val result = workflow.execute(plan, sensitivity = DataSensitivity.PUBLIC)

        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertEquals(3, maximumActive.get())
    }

    @Test fun approvalRequiredStepPausesItsWholeWaveBeforeSiblingSideEffects() = runBlocking {
        val registry = SkillRegistry()
        val safeExecutions = AtomicInteger(0)
        registry.register(object : DeadshotSkill {
            override val id = "approval.skill"
            override val displayName = "Approval-required skill"
            override fun requiresOwnerApproval(task: BrainTask) = true
            override suspend fun execute(task: BrainTask): Result<String> =
                Result.success("should not execute before approval")
        })
        registry.register(object : DeadshotSkill {
            override val id = "safe.skill"
            override val displayName = "Independent safe skill"
            override val supportsConcurrentExecution = true
            override suspend fun execute(task: BrainTask): Result<String> {
                safeExecutions.incrementAndGet()
                return Result.success("safe output")
            }
            override suspend fun verifyExecution(
                task: BrainTask,
                output: String
            ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                task = task,
                output = output,
                verifierId = "test.safe.readback",
                verifierVersion = "1.0.0",
                artifactId = "safe-artifact",
                artifactSha256 = "c".repeat(64),
                evidenceReference = "readback:safe-artifact"
            )
        })
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val plan = WorkflowPlan(
            id = "workflow-approval-wave",
            title = "Approval preflight",
            steps = listOf(
                WorkflowStepSpec("approval", "approval.skill", "Sensitive operation."),
                WorkflowStepSpec("safe", "safe.skill", "Independent safe operation.")
            )
        )

        val result = workflow.execute(plan, sensitivity = DataSensitivity.PUBLIC)

        assertEquals(WorkflowStatus.PAUSED_FOR_APPROVAL, result.status)
        assertEquals(WorkflowStepStatus.NEEDS_APPROVAL, result.steps[0].status)
        assertEquals(WorkflowStepStatus.PENDING, result.steps[1].status)
        assertEquals(0, safeExecutions.get())
    }

    @Test fun independentWorkflowStepsRunInBoundedParallelWave() = runBlocking {
        val registry = SkillRegistry()
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        val bothEntered = CompletableDeferred<Unit>()
        listOf("parallel.skill.one", "parallel.skill.two").forEach { skillId ->
            registry.register(object : DeadshotSkill {
                override val id = skillId
                override val displayName = skillId
                override val supportsConcurrentExecution = true
                override suspend fun execute(task: BrainTask): Result<String> {
                    val current = active.incrementAndGet()
                    maximumActive.updateAndGet { previous -> maxOf(previous, current) }
                    if (current >= 2) bothEntered.complete(Unit)
                    return try {
                        withTimeout(1_000L) { bothEntered.await() }
                        Result.success("parallel output from $skillId")
                    } finally {
                        active.decrementAndGet()
                    }
                }
                override suspend fun verifyExecution(
                    task: BrainTask,
                    output: String
                ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.$skillId.readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-$skillId",
                    artifactSha256 = "f".repeat(64),
                    evidenceReference = "readback:$skillId"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val plan = WorkflowPlan(
            id = "workflow-parallel-wave",
            title = "Independent Skill steps",
            steps = listOf(
                WorkflowStepSpec("one", "parallel.skill.one", "Run independent step one."),
                WorkflowStepSpec("two", "parallel.skill.two", "Run independent step two.")
            )
        )

        val result = workflow.execute(plan, sensitivity = DataSensitivity.PUBLIC)

        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertEquals(2, maximumActive.get())
    }

    @Test fun workflowDependenciesInheritTheMostRestrictiveSkillSensitivity() = runBlocking {
        val observed = mutableMapOf<String, DataSensitivity>()
        val registry = SkillRegistry()
        listOf("confidential.skill", "public.skill").forEach { skillId ->
            registry.register(object : DeadshotSkill {
                override val id = skillId
                override val displayName = skillId
                override suspend fun execute(task: BrainTask): Result<String> {
                    observed[skillId] = task.sensitivity
                    return Result.success("output from $skillId")
                }
                override suspend fun verifyExecution(
                    task: BrainTask,
                    output: String
                ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.$skillId.readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-$skillId",
                    artifactSha256 = "e".repeat(64),
                    evidenceReference = "readback:$skillId"
                )
            })
        }
        val gate = object : DynamicSkillExecutionGate {
            override fun isManaged(skillId: String) = true
            override fun isActive(skillId: String) = true
            override fun requiresOwnerApprovalPerExecution(skillId: String) = false
            override fun requiredSensitivity(skillId: String) =
                if (skillId == "confidential.skill") {
                    DataSensitivity.CONFIDENTIAL
                } else {
                    DataSensitivity.PUBLIC
                }
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry, dynamicSkillGate = gate),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val plan = WorkflowPlan(
            id = "workflow-sensitivity",
            title = "Sensitivity inheritance",
            steps = listOf(
                WorkflowStepSpec("source", "confidential.skill", "Read confidential source."),
                WorkflowStepSpec(
                    "summary",
                    "public.skill",
                    "Summarize source without lowering its sensitivity.",
                    listOf("source")
                )
            )
        )

        val result = workflow.execute(plan, sensitivity = DataSensitivity.PUBLIC)

        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertEquals(DataSensitivity.CONFIDENTIAL, observed["confidential.skill"])
        assertEquals(DataSensitivity.CONFIDENTIAL, observed["public.skill"])
        assertEquals(DataSensitivity.CONFIDENTIAL, result.steps[1].taskResult?.sensitivity)

        val firstResult = result.steps[0]
        val downgradedFirst = firstResult.copy(
            taskResult = requireNotNull(firstResult.taskResult).copy(sensitivity = DataSensitivity.PUBLIC)
        )
        val resumed = workflow.execute(
            plan,
            sensitivity = DataSensitivity.PUBLIC,
            resumeResults = listOf(downgradedFirst, result.steps[1])
        )
        assertEquals(WorkflowStatus.BLOCKED, resumed.status)
    }

    @Test fun workflowDoesNotFinishAsVerifiedWithoutIndependentReceipts() = runBlocking {
        val registry = SkillRegistry().apply { register(fakeSkill(null)) }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )

        val result = workflow.execute(plan())

        assertEquals(WorkflowStatus.COMPLETED_WITH_UNVERIFIED_STEPS, result.status)
        assertEquals(WorkflowStepStatus.EXECUTED_UNVERIFIED, result.steps.single().status)
        assertFalse(result.independentlyVerified)
        assertTrue(result.summary().contains("INDEPENDENT VERIFICATION PENDING"))
    }

    @Test fun workflowFinishesAsVerifiedOnlyWhenEveryStepHasMatchingReceipt() = runBlocking {
        val registry = SkillRegistry().apply {
            register(fakeSkill { task, output ->
                SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.artifact-readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-verified-1",
                    artifactSha256 = "d".repeat(64),
                    evidenceReference = "readback:artifact-verified-1"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )

        val result = workflow.execute(plan())

        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertEquals(WorkflowStepStatus.SUCCEEDED, result.steps.single().status)
        assertTrue(result.independentlyVerified)
    }

    @Test fun resumeRejectsVerifierReceiptWhenExactOutputHashWasChanged() = runBlocking {
        val registry = SkillRegistry().apply {
            register(fakeSkill { task, output ->
                SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.artifact-readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-verified-1",
                    artifactSha256 = "d".repeat(64),
                    evidenceReference = "readback:artifact-verified-1"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val original = workflow.execute(plan())
        val completedStep = original.steps.single()
        val originalTaskResult = requireNotNull(completedStep.taskResult)
        val originalReceipt = requireNotNull(originalTaskResult.verificationReceipt)
        val tamperedResult = completedStep.copy(
            taskResult = originalTaskResult.copy(
                verificationReceipt = originalReceipt.copy(outputSha256 = "0".repeat(64))
            )
        )

        val resumed = workflow.execute(plan(), resumeResults = listOf(tamperedResult))

        assertEquals(WorkflowStatus.BLOCKED, resumed.status)
        assertEquals(WorkflowStepStatus.BLOCKED, resumed.steps.single().status)
        assertFalse(resumed.independentlyVerified)
        assertTrue(resumed.steps.single().message.contains("receipt", ignoreCase = true))
    }

    @Test fun resumeRejectsACompletedStepWhoseSensitivityWasDowngraded() = runBlocking {
        val registry = SkillRegistry().apply {
            register(fakeSkill { task, output ->
                SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.artifact-readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-verified-1",
                    artifactSha256 = "d".repeat(64),
                    evidenceReference = "readback:artifact-verified-1"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val original = workflow.execute(plan())
        val completed = original.steps.single()
        val originalTaskResult = requireNotNull(completed.taskResult)
        val downgraded = completed.copy(
            taskResult = originalTaskResult.copy(sensitivity = DataSensitivity.PUBLIC)
        )

        val resumed = workflow.execute(plan(), resumeResults = listOf(downgraded))

        assertEquals(WorkflowStatus.BLOCKED, resumed.status)
        assertTrue(resumed.steps.single().message.contains("sensitivity", ignoreCase = true))
    }

    @Test fun resumeKeepsAnEarlierVerifiedReceiptAfterItsOriginalFreshnessWindow() = runBlocking {
        val registry = SkillRegistry().apply {
            register(fakeSkill { task, output ->
                SkillVerificationReceipt.create(
                    task = task,
                    output = output,
                    verifierId = "test.artifact-readback",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-verified-1",
                    artifactSha256 = "d".repeat(64),
                    evidenceReference = "readback:artifact-verified-1"
                )
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val original = workflow.execute(plan())
        val completedStep = original.steps.single()
        val originalTaskResult = requireNotNull(completedStep.taskResult)
        val originalReceipt = requireNotNull(originalTaskResult.verificationReceipt)
        val agedStep = completedStep.copy(
            taskResult = originalTaskResult.copy(
                verificationReceipt = originalReceipt.copy(
                    verifiedAtEpochMillis = System.currentTimeMillis() - 10L * 60L * 1_000L
                )
            )
        )

        val resumed = workflow.execute(plan(), resumeResults = listOf(agedStep))

        assertEquals(WorkflowStatus.COMPLETED, resumed.status)
        assertTrue(resumed.independentlyVerified)
    }

    @Test fun unverifiedStepOutputCanFlowAsUntrustedDependencyDataButCannotPassAcceptance() = runBlocking {
        val registry = SkillRegistry().apply {
            register(fakeSkill(null))
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val twoStepPlan = WorkflowPlan(
            id = "workflow-dependency",
            title = "Two-step source workflow",
            steps = listOf(
                WorkflowStepSpec("first", "test.skill", "Create draft."),
                WorkflowStepSpec("second", "test.skill", "Review the previous step.", listOf("first"))
            )
        )

        val result = workflow.execute(twoStepPlan)

        assertEquals(2, result.steps.size)
        assertTrue(result.steps.all { it.status == WorkflowStepStatus.EXECUTED_UNVERIFIED })
        assertEquals(WorkflowStatus.COMPLETED_WITH_UNVERIFIED_STEPS, result.status)
        assertFalse(result.independentlyVerified)
    }

    @Test fun workflowRejectsMalformedPlansBeforeCallingSkillAdapters() = runBlocking {
        val executions = AtomicInteger(0)
        val registry = SkillRegistry().apply {
            register(object : DeadshotSkill {
                override val id = "test.skill"
                override val displayName = "Workflow validation test skill"
                override suspend fun execute(task: BrainTask): Result<String> {
                    executions.incrementAndGet()
                    return Result.success("executed")
                }
            })
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val validStep = WorkflowStepSpec("one", "test.skill", "Run.")
        val invalidPlans = listOf(
            WorkflowPlan("invalid id", "Valid title", listOf(validStep)),
            WorkflowPlan("workflow-blank-title", " ", listOf(validStep)),
            WorkflowPlan("workflow-empty-steps", "Empty steps", emptyList()),
            WorkflowPlan(
                "workflow-empty-instruction",
                "Empty instruction",
                listOf(WorkflowStepSpec("one", "test.skill", " "))
            ),
            WorkflowPlan(
                "workflow-unknown-skill",
                "Unknown skill",
                listOf(WorkflowStepSpec("one", "missing.skill", "Run."))
            ),
            WorkflowPlan(
                "workflow-duplicate-ids",
                "Duplicate IDs",
                listOf(validStep, validStep.copy(instruction = "Run again."))
            ),
            WorkflowPlan(
                "workflow-unknown-dependency",
                "Unknown dependency",
                listOf(WorkflowStepSpec("one", "test.skill", "Run.", listOf("missing")))
            ),
            WorkflowPlan(
                "workflow-self-dependency",
                "Self dependency",
                listOf(WorkflowStepSpec("one", "test.skill", "Run.", listOf("one")))
            ),
            WorkflowPlan(
                "workflow-cycle",
                "Cyclic dependency",
                listOf(
                    WorkflowStepSpec("first", "test.skill", "First.", listOf("second")),
                    WorkflowStepSpec("second", "test.skill", "Second.", listOf("first"))
                )
            )
        )

        invalidPlans.forEach { invalid ->
            assertEquals(invalid.id, WorkflowStatus.BLOCKED, workflow.execute(invalid).status)
        }
        assertEquals(0, executions.get())
    }

    @Test fun ownerContextAboveFormerEightThousandCharacterLimitReachesTheSkill() = runBlocking {
        var dispatchedInstruction = ""
        val skill = object : DeadshotSkill {
            override val id = "test.skill"
            override val displayName = "Large owner-context test skill"
            override suspend fun execute(task: BrainTask): Result<String> {
                dispatchedInstruction = task.instruction
                return Result.success("received")
            }
        }
        val registry = SkillRegistry().apply { register(skill) }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val ownerContext = "owner-context-".repeat(700)

        val result = workflow.execute(plan(), ownerCommandContext = ownerContext)

        assertEquals(WorkflowStatus.COMPLETED_WITH_UNVERIFIED_STEPS, result.status)
        assertTrue(dispatchedInstruction.contains(ownerContext))
    }

    @Test fun workflowDependencyOutputsAboveFormerLimitsReachTheDependentSkill() = runBlocking {
        var dispatchCount = 0
        var reviewInstruction = ""
        val largeSource = "source-output-".repeat(800)
        val skill = object : DeadshotSkill {
            override val id = "test.skill"
            override val displayName = "Large dependency test skill"
            override suspend fun execute(task: BrainTask): Result<String> {
                dispatchCount += 1
                if (task.id.endsWith(".review")) reviewInstruction = task.instruction
                return Result.success(largeSource)
            }
        }
        val registry = SkillRegistry().apply { register(skill) }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )
        val oversizedPlan = WorkflowPlan(
            id = "workflow-context-large",
            title = "Unbounded dependency context",
            steps = listOf(
                WorkflowStepSpec("first", "test.skill", "Produce first source."),
                WorkflowStepSpec("second", "test.skill", "Produce second source."),
                WorkflowStepSpec("third", "test.skill", "Produce third source."),
                WorkflowStepSpec("review", "test.skill", "Review all source outputs.", listOf("first", "second", "third"))
            )
        )

        val result = workflow.execute(oversizedPlan)

        assertEquals(4, dispatchCount)
        assertEquals(WorkflowStepStatus.EXECUTED_UNVERIFIED, result.steps.last().status)
        assertTrue(reviewInstruction.contains(largeSource))
    }

    private fun plan() = WorkflowPlan(
        id = "workflow-verification",
        title = "Verifier contract",
        steps = listOf(WorkflowStepSpec("draft", "test.skill", "Create a local draft."))
    )

    private fun fakeSkill(
        verifier: (suspend (BrainTask, String) -> SkillVerificationReceipt?)?
    ) = object : DeadshotSkill {
        override val id = "test.skill"
        override val displayName = "Verification test skill"

        override suspend fun execute(task: BrainTask): Result<String> =
            Result.success("A bounded draft was returned.")

        override suspend fun verifyExecution(
            task: BrainTask,
            output: String
        ): SkillVerificationReceipt? = verifier?.invoke(task, output)
    }
    @Test
    fun workflowPreservesLargeOwnerContextInstructionsAndDependencyOutput() = runBlocking {
        val registry = SkillRegistry()
        val sourceOutput = "SOURCE-DEPENDENCY-".repeat(1_300)
        val ownerContext = "OWNER-CONTEXT-".repeat(1_300)
        val stepInstruction = "SPECIALIST-INSTRUCTION-".repeat(350)
        var dependentInstruction: String? = null

        registry.register(object : DeadshotSkill {
            override val id = "large.workflow.skill"
            override val displayName = "Large workflow test adapter"
            override val supportsConcurrentExecution = true

            override suspend fun execute(task: BrainTask): Result<String> {
                return when {
                    task.id.endsWith(".source") -> Result.success(sourceOutput)
                    task.id.endsWith(".dependent") -> {
                        dependentInstruction = task.instruction
                        Result.success("dependent step completed")
                    }
                    else -> Result.success("step completed")
                }
            }

            override suspend fun verifyExecution(
                task: BrainTask,
                output: String
            ): SkillVerificationReceipt = SkillVerificationReceipt.create(
                task = task,
                output = output,
                verifierId = "test.large-workflow.readback",
                verifierVersion = "1.0.0",
                artifactId = "large-${task.id}",
                artifactSha256 = "f".repeat(64),
                evidenceReference = "readback:large-${task.id}"
            )
        })

        val steps = buildList {
            add(WorkflowStepSpec("source", "large.workflow.skill", stepInstruction))
            add(WorkflowStepSpec("dependent", "large.workflow.skill", stepInstruction, listOf("source")))
            repeat(19) { index ->
                add(WorkflowStepSpec("extra-${index + 1}", "large.workflow.skill", stepInstruction))
            }
        }
        val workflow = WorkflowOrchestrator(
            taskOrchestrator = TaskOrchestrator(registry),
            skillRegistry = registry,
            profiles = emptyList()
        )

        val longTitle = "Large workflow context " + "t".repeat(200)
        val result = workflow.execute(
            plan = WorkflowPlan("workflow-large-context", longTitle, steps),
            sensitivity = DataSensitivity.PUBLIC,
            ownerCommandContext = ownerContext
        )

        assertEquals(longTitle, result.title)
        assertEquals(21, result.steps.size)
        assertEquals(WorkflowStatus.COMPLETED, result.status)
        assertTrue(requireNotNull(result.steps.first { it.stepId == "source" }.taskResult?.output).length > 16_000)
        val prompt = requireNotNull(dependentInstruction)
        assertTrue(prompt.contains(ownerContext))
        assertTrue(prompt.contains(sourceOutput))
        assertTrue(prompt.contains(stepInstruction))
        assertTrue(prompt.length > 40_000)
    }

}
