package com.deadshot.ai.core.mission

import android.content.Context
import com.deadshot.ai.core.agent.AgentDelegationOrchestrator
import com.deadshot.ai.core.agent.AgentDelegationPlan
import com.deadshot.ai.core.agent.AgentDelegationReport
import com.deadshot.ai.core.agent.AgentExecutionStatus
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class MissionState {
    RECEIVED, CLASSIFIED, PLANNED, PREFLIGHT, AWAITING_APPROVAL, RUNNING,
    VERIFYING, PAUSED, COMPLETED, FAILED, BLOCKED, CANCELLED
}
enum class MissionStepState { PENDING, RUNNING, AWAITING_APPROVAL, VERIFIED, FAILED, BLOCKED, CANCELLED }
enum class MissionSideEffect { NONE, LOCAL_IDEMPOTENT, EXTERNAL_IDEMPOTENT, EXTERNAL_NON_IDEMPOTENT }

data class MissionStepSpec(
    val id: String,
    val capabilityId: String,
    val dependencies: List<String> = emptyList(),
    val sideEffect: MissionSideEffect = MissionSideEffect.NONE,
    val idempotencyKey: String? = null,
    val payloadHash: String? = null,
    val resourceLocks: Set<String> = emptySet()
)

data class MissionPlan(
    val missionId: String,
    val goal: String,
    val planVersion: String,
    val steps: List<MissionStepSpec>,
    val expiresAt: Long
)

data class MissionStepSnapshot(
    val id: String,
    val capabilityId: String,
    val dependencies: List<String>,
    val sideEffect: MissionSideEffect,
    val idempotencyKey: String?,
    val payloadHash: String?,
    val resourceLocks: Set<String>,
    val state: MissionStepState = MissionStepState.PENDING,
    val evidenceReference: String? = null,
    val updatedAt: Long
)

data class MissionApprovalRequest(
    val approvalId: String,
    val stepId: String,
    val payloadHash: String,
    val permissionScope: String,
    val expiresAt: Long
)

data class MissionApprovalGrant(
    val approvalId: String,
    val missionId: String,
    val stepId: String,
    val payloadHash: String,
    val permissionScope: String,
    val expiresAt: Long,
    val ownerConfirmed: Boolean,
    val proof: String
)

fun interface MissionApprovalVerifier {
    fun verifies(grant: MissionApprovalGrant): Boolean
}

object DenyAllMissionApprovalVerifier : MissionApprovalVerifier {
    override fun verifies(grant: MissionApprovalGrant): Boolean = false
}

data class MissionRecord(
    val missionId: String,
    val goal: String,
    val planVersion: String,
    val state: MissionState,
    val steps: List<MissionStepSnapshot>,
    val approvalIds: List<String>,
    val pendingApproval: MissionApprovalRequest?,
    val evidenceReferences: List<String>,
    val sequence: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val expiresAt: Long
)

data class AgentMissionExecution(
    val mission: MissionRecord,
    val delegation: AgentDelegationReport
)

