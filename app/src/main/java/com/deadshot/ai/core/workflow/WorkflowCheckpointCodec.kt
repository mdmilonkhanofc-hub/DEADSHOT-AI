package com.deadshot.ai.core.workflow

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.BrainTaskResult
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.brain.TaskStatus
import org.json.JSONArray
import org.json.JSONObject

data class WorkflowCheckpoint(
    val plan: WorkflowPlan,
    val completedSteps: List<WorkflowStepResult>
)

/**
 * Strict, versioned representation of a resumable workflow.
 *
 * The checkpoint retains exact bounded adapter output as untrusted dependency data
 * and the original verifier receipt for every independently verified step. A
 * successful step without a receipt is rejected; decoded receipts are rebound to
 * the plan's exact instruction and output hashes before they can be reused.
 */
object WorkflowCheckpointCodec {
    private const val SCHEMA_VERSION = 2
    private const val MAX_CHECKPOINT_CHARS = 160_000
    private const val MAX_PLAN_JSON_CHARS = 16_000
    private const val MAX_STEP_OUTPUT_CHARS = 4_000
    private const val MAX_STEP_MESSAGE_CHARS = 2_000
    private const val MAX_STEPS = 20

    private val receiptKeys = setOf(
        "task_id",
        "skill_id",
        "sensitivity",
        "execution_nonce",
        "verifier_id",
        "verifier_version",
        "artifact_id",
        "artifact_sha256",
        "evidence_reference",
        "input_sha256",
        "output_sha256",
        "verified_at_epoch_millis"
    )

    // Schema-v2 checkpoints created before sensitivity was added remain readable.
    private val legacyReceiptKeys = receiptKeys - "sensitivity"

