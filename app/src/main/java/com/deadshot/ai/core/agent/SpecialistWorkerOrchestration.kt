package com.deadshot.ai.core.agent

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.withTimeoutOrNull

enum class AgentDataClass { PUBLIC, PERSONAL, CONFIDENTIAL, HIGHLY_CONFIDENTIAL }
enum class AgentDomain { RESEARCH, CODING, SECURITY, VISUAL, VOICE, CREATOR, DEVICE, OPERATIONS }
enum class AgentExecutionStatus { SUCCEEDED, SUCCEEDED_UNVERIFIED, FAILED, BLOCKED, TIMED_OUT }

data class AgentRoleDefinition(
    val id: String,
    val displayName: String,
    val domain: AgentDomain,
    val purpose: String,
    val requiredEngines: List<String>,
    val evidenceRequirements: List<String>
)

/** Backend role catalogue; roles are not independent user-facing agents or navigation destinations. */
object AgentRoleCatalog {
    private val coreRoles: List<AgentRoleDefinition> = listOf(
        role("research_evidence", "Research & Evidence Verification", AgentDomain.RESEARCH,
            "Retrieve source material and preserve claim-level provenance.", "source-retrieval", "source-record", "claim-evidence"),
        role("documentary_architect", "Documentary Story Architect", AgentDomain.CREATOR,
            "Shape verified research into a coherent narrative.", "story-planner", "claim-map", "story-structure"),
        role("documentary_scriptwriter", "Professional Documentary Scriptwriter", AgentDomain.CREATOR,
            "Create narration-ready scripts with traceable claims.", "script-composer", "script-version", "claim-map"),
        role("visual_director", "Cinematic Storyboard & Visual Director", AgentDomain.VISUAL,
            "Map narrative units to purposeful visual treatments.", "scene-planner", "scene-manifest", "asset-provenance"),
        role("motion_graphics", "Motion Graphics & Kinetic Typography", AgentDomain.VISUAL,
            "Plan and render timed motion graphics.", "motion-renderer", "rendered-preview", "timing-map"),
        role("voice_director", "Voice Director & Narration Producer", AgentDomain.VOICE,
            "Direct voice identity, pronunciation and narration quality.", "tts-engine", "audio-artifact", "voice-profile"),
        role("sound_designer", "Professional Sound Designer", AgentDomain.VOICE,
            "Mix licensed dialogue, music, ambience and effects.", "audio-graph", "stems", "loudness-report", "rights-record"),
        role("video_editor", "Professional Video Editor", AgentDomain.CREATOR,
            "Compose, preview and validate an editable video timeline.", "timeline-engine", "preview-mp4", "media-qa"),
        role("timeline_editor", "Frame-Accurate Timeline Editor", AgentDomain.CREATOR,
            "Inspect and revise visual scene timing without altering verified narration.", "encrypted-timeline", "revision-hash", "approval-revocation"),
        role("thumbnail_metadata", "Thumbnail, Title & Metadata Strategist", AgentDomain.CREATOR,
            "Create truthful packaging and metadata variants.", "image-renderer", "thumbnail-files", "metadata-draft"),
        role("copyright_auditor", "Copyright & Asset Licensing Auditor", AgentDomain.SECURITY,
            "Validate asset provenance, licence and attribution.", "license-checker", "asset-register", "license-report"),
        role("independent_qa", "Independent Documentary QA & Fact Auditor", AgentDomain.SECURITY,
            "Challenge factual, editorial and technical outputs.", "evidence-verifier", "qa-report", "test-evidence"),
        role("youtube_strategist", "YouTube Channel & Analytics Strategist", AgentDomain.RESEARCH,
            "Analyze authorized channel data and propose measurable experiments.", "youtube-analytics", "source-period", "experiment-record"),
        role("project_archivist", "Project Memory & Version Archivist", AgentDomain.OPERATIONS,
            "Preserve approved decisions, artifacts and reversible history.", "encrypted-memory", "version-record", "restore-test"),
        role("workflow_orchestrator", "Production Workflow Orchestrator", AgentDomain.OPERATIONS,
            "Coordinate dependency-aware tasks and checkpoints.", "mission-runtime", "mission-receipt", "checkpoint-record"),
        role("android_device_operator", "Android Device Operator", AgentDomain.DEVICE,
            "Execute only owner-approved Android actions through supported APIs.", "device-broker", "permission-grant", "postcondition"),
        role("timeline_materializer", "Creator Timeline Materializer", AgentDomain.CREATOR,
            "Materialize the approved narration and storyboard into an encrypted editable timeline.", "offline_narration_manifest", "scene-timeline", "coverage-map"),
        role("dark_code_engineer", "Dark Board · Advanced Code Engineer", AgentDomain.CODING,
            "Perform advanced owner-authenticated repository engineering with exact source scope, approved writes and independent read-back verification.", "github-repository-api", "source-tree", "commit-sha", "readback-receipt"),
        role("cyber_intelligence", "Dark Board · Cyber Intelligence", AgentDomain.SECURITY,
            "Passively extract and triage indicators from owner-supplied advisories, reports and logs; do not scan networks.", "offline-defensive-threat-intelligence", "indicator-evidence", "confidence-boundary"),
        role("security_engineering", "Dark Board · Security Engineering", AgentDomain.SECURITY,
            "Perform offline static source/configuration review with reproducible line evidence and remediation.", "offline-static-security-review", "finding-evidence", "remediation-plan"),
        role("security_module_analyst", "Dark Board · 19-Module Security Analyst", AgentDomain.SECURITY,
            "Run one explicitly selected offline defensive analyzer or a bounded text-only analysis batch.", "dark-security-module-engine", "module-result", "finding-evidence"),
        role("forensics_defense", "Dark Board · Forensics & Defense", AgentDomain.SECURITY,
            "Triage owner-supplied incident logs and evidence manifests while preserving provenance and uncertainty.", "offline-incident-evidence-triage", "incident-indicators", "timeline-notes")
    )
    private val dynamicRoles = LinkedHashMap<String, AgentRoleDefinition>()