object MissionPlanValidator {
    fun topologicalOrder(plan: MissionPlan): List<MissionStepSpec> {
        require(plan.missionId.matches(Regex("[A-Za-z0-9._-]{4,96}"))) { "Mission ID is invalid." }
        require(plan.goal.isNotBlank() && plan.goal.length <= 8_000) { "Mission goal is empty or too long." }
        require(plan.planVersion.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Mission plan version is invalid." }
        require(plan.steps.isNotEmpty() && plan.steps.size <= 256) { "Mission step count is outside the supported range." }
        require(plan.expiresAt > System.currentTimeMillis()) { "Mission expiry must be in the future." }
        val ids = plan.steps.map { it.id }
        require(ids.all { it.matches(Regex("[A-Za-z0-9._-]{1,96}")) }) { "Mission step ID is invalid." }
        require(ids.distinct().size == ids.size) { "Mission contains duplicate step IDs." }
        val byId = plan.steps.associateBy { it.id }
        plan.steps.forEach { step ->
            require(step.capabilityId.matches(Regex("[a-z][a-z0-9]*([.][a-z0-9]+)+"))) { "Invalid capability ID." }
            require(step.dependencies.distinct().size == step.dependencies.size) { "Duplicate step dependency." }
            require(step.dependencies.none { it == step.id } && step.dependencies.all { it in byId }) {
                "Unknown or self-referencing mission dependency."
            }
            if (step.sideEffect == MissionSideEffect.EXTERNAL_NON_IDEMPOTENT) {
                require(!step.idempotencyKey.isNullOrBlank() && !step.payloadHash.isNullOrBlank()) {
                    "Non-idempotent external steps require an idempotency key and payload hash."
                }
            }
            require(step.resourceLocks.none { it.isBlank() }) { "Resource lock IDs cannot be blank." }
        }
        val remaining = plan.steps.toMutableList()
        val complete = mutableSetOf<String>()
        val ordered = mutableListOf<MissionStepSpec>()
        while (remaining.isNotEmpty()) {
            val ready = remaining.filter { it.dependencies.all(complete::contains) }
            require(ready.isNotEmpty()) { "Mission dependency graph contains a cycle." }
            ready.forEach { ordered += it; complete += it.id; remaining.remove(it) }
        }
        return ordered
    }
}

object MissionStateTransitions {
    private val allowed = mapOf(
        MissionState.RECEIVED to setOf(MissionState.CLASSIFIED, MissionState.BLOCKED, MissionState.CANCELLED),
        MissionState.CLASSIFIED to setOf(MissionState.PLANNED, MissionState.BLOCKED, MissionState.CANCELLED),
        MissionState.PLANNED to setOf(MissionState.PREFLIGHT, MissionState.PAUSED, MissionState.CANCELLED),
        MissionState.PREFLIGHT to setOf(MissionState.AWAITING_APPROVAL, MissionState.RUNNING, MissionState.BLOCKED, MissionState.CANCELLED),
        MissionState.AWAITING_APPROVAL to setOf(MissionState.RUNNING, MissionState.PAUSED, MissionState.BLOCKED, MissionState.CANCELLED),
        MissionState.RUNNING to setOf(MissionState.VERIFYING, MissionState.PAUSED, MissionState.FAILED, MissionState.BLOCKED, MissionState.CANCELLED),
        MissionState.VERIFYING to setOf(MissionState.COMPLETED, MissionState.FAILED, MissionState.PAUSED, MissionState.CANCELLED),
        MissionState.PAUSED to setOf(MissionState.PREFLIGHT, MissionState.RUNNING, MissionState.CANCELLED, MissionState.BLOCKED),
        MissionState.COMPLETED to emptySet(),
        MissionState.FAILED to emptySet(),
        MissionState.BLOCKED to emptySet(),
        MissionState.CANCELLED to emptySet()
    )
    fun allows(from: MissionState, to: MissionState): Boolean = to in allowed[from].orEmpty()
}

/**
 * Centralizes step-state transitions so a step cannot resume from approval without
 * the mission-level owner grant being verified first.
 */
/**
 * Pausing a mission must not discard or bypass a pending owner approval.
 * Any path into RUNNING while an approval is pending must validate the exact grant.
 */
object MissionApprovalTransitionPolicy {
    fun requiresVerifiedGrant(
        currentState: MissionState,
        nextState: MissionState,
        hasPendingApproval: Boolean
    ): Boolean = nextState == MissionState.RUNNING &&
        (currentState == MissionState.AWAITING_APPROVAL || hasPendingApproval)
}

object MissionStepTransitionPolicy {
    private val allowed = mapOf(
        MissionStepState.PENDING to setOf(MissionStepState.RUNNING, MissionStepState.BLOCKED, MissionStepState.CANCELLED),
        MissionStepState.RUNNING to setOf(MissionStepState.VERIFIED, MissionStepState.FAILED, MissionStepState.BLOCKED, MissionStepState.CANCELLED),
        MissionStepState.AWAITING_APPROVAL to setOf(MissionStepState.BLOCKED, MissionStepState.CANCELLED),
        MissionStepState.VERIFIED to emptySet(),
        MissionStepState.FAILED to emptySet(),
        MissionStepState.BLOCKED to emptySet(),
        MissionStepState.CANCELLED to emptySet()
    )