    fun encode(plan: WorkflowPlan, completedSteps: List<WorkflowStepResult>): String {
        require(plan.id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Workflow ID is invalid." }
        require(plan.title.isNotBlank() && plan.title.length <= 160) { "Workflow title is invalid." }
        require(plan.steps.size in 1..MAX_STEPS) { "Workflow step count is invalid." }
        val planIds = plan.steps.associateBy { it.id }
        require(planIds.size == plan.steps.size) { "Workflow contains duplicate step IDs." }
        require(plan.steps.all { it.id.matches(Regex("[A-Za-z0-9._-]{1,64}")) }) {
            "Workflow contains an invalid step ID."
        }

        val stepsJson = JSONArray()
        plan.steps.forEach { step ->
            stepsJson.put(
                JSONObject()
                    .put("id", step.id)
                    .put("skill_id", step.skillId)
                    .put("instruction", step.instruction)
                    .put("depends_on", JSONArray(step.dependsOn))
                    .put("action_kind", step.actionKind.name)
            )
        }
        require(stepsJson.toString().length <= MAX_PLAN_JSON_CHARS) {
            "Workflow plan exceeds the supported checkpoint size."
        }

        val completedById = completedSteps.associateBy { it.stepId }
        require(completedById.size == completedSteps.size) {
            "Checkpoint contains duplicate completed steps."
        }
        completedSteps.forEach { result ->
            require(result.status in setOf(
                WorkflowStepStatus.SUCCEEDED,
                WorkflowStepStatus.EXECUTED_UNVERIFIED
            )) {
                "Only completed execution results can be stored in a workflow checkpoint."
            }
            val spec = planIds[result.stepId]
                ?: throw IllegalArgumentException("Checkpoint references an unknown step: ${result.stepId}.")
            require(spec.skillId == result.skillId) {
                "Checkpoint specialist does not match the workflow plan."
            }
            require(spec.dependsOn.all { it in completedById }) {
                "Checkpoint cannot mark ${result.stepId} complete before all dependencies are complete."
            }
            require(result.message.length <= MAX_STEP_MESSAGE_CHARS) {
                "Workflow step message exceeds the checkpoint size limit."
            }
            val taskResult = requireNotNull(result.taskResult) {
                "A resumable step must retain its original host task result."
            }
            require(taskResult.taskId == "${plan.id}.${result.stepId}") {
                "Checkpoint task identity does not match the workflow step."
            }
            require(taskResult.message.length <= MAX_STEP_MESSAGE_CHARS) {
                "Workflow task message exceeds the checkpoint size limit."
            }
            val output = requireNotNull(taskResult.output) {
                "Checkpoint is missing the exact adapter output."
            }
            require(output.length <= MAX_STEP_OUTPUT_CHARS) {
                "Workflow step output exceeds the checkpoint size limit."
            }

            when (result.status) {
                WorkflowStepStatus.SUCCEEDED -> {
                    require(taskResult.status == TaskStatus.SUCCEEDED) {
                        "A verified step must retain a successful host task status."
                    }
                    val receipt = requireNotNull(taskResult.verificationReceipt) {
                        "A verified step cannot be checkpointed without its independent verifier receipt."
                    }
                    validateReceipt(spec, taskResult.taskId, output, receipt)
                }
                WorkflowStepStatus.EXECUTED_UNVERIFIED -> {
                    require(
                        taskResult.status == TaskStatus.SUCCEEDED_UNVERIFIED &&
                            taskResult.verificationReceipt == null
                    ) {
                        "An unverified step cannot be stored as verified or carry a verifier receipt."
                    }
                }
                else -> error("Unreachable workflow checkpoint state.")
            }
        }

        val completedJson = JSONArray()
        completedSteps.forEach { result ->
            val taskResult = requireNotNull(result.taskResult)
            val receiptJson = taskResult.verificationReceipt?.let(::encodeReceipt) ?: JSONObject.NULL
            completedJson.put(
                JSONObject()
                    .put("id", result.stepId)
                    .put("skill_id", result.skillId)
                    .put("status", result.status.name)
                    .put("message", result.message)
                    .put(
                        "task_result",
                        JSONObject()
                            .put("task_id", taskResult.taskId)
                            .put("status", taskResult.status.name)
                            .put("message", taskResult.message)
                            .put("output", taskResult.output)
                            .put("verification_receipt", receiptJson)
                    )
            )
        }
        val encoded = JSONObject()
            .put("schema_version", SCHEMA_VERSION)
            .put(
                "plan",
                JSONObject()
                    .put("workflow_id", plan.id)
                    .put("title", plan.title)
                    .put("steps", stepsJson)
            )
            .put("completed_steps", completedJson)
            .toString()
        require(encoded.length <= MAX_CHECKPOINT_CHARS) {
            "Workflow checkpoint exceeds the supported storage limit."
        }
        return encoded
    }

    fun decode(encoded: String, allowedSkillIds: Set<String>): WorkflowCheckpoint {
        require(encoded.isNotBlank() && encoded.length <= MAX_CHECKPOINT_CHARS) {
            "Workflow checkpoint is empty or too large."
        }
        val root = JSONObject(encoded)
        require(keys(root) == setOf("schema_version", "plan", "completed_steps")) {
            "Workflow checkpoint contains unsupported fields."
        }
        require(root.optInt("schema_version", -1) == SCHEMA_VERSION) {
            "Workflow checkpoint version is not supported."
        }

        val planJson = root.getJSONObject("plan")
        val parsed = WorkflowPlanParser.parse(
            WorkflowPlanParser.START + planJson.toString() + WorkflowPlanParser.END,
            allowedSkillIds
        )
        val plan = parsed.plan ?: throw IllegalArgumentException(
            parsed.warning ?: "Saved workflow plan failed validation."
        )
        val byId = plan.steps.associateBy { it.id }
        val completedArray = root.getJSONArray("completed_steps")
        require(completedArray.length() <= plan.steps.size) {
            "Workflow checkpoint contains more completed steps than the plan."
        }
        val completed = mutableListOf<WorkflowStepResult>()
        val seen = mutableSetOf<String>()
        for (index in 0 until completedArray.length()) {
            val item = completedArray.optJSONObject(index)
                ?: throw IllegalArgumentException("Completed checkpoint entry ${index} is invalid.")
            require(keys(item) == setOf("id", "skill_id", "status", "message", "task_result")) {
                "Completed checkpoint entry contains unsupported fields."
            }
            val id = item.optString("id").trim()
            val skillId = item.optString("skill_id").trim()
            val message = item.optString("message")
            require(message.length <= MAX_STEP_MESSAGE_CHARS) {
                "Workflow step message exceeds the checkpoint size limit."
            }
            require(seen.add(id)) { "Workflow checkpoint repeats a completed step." }
            val spec = byId[id]
                ?: throw IllegalArgumentException("Workflow checkpoint references unknown step $id.")
            require(spec.skillId == skillId) {
                "Workflow checkpoint specialist does not match step $id."
            }
            val stepStatus = WorkflowStepStatus.valueOf(item.getString("status"))
            require(stepStatus in setOf(
                WorkflowStepStatus.SUCCEEDED,
                WorkflowStepStatus.EXECUTED_UNVERIFIED
            )) {
                "Workflow checkpoint contains a non-completed step."
            }

            val taskJson = item.getJSONObject("task_result")
            require(keys(taskJson) == setOf(
                "task_id", "status", "message", "output", "verification_receipt"
            )) {
                "Workflow checkpoint task result contains unsupported fields."
            }
            val taskId = taskJson.getString("task_id")
            require(taskId == "${plan.id}.$id") {
                "Workflow checkpoint task identity does not match step $id."
            }
            val taskMessage = taskJson.getString("message")
            require(taskMessage.length <= MAX_STEP_MESSAGE_CHARS) {
                "Workflow task message exceeds the checkpoint size limit."
            }
            val output = taskJson.getString("output")
            require(output.length <= MAX_STEP_OUTPUT_CHARS) {
                "Workflow checkpoint output is too long."
            }
            val taskStatus = TaskStatus.valueOf(taskJson.getString("status"))
            val receiptValue = taskJson.get("verification_receipt")
            val receipt = if (receiptValue == JSONObject.NULL) {
                null
            } else {
                val receiptJson = receiptValue as? JSONObject
                    ?: throw IllegalArgumentException("Workflow verifier receipt is malformed.")
                require(keys(receiptJson) == receiptKeys || keys(receiptJson) == legacyReceiptKeys) {
                    "Workflow verifier receipt contains unsupported fields."
                }
                decodeReceipt(receiptJson)
            }

            when (stepStatus) {
                WorkflowStepStatus.SUCCEEDED -> {
                    require(taskStatus == TaskStatus.SUCCEEDED && receipt != null) {
                        "A verified workflow step is missing its successful task result or verifier receipt."
                    }
                    validateReceipt(spec, taskId, output, receipt)
                }
                WorkflowStepStatus.EXECUTED_UNVERIFIED -> {
                    require(taskStatus == TaskStatus.SUCCEEDED_UNVERIFIED && receipt == null) {
                        "An unverified workflow step cannot contain a successful verifier receipt."
                    }
                }
                else -> error("Unreachable workflow checkpoint state.")
            }
            completed += WorkflowStepResult(
                stepId = id,
                skillId = skillId,
                status = stepStatus,
                message = message,
                taskResult = BrainTaskResult(
                    taskId = taskId,
                    status = taskStatus,
                    message = taskMessage,
                    output = output,
                    verificationReceipt = receipt
                )
            )
        }

        val completedIds = completed.map { it.stepId }.toSet()
        completed.forEach { result ->
            val spec = byId.getValue(result.stepId)
            require(spec.dependsOn.all { it in completedIds }) {
                "Workflow checkpoint is not dependency-complete at step ${result.stepId}."
            }
        }
        return WorkflowCheckpoint(plan, completed)
    }

    private fun validateReceipt(
        spec: WorkflowStepSpec,
        taskId: String,
        output: String,
        receipt: SkillVerificationReceipt
    ) {
        require(receipt.taskId == taskId && receipt.skillId == spec.skillId) {
            "Verifier receipt does not belong to the checkpointed workflow step."
        }
        require(receipt.verifiedAtEpochMillis > 0L &&
            receipt.verifiedAtEpochMillis <= System.currentTimeMillis() + 30_000L
        ) {
            "Verifier receipt timestamp is invalid."
        }
        val task = BrainTask(
            id = taskId,
            instruction = spec.instruction,
            skillId = spec.skillId,
            actionKind = spec.actionKind,
            executionNonce = receipt.executionNonce
        )
        require(receipt.matches(
            task,
            output,
            nowEpochMillis = receipt.verifiedAtEpochMillis
        )) {
            "Verifier receipt does not match the exact workflow input or output."
        }
    }

    private fun encodeReceipt(receipt: SkillVerificationReceipt): JSONObject =
        JSONObject()
            .put("task_id", receipt.taskId)
            .put("skill_id", receipt.skillId)
            .put("sensitivity", receipt.sensitivity.name)
            .put("execution_nonce", receipt.executionNonce)
            .put("verifier_id", receipt.verifierId)
            .put("verifier_version", receipt.verifierVersion)
            .put("artifact_id", receipt.artifactId)
            .put("artifact_sha256", receipt.artifactSha256)
            .put("evidence_reference", receipt.evidenceReference)
            .put("input_sha256", receipt.inputSha256)
            .put("output_sha256", receipt.outputSha256)
            .put("verified_at_epoch_millis", receipt.verifiedAtEpochMillis)

    private fun decodeReceipt(json: JSONObject) = SkillVerificationReceipt(
        taskId = json.getString("task_id"),
        skillId = json.getString("skill_id"),
        sensitivity = json.optString("sensitivity").takeIf { it.isNotBlank() }?.let(DataSensitivity::valueOf)
            ?: DataSensitivity.PERSONAL,
        executionNonce = json.getString("execution_nonce"),
        verifierId = json.getString("verifier_id"),
        verifierVersion = json.getString("verifier_version"),
        artifactId = json.getString("artifact_id"),
        artifactSha256 = json.getString("artifact_sha256"),
        evidenceReference = json.getString("evidence_reference"),
        inputSha256 = json.getString("input_sha256"),
        outputSha256 = json.getString("output_sha256"),
        verifiedAtEpochMillis = json.getLong("verified_at_epoch_millis")
    )

    private fun keys(json: JSONObject): Set<String> {
        val result = mutableSetOf<String>()
        val iterator = json.keys()
        while (iterator.hasNext()) result += iterator.next()
        return result
    }
}