    val all: List<AgentRoleDefinition>
        @Synchronized get() = coreRoles + dynamicRoles.values

    val core: List<AgentRoleDefinition>
        get() = coreRoles.toList()

    @Synchronized
    fun registerDynamic(role: AgentRoleDefinition) {
        require(role.id.matches(Regex("dynamic\\.[a-z][a-z0-9._-]{1,63}"))) {
            "Dynamic specialist role IDs must use the dynamic.* namespace."
        }
        require(coreRoles.none { it.id == role.id } && !dynamicRoles.containsKey(role.id)) {
            "Specialist role ID is already reserved."
        }
        require(role.displayName.isNotBlank() && role.purpose.isNotBlank())
        require(role.requiredEngines.isNotEmpty() && role.requiredEngines.all(String::isNotBlank))
        require(role.evidenceRequirements.all(String::isNotBlank))
        dynamicRoles[role.id] = role
    }

    @Synchronized
    fun unregisterDynamic(roleId: String) {
        require(dynamicRoles.remove(roleId) != null) { "Dynamic role is not registered." }
    }

    @Synchronized
    fun isDynamicRole(roleId: String): Boolean = dynamicRoles.containsKey(roleId)

    private fun role(
        id: String, name: String, domain: AgentDomain, purpose: String, vararg engines: String
    ) = AgentRoleDefinition(
        id = id,
        displayName = name,
        domain = domain,
        purpose = purpose,
        requiredEngines = engines.toList(),
        evidenceRequirements = engines.drop(1)
    )

    @Synchronized fun find(id: String): AgentRoleDefinition? = dynamicRoles[id] ?: coreRoles.firstOrNull { it.id == id }
}

data class AgentTaskScope(
    val allowedEngineIds: Set<String>,
    val dataClass: AgentDataClass,
    val maxOutputChars: Int,
    val allowNetwork: Boolean,
    val allowedOrigins: Set<String> = emptySet(),
    val ownerApprovedDataTransfer: Boolean = false,
    val ownerApprovedAction: Boolean = false,
    /** Required exact namespace for dynamic agents; host adapters must not fall back to shared memory. */
    val memoryNamespace: String? = null,
    val permissionIds: Set<String> = emptySet()
)