    fun allows(
        missionState: MissionState,
        step: MissionStepSnapshot,
        next: MissionStepState,
        pendingApprovalStepId: String?
    ): Boolean {
        if (next == MissionStepState.AWAITING_APPROVAL) {
            return missionState == MissionState.AWAITING_APPROVAL &&
                pendingApprovalStepId == step.id &&
                step.state in setOf(MissionStepState.PENDING, MissionStepState.RUNNING)
        }
        // Resumption is performed atomically by MissionRuntime.transition only after
        // the exact owner grant has passed MissionApprovalVerifier.
        if (step.state == MissionStepState.AWAITING_APPROVAL && next == MissionStepState.RUNNING) {
            return false
        }
        return missionState in setOf(MissionState.RUNNING, MissionState.VERIFYING) &&
            next in allowed[step.state].orEmpty()
    }
}

/**
 * A mission is complete only when every planned step has a terminal independent
 * verification receipt. Empty or partially verified plans are never complete.
 */
object MissionCompletionPolicy {
    fun canComplete(steps: List<MissionStepSnapshot>): Boolean =
        steps.isNotEmpty() && steps.all { step ->
            step.state == MissionStepState.VERIFIED && !step.evidenceReference.isNullOrBlank()
        }
}

class EncryptedMissionJournal(context: Context) {
    private val file = File(context.applicationContext.filesDir, "secure/missions.v1")
    private val alias = "deadshot.mission-journal.v1"
    private val mutex = Mutex()

    suspend fun insert(record: MissionRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            require(!records.has(record.missionId)) { "Mission already exists." }
            records.put(record.missionId, encode(record))
            writeAll(records)
        }
    }

