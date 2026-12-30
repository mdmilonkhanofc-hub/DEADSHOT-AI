package com.deadshot.ai.core.workflow

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.BrainTaskResult
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.brain.TaskStatus
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkflowCheckpointCodecTest {
    @Test
    fun roundTripPreservesExactOutputAndVerifiedOrUnverifiedState() {
        val plan = plan()
        val verified = verifiedStep(plan)
        val unverified = unverifiedStep(plan)
        val encoded = WorkflowCheckpointCodec.encode(plan, listOf(verified, unverified))

        val decoded = WorkflowCheckpointCodec.decode(encoded, setOf("test.skill"))

        assertEquals(plan.id, decoded.plan.id)
        assertEquals(plan.steps, decoded.plan.steps)
        assertEquals(2, decoded.completedSteps.size)
        assertEquals(WorkflowStepStatus.SUCCEEDED, decoded.completedSteps[0].status)
        assertEquals("verified-artifact-content", decoded.completedSteps[0].taskResult?.output)
        assertNotNull(decoded.completedSteps[0].taskResult?.verificationReceipt)
        assertEquals(
            WorkflowStepStatus.EXECUTED_UNVERIFIED,
            decoded.completedSteps[1].status
        )
        assertEquals("untrusted-intermediate-output", decoded.completedSteps[1].taskResult?.output)
        assertNull(decoded.completedSteps[1].taskResult?.verificationReceipt)
    }

    @Test
    fun decodeRejectsReceiptWhoseOutputHashWasChanged() {
        val plan = plan()
        val encoded = WorkflowCheckpointCodec.encode(plan, listOf(verifiedStep(plan)))
        val root = JSONObject(encoded)
        val completed = root.getJSONArray("completed_steps")
        val taskResult = completed.getJSONObject(0).getJSONObject("task_result")
        val receipt = taskResult.getJSONObject("verification_receipt")
        receipt.put("output_sha256", "0".repeat(64))

        assertThrows(IllegalArgumentException::class.java) {
            WorkflowCheckpointCodec.decode(root.toString(), setOf("test.skill"))
        }
    }

    @Test
    fun encodeRejectsVerifiedStepWithoutIndependentReceipt() {
        val plan = plan()
        val verified = verifiedStep(plan)
        val taskResult = requireNotNull(verified.taskResult)
        val invalid = verified.copy(
            taskResult = taskResult.copy(verificationReceipt = null)
        )

        assertThrows(IllegalArgumentException::class.java) {
            WorkflowCheckpointCodec.encode(plan, listOf(invalid))
        }
    }

    @Test
    fun decodeRejectsUnknownSkillAndUnsupportedSchema() {
        val plan = plan()
        val encoded = WorkflowCheckpointCodec.encode(plan, listOf(verifiedStep(plan)))
        assertThrows(IllegalArgumentException::class.java) {
            WorkflowCheckpointCodec.decode(encoded, emptySet())
        }

        val unsupported = JSONObject(encoded).put("schema_version", 99).toString()
        assertThrows(IllegalArgumentException::class.java) {
            WorkflowCheckpointCodec.decode(unsupported, setOf("test.skill"))
        }
    }

    private fun plan() = WorkflowPlan(
        id = "workflow-checkpoint-01",
        title = "Checkpoint serialization",
        steps = listOf(
            WorkflowStepSpec(
                id = "verified",
                skillId = "test.skill",
                instruction = "Create the first artifact."
            ),
            WorkflowStepSpec(
                id = "unverified",
                skillId = "test.skill",
                instruction = "Use the first artifact as untrusted input.",
                dependsOn = listOf("verified")
            )
        )
    )

    private fun verifiedStep(plan: WorkflowPlan): WorkflowStepResult {
        val spec = plan.steps.first()
        val taskId = "${plan.id}.${spec.id}"
        val output = "verified-artifact-content"
        val task = BrainTask(
            id = taskId,
            instruction = spec.instruction,
            skillId = spec.skillId,
            actionKind = spec.actionKind,
            executionNonce = "checkpoint-nonce-0001"
        )
        val receipt = SkillVerificationReceipt.create(
            task = task,
            output = output,
            verifierId = "test.artifact-readback",
            verifierVersion = "1.0.0",
            artifactId = "artifact-checkpoint-01",
            artifactSha256 = "a".repeat(64),
            evidenceReference = "readback:artifact-checkpoint-01"
        )
        return WorkflowStepResult(
            stepId = spec.id,
            skillId = spec.skillId,
            status = WorkflowStepStatus.SUCCEEDED,
            message = "Artifact independently verified.",
            taskResult = BrainTaskResult(
                taskId = taskId,
                status = TaskStatus.SUCCEEDED,
                message = "Independent read-back passed.",
                output = output,
                verificationReceipt = receipt
            )
        )
    }

    private fun unverifiedStep(plan: WorkflowPlan): WorkflowStepResult {
        val spec = plan.steps[1]
        val taskId = "${plan.id}.${spec.id}"
        return WorkflowStepResult(
            stepId = spec.id,
            skillId = spec.skillId,
            status = WorkflowStepStatus.EXECUTED_UNVERIFIED,
            message = "Output is available only as untrusted dependency data.",
            taskResult = BrainTaskResult(
                taskId = taskId,
                status = TaskStatus.SUCCEEDED_UNVERIFIED,
                message = "No independent verifier is registered.",
                output = "untrusted-intermediate-output",
                verificationReceipt = null
            )
        )
    }
}