data class AgentTask(
    val id: String,
    val roleId: String,
    val instruction: String,
    val scope: AgentTaskScope,
    val timeoutMillis: Long = 30_000L,
    val executionNonce: String = UUID.randomUUID().toString(),
    val agentId: String? = null
)

data class AgentClaim(val key: String, val value: String, val evidenceReference: String)
/**
 * Evidence issued by a concrete adapter verifier after checking its real artifact.
 * The hashes bind it to this exact task instruction and returned output.
 */
data class AgentVerificationReceipt(
    val taskId: String,
    val roleId: String,
    val executionNonce: String,
    val adapterId: String,
    val adapterVersion: String,
    val artifactId: String,
    val artifactSha256: String,
    val evidenceReference: String,
    val inputSha256: String,
    val taskSha256: String,
    val outputSha256: String,
    val verifiedAtEpochMillis: Long
) {
    fun matches(task: AgentTask, output: String, adapter: SpecialistWorkerAdapter): Boolean =
        taskId == task.id &&
            roleId == task.roleId &&
            executionNonce == task.executionNonce &&
            adapterId == adapter.adapterId &&
            adapterVersion == adapter.version &&
            artifactId.isNotBlank() &&
            SHA256.matches(artifactSha256) &&
            evidenceReference.isNotBlank() &&
            inputSha256 == sha256(task.instruction) &&
            taskSha256 == sha256Task(task) &&
            outputSha256 == sha256(output) &&
            verifiedAtEpochMillis >= System.currentTimeMillis() - MAX_RECEIPT_AGE_MILLIS &&
            verifiedAtEpochMillis <= System.currentTimeMillis() + 30_000L

    companion object {
        private val SHA256 = Regex("^[a-fA-F0-9]{64}$")
        private const val MAX_RECEIPT_AGE_MILLIS = 5L * 60L * 1_000L

        fun create(
            task: AgentTask,
            adapterId: String,
            adapterVersion: String,
            artifactId: String,
            artifactSha256: String,
            evidenceReference: String,
            output: String,
            verifiedAtEpochMillis: Long = System.currentTimeMillis()
        ) = AgentVerificationReceipt(
            taskId = task.id,
            roleId = task.roleId,
            executionNonce = task.executionNonce,
            adapterId = adapterId,
            adapterVersion = adapterVersion,
            artifactId = artifactId,
            artifactSha256 = artifactSha256,
            evidenceReference = evidenceReference,
            inputSha256 = sha256(task.instruction),
            taskSha256 = sha256Task(task),
            outputSha256 = sha256(output),
            verifiedAtEpochMillis = verifiedAtEpochMillis
        )

        private fun sha256Task(task: AgentTask): String {
            val fields = buildList {
                add(task.id)
                add(task.roleId)
                add(task.instruction)
                add(task.timeoutMillis.toString())
                add(task.executionNonce)
                add(task.scope.dataClass.name)
                add(task.scope.maxOutputChars.toString())
                add(task.scope.allowNetwork.toString())
                add(task.scope.ownerApprovedDataTransfer.toString())
                add(task.scope.ownerApprovedAction.toString())
                add(task.scope.memoryNamespace.orEmpty())
                add(task.agentId.orEmpty())
                task.scope.permissionIds.sorted().forEach { add("permission:$it") }
                task.scope.allowedEngineIds.sorted().forEach { add("engine:$it") }
                task.scope.allowedOrigins.map { it.lowercase() }.sorted().forEach { add("origin:$it") }
            }
            val canonical = buildString {
                fields.forEach { field -> append(field.length).append(':').append(field) }
            }
            return sha256(canonical)
        }

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

data class AgentWorkerResult(
    val taskId: String,
    val roleId: String,
    val status: AgentExecutionStatus,
    val output: String,
    val adapterId: String?,
    val adapterVersion: String?,
    val claims: List<AgentClaim> = emptyList(),
    val provenance: List<String> = emptyList(),
    val verificationReceipt: AgentVerificationReceipt? = null,
    val agentId: String? = null
)

interface SpecialistWorkerAdapter {
    val roleId: String
    val adapterId: String
    val version: String
    val requiredEngineId: String
    suspend fun execute(task: AgentTask): AgentWorkerResult
}

class SpecialistWorkerRegistry {
    private val adapters = LinkedHashMap<String, SpecialistWorkerAdapter>()

    @Synchronized fun register(adapter: SpecialistWorkerAdapter) {
        require(AgentRoleCatalog.find(adapter.roleId) != null) { "Unknown specialist role." }
        require(adapter.adapterId.isNotBlank() && adapter.version.isNotBlank())
        require(adapter.requiredEngineId.isNotBlank())
        require(adapters.putIfAbsent(adapter.roleId, adapter) == null) { "A worker adapter is already registered for this role." }
    }

    @Synchronized fun find(roleId: String): SpecialistWorkerAdapter? = adapters[roleId]

    @Synchronized
    fun unregisterDynamic(roleId: String) {
        require(AgentRoleCatalog.isDynamicRole(roleId)) {
            "Only adapters bound to a dynamic role may be unregistered by the agent lifecycle."
        }
        adapters.remove(roleId)
    }

    @Synchronized fun activeRoleIds(): Set<String> = adapters.keys.toSet()
}

/** Host gate for active dynamic agent identity and isolated memory scope. */
interface DynamicAgentExecutionGate {
    fun validateTask(task: AgentTask): String?
    suspend fun acquireTaskPermit(task: AgentTask): Boolean
    fun releaseTaskPermit(task: AgentTask)
}

class SpecialistWorkerOrchestrator(
    private val registry: SpecialistWorkerRegistry,
    maxParallelWorkers: Int = 3,
    private val dynamicAgentGate: DynamicAgentExecutionGate? = null
) {
    private val permits = Semaphore(maxParallelWorkers.also { require(it in 1..6) })

    suspend fun execute(tasks: List<AgentTask>): List<AgentWorkerResult> = coroutineScope {
        require(tasks.map { it.id }.distinct().size == tasks.size) { "Worker task IDs must be unique." }
        require(tasks.size <= 12) { "A mission may dispatch at most 12 specialist subtasks at once." }
        tasks.map { task ->
            async {
                permits.withPermit { executeOne(task) }
            }
        }.awaitAll()
    }

    private suspend fun executeOne(task: AgentTask): AgentWorkerResult {
        val role = AgentRoleCatalog.find(task.roleId)
            ?: return blocked(task, "Unknown specialist role.")
        val adapter = registry.find(task.roleId)
            ?: return blocked(task, "No executable adapter is registered for " + role.displayName + ".")
        if (task.id.isBlank() || task.instruction.isBlank() || task.instruction.length > 12_000) {
            return blocked(task, "Task input is invalid or too large.")
        }
        if (task.timeoutMillis !in 100L..300_000L ||
            task.scope.maxOutputChars !in 1..32_000 ||
            !task.executionNonce.matches(Regex("[A-Za-z0-9._-]{16,128}"))
        ) {
            return blocked(task, "Task resource scope or execution nonce is invalid.")
        }
        if (task.agentId != null && !task.agentId.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) {
            return blocked(task, "The host-resolved agent identity is invalid.")
        }
        if (task.scope.permissionIds.size > 32 ||
            task.scope.permissionIds.any { !it.matches(Regex("[a-z][a-z0-9._-]{1,80}")) }
        ) {
            return blocked(task, "The task permission scope is invalid or exceeds its bounded grant budget.")
        }
        if (task.scope.permissionIds.isNotEmpty() && task.agentId == null) {
            return blocked(task, "Agent-scoped permissions cannot be used without a host-resolved agent identity.")
        }
        if (adapter.requiredEngineId !in task.scope.allowedEngineIds) {
            return blocked(task, "Required engine is outside this task's allowlist.")
        }
        if (task.scope.allowNetwork && task.scope.allowedOrigins.isEmpty()) {
            return blocked(task, "Network egress requires an explicit origin allowlist.")
        }
        if (task.scope.allowNetwork && task.scope.dataClass != AgentDataClass.PUBLIC &&
            !task.scope.ownerApprovedDataTransfer) {
            return blocked(task, "Non-public data transfer requires explicit owner approval.")
        }
        val requiresDynamicAgentGate = AgentRoleCatalog.isDynamicRole(task.roleId) ||
            task.agentId != null || task.scope.memoryNamespace != null
        val agentGate = if (requiresDynamicAgentGate) {
            dynamicAgentGate
                ?: return blocked(task, "Dynamic agent execution is not configured.")
        } else null
        if (agentGate != null) {
            val gateFailure = agentGate.validateTask(task)
            if (gateFailure != null) return blocked(task, gateFailure)
            val acquired = try {
                agentGate.acquireTaskPermit(task)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return blocked(task, "Dynamic agent admission failed: " +
                    (failure.message ?: failure.javaClass.simpleName))
            }
            if (!acquired) {
                return blocked(task, "Dynamic agent is suspended or its per-agent execution budget is exhausted.")
            }
        }
        return try {
            val completed = withTimeoutOrNull(task.timeoutMillis) {
                val result = adapter.execute(task)
                require(result.taskId == task.id && result.roleId == task.roleId) {
                    "Worker adapter returned a mismatched task identity."
                }
                require(result.output.length <= task.scope.maxOutputChars) {
                    "Worker output exceeded the task budget."
                }
                require(result.adapterId == adapter.adapterId && result.adapterVersion == adapter.version) {
                    "Worker adapter provenance did not match the registered adapter."
                }
                if (task.agentId != null) {
                    require(result.agentId == task.agentId) {
                        "Dynamic worker result did not preserve the exact agent identity."
                    }
                }
                if (result.status == AgentExecutionStatus.SUCCEEDED) {
                    require(result.verificationReceipt?.matches(task, result.output, adapter) == true) {
                        "Worker claimed verified success without a task/output-bound independent receipt."
                    }
                }
                if (result.status == AgentExecutionStatus.SUCCEEDED_UNVERIFIED) {
                    require(result.verificationReceipt == null) {
                        "An unverified worker result cannot carry a verification receipt."
                    }
                }
                result
            }
            completed ?: AgentWorkerResult(
                task.id,
                task.roleId,
                AgentExecutionStatus.TIMED_OUT,
                "Worker exceeded its time budget.",
                adapter.adapterId,
                adapter.version,
                agentId = task.agentId
            )
        } catch (failure: kotlinx.coroutines.CancellationException) {
            // withTimeoutOrNull only converts this worker's own deadline to TIMED_OUT.
            // Parent/owner cancellation (including an outer timeout) must propagate.
            throw failure
        } catch (failure: Exception) {
            AgentWorkerResult(
                task.id, task.roleId, AgentExecutionStatus.FAILED,
                failure.message ?: "Worker failed.", adapter.adapterId, adapter.version,
                agentId = task.agentId
            )
        } finally {
            if (agentGate != null) agentGate.releaseTaskPermit(task)
        }
    }

    private fun blocked(task: AgentTask, reason: String) = AgentWorkerResult(
        taskId = task.id, roleId = task.roleId, status = AgentExecutionStatus.BLOCKED,
        output = reason, adapterId = null, adapterVersion = null, agentId = task.agentId
    )
}

data class AggregatedAgentResults(
    val results: List<AgentWorkerResult>,
    val duplicateClaims: List<AgentClaim>,
    val conflicts: Map<String, List<AgentClaim>>,
    val unresolvedEvidence: List<AgentClaim>
)

/** Preserves disagreement and provenance; aggregation is not a correctness verdict. */
object IndependentResultAggregator {
    fun aggregate(results: List<AgentWorkerResult>): AggregatedAgentResults {
        val claims = results.filter { it.status == AgentExecutionStatus.SUCCEEDED && it.verificationReceipt != null }.flatMap { it.claims }
        val duplicates = claims.groupBy { it.key to it.value }
            .values.filter { it.size > 1 }.flatten()
        val conflicts = claims.groupBy { it.key }
            .filterValues { group -> group.map { it.value }.distinct().size > 1 }
        val unresolved = claims.filter { it.evidenceReference.isBlank() }
        return AggregatedAgentResults(results.toList(), duplicates, conflicts, unresolved)
    }
}
