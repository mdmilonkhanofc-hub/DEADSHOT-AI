package com.deadshot.ai.core.execution

import com.deadshot.ai.core.brain.LocalCommand
import com.deadshot.ai.core.brain.LocalCommandParser
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.data.LocalNoteRepository
import com.deadshot.ai.core.data.TaskReceiptDao
import com.deadshot.ai.core.data.TaskReceiptEntity
import com.deadshot.ai.core.mission.MissionPlan
import com.deadshot.ai.core.mission.MissionRuntime
import com.deadshot.ai.core.mission.MissionSideEffect
import com.deadshot.ai.core.mission.MissionState
import com.deadshot.ai.core.mission.MissionStepSpec
import com.deadshot.ai.core.mission.MissionStepState
import com.deadshot.ai.core.skills.SkillExecutionRequest
import com.deadshot.ai.core.skills.SkillExecutionStatus
import com.deadshot.ai.core.skills.ExecutableSkillRegistry
import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.core.device.DeviceOwnerCommandExecutor
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID

data class ExecutionReply(
    val text: String,
    val verified: Boolean = false,
    val taskId: String? = null,
    val requiresModel: Boolean = false
)

class ExecutionController(
    private val parser: LocalCommandParser,
    private val registry: CapabilityRegistry,
    private val policy: SentinelPolicyGateway,
    private val notes: LocalNoteRepository,
    private val receipts: TaskReceiptDao,
    private val missions: MissionRuntime,
    private val skills: ExecutableSkillRegistry,
    private val deviceCommands: DeviceOwnerCommandExecutor? = null
) {
    suspend fun handle(input: String, network: ConnectivityState): ExecutionReply {
        // Device actions are dispatched only from an exact owner-authored allowlisted phrase.
        // Model-generated text and inferred plans never enter this command boundary.
        deviceCommands?.execute(input)?.let { result ->
            return ExecutionReply(
                text = result.message,
                verified = false
            )
        }
        return when (val command = parser.parse(input)) {
            is LocalCommand.CreateNote -> {
                val content = command.content
                    ?: return ExecutionReply("নোটের লেখাটি দিন। উদাহরণ: “নোট তৈরি করো: কাল বিদ্যুৎ বিল দিতে হবে।”")
                createNote(content, network)
            }
            LocalCommand.Help -> ExecutionReply(
                "এই build-এ যাচাইকৃত local note action উপলভ্য। “নোট তৈরি করো: আগামীকাল বাজার করতে হবে।” বলে পরীক্ষা করুন।"
            )
            LocalCommand.Unknown -> ExecutionReply(
                text = "",
                requiresModel = true
            )
        }
    }

    private suspend fun createNote(content: String, network: ConnectivityState): ExecutionReply {
        val capability = registry.find("notes.create")
            ?: return ExecutionReply("নোট তৈরির capability নিবন্ধিত নেই।")
        if (capability.offlineBehavior != OfflineBehavior.FULL_LOCAL || !policy.allows(capability)) {
            return ExecutionReply("নিরাপত্তা নীতির কারণে নোট তৈরির কাজটি অনুমোদিত হয়নি।")
        }

        val taskId = UUID.randomUUID().toString()
        val missionId = "mission-" + taskId
        val payloadHash = sha256(content)
        var mission = missions.create(
            MissionPlan(
                missionId = missionId,
                goal = "Create and independently verify a local note.",
                planVersion = "1.0.0",
                steps = listOf(
                    MissionStepSpec(
                        id = "note.create",
                        capabilityId = capability.id,
                        sideEffect = MissionSideEffect.LOCAL_IDEMPOTENT,
                        idempotencyKey = taskId,
                        payloadHash = payloadHash,
                        resourceLocks = setOf("local-notes")
                    )
                ),
                expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            )
        )

        try {
            mission = missions.transition(missionId, mission.sequence, MissionState.CLASSIFIED)
            mission = missions.transition(missionId, mission.sequence, MissionState.PLANNED)
            mission = missions.transition(missionId, mission.sequence, MissionState.PREFLIGHT)
            mission = missions.transition(missionId, mission.sequence, MissionState.RUNNING)
            mission = missions.updateStep(missionId, mission.sequence, "note.create", MissionStepState.RUNNING)

            val skillResult = skills.execute(
                SkillExecutionRequest(taskId, capability.id, content, network)
            )
            val artifactId = skillResult.artifactId
            val readBack = artifactId?.let { notes.findById(it) }
            val verified = skillResult.status == SkillExecutionStatus.SUCCEEDED &&
                skillResult.verified && readBack != null &&
                readBack.id == artifactId && readBack.content == content

            mission = missions.transition(missionId, mission.sequence, MissionState.VERIFYING)
            val evidence = if (verified) {
                skillResult.evidenceReference!!
            } else {
                "independent-readback-mismatch:note:" + (artifactId ?: "no-artifact") + ":" + payloadHash
            }

            if (verified) {
                mission = missions.updateStep(
                    missionId, mission.sequence, "note.create", MissionStepState.VERIFIED, evidence
                )
                receipts.insert(
                    TaskReceiptEntity(taskId, capability.id, "VERIFIED", evidence, System.currentTimeMillis())
                )
                mission = missions.transition(
                    missionId, mission.sequence, MissionState.COMPLETED, evidenceReference = evidence
                )
                return ExecutionReply(
                    "নোটটি ফোনে সংরক্ষণ করেছি এবং database থেকে আবার পড়ে মিলিয়ে দেখেছি:\n\n" + content,
                    verified = true,
                    taskId = taskId
                )
            }

            mission = missions.updateStep(
                missionId, mission.sequence, "note.create", MissionStepState.FAILED, evidence
            )
            receipts.insert(
                TaskReceiptEntity(taskId, capability.id, "VERIFICATION_FAILED", evidence, System.currentTimeMillis())
            )
            missions.transition(missionId, mission.sequence, MissionState.FAILED, evidenceReference = evidence)
            return ExecutionReply(
                "নোট সংরক্ষণের পর যাচাই মেলেনি। কাজটি সম্পন্ন বলে চিহ্নিত করিনি।",
                verified = false,
                taskId = taskId
            )
        } catch (failure: Exception) {
            val cancelled = failure is CancellationException
            val evidence = if (cancelled) {
                "execution-cancelled:side-effect-may-require-reconciliation"
            } else {
                "execution-error:" + failure.javaClass.simpleName
            }
            // Cancellation has already cancelled the caller's Job. Persist the terminal
            // mission state in a NonCancellable context so the journal is not left RUNNING.
            withContext(NonCancellable) {
                runCatching {
                    val current = missions.find(missionId)
                    if (current != null && current.state in setOf(MissionState.RUNNING, MissionState.VERIFYING)) {
                        val step = current.steps.firstOrNull { it.id == "note.create" }
                        var latest = current
                        if (step != null && step.state in setOf(
                                MissionStepState.PENDING,
                                MissionStepState.RUNNING,
                                MissionStepState.AWAITING_APPROVAL
                            )) {
                            latest = missions.updateStep(
                                missionId,
                                latest.sequence,
                                "note.create",
                                if (cancelled) MissionStepState.CANCELLED else MissionStepState.FAILED,
                                evidence
                            )
                        }
                        val afterStep = missions.find(missionId) ?: latest
                        missions.transition(
                            missionId,
                            afterStep.sequence,
                            if (cancelled) MissionState.CANCELLED else MissionState.FAILED,
                            evidenceReference = evidence
                        )
                    }
                }
            }
            // Never convert owner cancellation into a normal failure response.
            // The caller owns cancellation and must be allowed to stop its job.
            throw failure
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