    suspend fun mutate(
        missionId: String,
        expectedSequence: Long,
        transform: (MissionRecord) -> MissionRecord
    ): MissionRecord = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            val current = records.optJSONObject(missionId)?.let(::decode) ?: error("Mission not found.")
            require(current.sequence == expectedSequence) { "Mission changed; refresh before applying this update." }
            val updated = transform(current)
            require(updated.missionId == current.missionId && updated.sequence == current.sequence + 1L) {
                "Mission update must preserve identity and advance sequence exactly once."
            }
            records.put(missionId, encode(updated))
            writeAll(records)
            updated
        }
    }

    suspend fun find(missionId: String): MissionRecord? = withContext(Dispatchers.IO) {
        mutex.withLock { readAll().optJSONObject(missionId)?.let(::decode) }
    }

    suspend fun list(): List<MissionRecord> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            records.keys().asSequence().mapNotNull { key -> records.optJSONObject(key)?.let(::decode) }
                .sortedByDescending { it.updatedAt }.toList()
        }
    }

    suspend fun delete(missionId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val records = readAll()
            records.remove(missionId)
            writeAll(records)
        }
    }

    private fun readAll(): JSONObject {
        if (!file.exists()) return JSONObject()
        val bytes = file.readBytes()
        require(bytes.size > 30 && bytes[0].toInt() == FORMAT_VERSION) { "Mission journal format is invalid." }
        val buffer = ByteBuffer.wrap(bytes)
        buffer.get()
        val ivLength = buffer.get().toInt() and 0xff
        require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) { "Mission journal is truncated." }
        val iv = ByteArray(ivLength).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, iv))
        return JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
    }

    private fun writeAll(records: JSONObject) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(records.toString().toByteArray(Charsets.UTF_8))
        val bytes = ByteBuffer.allocate(2 + iv.size + ciphertext.size)
            .put(FORMAT_VERSION.toByte()).put(iv.size.toByte()).put(iv).put(ciphertext).array()
        val parent = file.parentFile ?: error("Mission journal directory is unavailable.")
        if (!parent.exists() && !parent.mkdirs()) error("Mission journal directory could not be created.")
        val temporary = File(parent, file.name + ".tmp")
        FileOutputStream(temporary).use { stream -> stream.write(bytes); stream.fd.sync() }
        try { Os.rename(temporary.absolutePath, file.absolutePath) }
        catch (failure: Exception) { temporary.delete(); throw failure }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Keystore key for the existing mission journal is missing; refusing to replace it."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(record: MissionRecord) = JSONObject().apply {
        put("missionId", record.missionId)
        put("goal", record.goal)
        put("planVersion", record.planVersion)
        put("state", record.state.name)
        put("sequence", record.sequence)
        put("createdAt", record.createdAt)
        put("updatedAt", record.updatedAt)
        put("expiresAt", record.expiresAt)
        put("approvalIds", JSONArray(record.approvalIds))
        put("pendingApproval", record.pendingApproval?.let { request ->
            JSONObject().apply {
                put("approvalId", request.approvalId)
                put("stepId", request.stepId)
                put("payloadHash", request.payloadHash)
                put("permissionScope", request.permissionScope)
                put("expiresAt", request.expiresAt)
            }
        })
        put("evidenceReferences", JSONArray(record.evidenceReferences))
        put("steps", JSONArray().apply {
            record.steps.forEach { step ->
                put(JSONObject().apply {
                    put("id", step.id); put("capabilityId", step.capabilityId)
                    put("dependencies", JSONArray(step.dependencies))
                    put("sideEffect", step.sideEffect.name)
                    put("idempotencyKey", step.idempotencyKey)
                    put("payloadHash", step.payloadHash)
                    put("resourceLocks", JSONArray(step.resourceLocks.toList()))
                    put("state", step.state.name)
                    put("evidenceReference", step.evidenceReference)
                    put("updatedAt", step.updatedAt)
                })
            }
        })
    }

    private fun decode(json: JSONObject): MissionRecord {
        val steps = json.optJSONArray("steps") ?: JSONArray()
        val approvalIds = json.optJSONArray("approvalIds") ?: JSONArray()
        val evidence = json.optJSONArray("evidenceReferences") ?: JSONArray()
        return MissionRecord(
            missionId = json.getString("missionId"),
            goal = json.getString("goal"),
            planVersion = json.getString("planVersion"),
            state = MissionState.valueOf(json.getString("state")),
            steps = (0 until steps.length()).map { index ->
                val item = steps.getJSONObject(index)
                val deps = item.optJSONArray("dependencies") ?: JSONArray()
                val locks = item.optJSONArray("resourceLocks") ?: JSONArray()
                MissionStepSnapshot(
                    id = item.getString("id"), capabilityId = item.getString("capabilityId"),
                    dependencies = (0 until deps.length()).map { deps.getString(it) },
                    sideEffect = MissionSideEffect.valueOf(item.getString("sideEffect")),
                    idempotencyKey = item.optString("idempotencyKey").takeIf(String::isNotBlank),
                    payloadHash = item.optString("payloadHash").takeIf(String::isNotBlank),
                    resourceLocks = (0 until locks.length()).map { locks.getString(it) }.toSet(),
                    state = MissionStepState.valueOf(item.getString("state")),
                    evidenceReference = item.optString("evidenceReference").takeIf(String::isNotBlank),
                    updatedAt = item.getLong("updatedAt")
                )
            },
            approvalIds = (0 until approvalIds.length()).map { approvalIds.getString(it) },
            pendingApproval = json.optJSONObject("pendingApproval")?.let { request ->
                MissionApprovalRequest(
                    approvalId = request.getString("approvalId"),
                    stepId = request.getString("stepId"),
                    payloadHash = request.getString("payloadHash"),
                    permissionScope = request.getString("permissionScope"),
                    expiresAt = request.getLong("expiresAt")
                )
            },
            evidenceReferences = (0 until evidence.length()).map { evidence.getString(it) },
            sequence = json.getLong("sequence"),
            createdAt = json.getLong("createdAt"),
            updatedAt = json.getLong("updatedAt"),
            expiresAt = json.getLong("expiresAt")
        )
    }

    companion object {
        private const val FORMAT_VERSION = 1
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Durable mission ledger with optimistic sequence checks and explicit transition validation. */
class MissionRuntime(
    private val journal: EncryptedMissionJournal,
    private val approvalVerifier: MissionApprovalVerifier = DenyAllMissionApprovalVerifier,
    private val agentDelegationOrchestrator: AgentDelegationOrchestrator? = null
) {
    suspend fun create(plan: MissionPlan): MissionRecord {
        val ordered = MissionPlanValidator.topologicalOrder(plan)
        val now = System.currentTimeMillis()
        val record = MissionRecord(
            missionId = plan.missionId,
            goal = plan.goal,
            planVersion = plan.planVersion,
            state = MissionState.RECEIVED,
            steps = ordered.map { step ->
                MissionStepSnapshot(
                    id = step.id, capabilityId = step.capabilityId, dependencies = step.dependencies,
                    sideEffect = step.sideEffect, idempotencyKey = step.idempotencyKey,
                    payloadHash = step.payloadHash, resourceLocks = step.resourceLocks,
                    updatedAt = now
                )
            },
            approvalIds = emptyList(), pendingApproval = null, evidenceReferences = emptyList(),
            sequence = 0L, createdAt = now, updatedAt = now, expiresAt = plan.expiresAt
        )
        journal.insert(record)
        return record
    }

    /**
     * Runs an Agent dependency graph inside the durable mission state machine.
     * A step becomes VERIFIED only after a receipt is bound to its exact task.
     */
    suspend fun executeAgentDelegation(
        plan: AgentDelegationPlan,
        planVersion: String = "1.0.0",
        lifetimeMillis: Long = DEFAULT_AGENT_MISSION_LIFETIME_MS
    ): AgentMissionExecution {
        val delegator = requireNotNull(agentDelegationOrchestrator) {
            "The six-Agent delegation runtime is not registered in this MissionRuntime."
        }
        AgentDelegationOrchestrator.validate(plan)
        require(planVersion.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+")))
        require(lifetimeMillis in 60_000L..24L * 60L * 60L * 1_000L)
        val now = System.currentTimeMillis()
        val goal = plan.steps.joinToString("\\n") { step ->
            "Task " + step.task.id + " (" + step.task.roleId + "): " +
                step.task.instruction.take(240)
        }.take(8_000)
        val missionPlan = MissionPlan(
            missionId = plan.missionId,
            goal = goal,
            planVersion = planVersion,
            steps = plan.steps.map { step ->
                MissionStepSpec(
                    id = step.task.id,
                    capabilityId = "agent.delegation",
                    dependencies = step.dependsOnTaskIds.toList()
                )
            },
            expiresAt = Math.addExact(now, lifetimeMillis)
        )
        val orderedSteps = MissionPlanValidator.topologicalOrder(missionPlan)
        var record = create(missionPlan)
        record = transition(record.missionId, record.sequence, MissionState.CLASSIFIED)
        record = transition(record.missionId, record.sequence, MissionState.PLANNED)
        record = transition(record.missionId, record.sequence, MissionState.PREFLIGHT)
        record = transition(record.missionId, record.sequence, MissionState.RUNNING)

        val report = try {
            delegator.execute(plan)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val failed = transition(
                record.missionId,
                record.sequence,
                MissionState.FAILED,
                evidenceReference = "agent-delegation-error:" + failure.javaClass.simpleName
            )
            return AgentMissionExecution(
                failed,
                AgentDelegationReport(
                    missionId = plan.missionId,
                    results = emptyList(),
                    blockedTaskIds = plan.steps.map { it.task.id }.toSet(),
                    verifiedTaskIds = emptySet(),
                    dependencyWaves = 0,
                    conflicts = emptyMap(),
                    unresolvedEvidence = emptyList()
                )
            )
        }
        val resultsById = report.results.associateBy { it.taskId }
        for (step in orderedSteps) {
            val result = resultsById[step.id]
            when {
                result == null || result.status == AgentExecutionStatus.BLOCKED -> {
                    record = updateStep(
                        record.missionId, record.sequence, step.id, MissionStepState.BLOCKED,
                        evidenceReference = "agent-blocked:" + step.id
                    )
                }
                result.status == AgentExecutionStatus.SUCCEEDED && result.verificationReceipt != null -> {
                    record = updateStep(record.missionId, record.sequence, step.id, MissionStepState.RUNNING)
                    record = updateStep(
                        record.missionId,
                        record.sequence,
                        step.id,
                        MissionStepState.VERIFIED,
                        evidenceReference = result.verificationReceipt.evidenceReference
                    )
                }
                result.status == AgentExecutionStatus.SUCCEEDED_UNVERIFIED -> {
                    record = updateStep(record.missionId, record.sequence, step.id, MissionStepState.RUNNING)
                    record = updateStep(
                        record.missionId, record.sequence, step.id, MissionStepState.BLOCKED,
                        evidenceReference = "agent-unverified:" + step.id
                    )
                }
                else -> {
                    record = updateStep(record.missionId, record.sequence, step.id, MissionStepState.RUNNING)
                    record = updateStep(
                        record.missionId, record.sequence, step.id, MissionStepState.FAILED,
                        evidenceReference = "agent-failed:" + step.id
                    )
                }
            }
        }
        record = if (report.isFullyVerified && MissionCompletionPolicy.canComplete(record.steps)) {
            val verifying = transition(record.missionId, record.sequence, MissionState.VERIFYING)
            transition(verifying.missionId, verifying.sequence, MissionState.COMPLETED)
        } else {
            val terminal = if (record.steps.any { it.state == MissionStepState.FAILED }) {
                MissionState.FAILED
            } else {
                MissionState.BLOCKED
            }
            transition(record.missionId, record.sequence, terminal)
        }
        return AgentMissionExecution(record, report)
    }

    suspend fun transition(
        missionId: String,
        expectedSequence: Long,
        next: MissionState,
        evidenceReference: String? = null,
        approvalRequest: MissionApprovalRequest? = null,
        approvalGrant: MissionApprovalGrant? = null
    ): MissionRecord {
        return journal.mutate(missionId, expectedSequence) { current ->
            val now = System.currentTimeMillis()
            require(current.expiresAt > now) { "Mission has expired." }
            require(MissionStateTransitions.allows(current.state, next)) {
                "Illegal mission transition from " + current.state + " to " + next + "."
            }
            if (next == MissionState.COMPLETED) {
                require(MissionCompletionPolicy.canComplete(current.steps)) {
                    "A mission cannot complete until every step has independent verification evidence."
                }
            }
            var pending = current.pendingApproval
            var approvalIds = current.approvalIds
            var steps = current.steps
            if (next == MissionState.AWAITING_APPROVAL) {
                val request = approvalRequest ?: error("An exact approval request is required.")
                require(request.approvalId.isNotBlank() && request.stepId in current.steps.map { it.id })
                require(request.payloadHash.matches(Regex("[a-fA-F0-9]{64}"))) {
                    "Approval must be bound to a SHA-256 payload hash."
                }
                require(request.permissionScope.isNotBlank() && request.expiresAt > now && request.expiresAt <= current.expiresAt) {
                    "Approval scope or expiry is invalid."
                }
                require(request.approvalId !in approvalIds) { "Approval IDs cannot be reused." }
                val targetStep = current.steps.first { it.id == request.stepId }
                require(targetStep.state in setOf(MissionStepState.PENDING, MissionStepState.RUNNING)) {
                    "Approval can only be requested for a pending or running step."
                }
                require(targetStep.dependencies.all { dependency ->
                    current.steps.first { it.id == dependency }.state == MissionStepState.VERIFIED
                }) { "Approval cannot bypass unverified step dependencies." }
                pending = request
                approvalIds = approvalIds + request.approvalId
            }
            if (MissionApprovalTransitionPolicy.requiresVerifiedGrant(current.state, next, current.pendingApproval != null)) {
                val request = current.pendingApproval ?: error("No pending approval request exists.")
                val grant = approvalGrant ?: error("An owner approval grant is required.")
                val targetStep = current.steps.firstOrNull { it.id == request.stepId }
                    ?: error("The approved mission step no longer exists.")
                require(targetStep.state == MissionStepState.AWAITING_APPROVAL) {
                    "The exact pending step must be awaiting approval before it can resume."
                }
                require(targetStep.dependencies.all { dependency ->
                    current.steps.first { it.id == dependency }.state == MissionStepState.VERIFIED
                }) { "Approved step dependencies are no longer verified." }
                require(grant.ownerConfirmed && grant.approvalId == request.approvalId &&
                    grant.missionId == current.missionId && grant.stepId == request.stepId &&
                    grant.payloadHash == request.payloadHash && grant.permissionScope == request.permissionScope &&
                    grant.expiresAt == request.expiresAt && grant.expiresAt > now && grant.proof.isNotBlank()) {
                    "Owner approval does not match the exact pending action."
                }
                require(approvalVerifier.verifies(grant)) { "Owner approval proof was not verified." }
                steps = current.steps.map { step ->
                    if (step.id == request.stepId) step.copy(state = MissionStepState.RUNNING, updatedAt = now) else step
                }
                pending = null
            }
            if (next in setOf(MissionState.BLOCKED, MissionState.CANCELLED, MissionState.FAILED)) {
                pending = null
                steps = steps.map { step ->
                    val terminalStepState = when {
                        step.state !in setOf(MissionStepState.PENDING, MissionStepState.RUNNING, MissionStepState.AWAITING_APPROVAL) -> null
                        next == MissionState.CANCELLED -> MissionStepState.CANCELLED
                        next == MissionState.FAILED && step.state == MissionStepState.RUNNING -> MissionStepState.FAILED
                        else -> MissionStepState.BLOCKED
                    }
                    if (terminalStepState == null) step else step.copy(state = terminalStepState, updatedAt = now)
                }
            }
            current.copy(
                state = next,
                steps = steps,
                sequence = current.sequence + 1L,
                approvalIds = approvalIds,
                pendingApproval = pending,
                evidenceReferences = if (evidenceReference.isNullOrBlank()) current.evidenceReferences else current.evidenceReferences + evidenceReference,
                updatedAt = now
            )
        }
    }

    suspend fun updateStep(
        missionId: String,
        expectedSequence: Long,
        stepId: String,
        next: MissionStepState,
        evidenceReference: String? = null
    ): MissionRecord {
        return journal.mutate(missionId, expectedSequence) { current ->
            val step = current.steps.firstOrNull { it.id == stepId } ?: error("Mission step not found.")
            require(
                MissionStepTransitionPolicy.allows(
                    missionState = current.state,
                    step = step,
                    next = next,
                    pendingApprovalStepId = current.pendingApproval?.stepId
                )
            ) {
                "Illegal or unapproved step transition from " + step.state + " to " + next + "."
            }
            if (next == MissionStepState.RUNNING || next == MissionStepState.VERIFIED ||
                next == MissionStepState.AWAITING_APPROVAL
            ) {
                require(step.dependencies.all { dependency ->
                    current.steps.first { it.id == dependency }.state == MissionStepState.VERIFIED
                }) { "Step dependencies are not verified." }
            }
            if (next == MissionStepState.VERIFIED) {
                require(!evidenceReference.isNullOrBlank()) { "Verified steps require an evidence reference." }
            }
            val now = System.currentTimeMillis()
            current.copy(
                steps = current.steps.map {
                    if (it.id == stepId) it.copy(state = next, evidenceReference = evidenceReference, updatedAt = now) else it
                },
                sequence = current.sequence + 1L,
                evidenceReferences = if (evidenceReference.isNullOrBlank()) current.evidenceReferences else current.evidenceReferences + evidenceReference,
                updatedAt = now
            )
        }
    }

    suspend fun recoverable(now: Long = System.currentTimeMillis()): List<MissionRecord> =
        journal.list().filter { it.expiresAt > now && it.state !in TERMINAL_STATES }

    suspend fun find(id: String): MissionRecord? = journal.find(id)

    companion object {
        private const val DEFAULT_AGENT_MISSION_LIFETIME_MS = 60L * 60L * 1_000L
        private val TERMINAL_STATES = setOf(MissionState.COMPLETED, MissionState.FAILED, MissionState.BLOCKED, MissionState.CANCELLED)
    }
}
