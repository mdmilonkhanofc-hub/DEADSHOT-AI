package com.deadshot.ai.core.agent

import android.content.Context
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.character.CharacterProfile
import com.deadshot.ai.core.character.CharacterRegistry
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import com.deadshot.ai.core.skills.DynamicSkillRegistry
import com.deadshot.ai.core.skills.SkillRegistry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class DynamicAgentAdapterHealth(
    val ready: Boolean,
    val reason: String? = null
)

/** Dynamic agents require an explicit host-owned adapter with a real health check. */
interface DynamicAgentHostAdapter : SpecialistWorkerAdapter {
    /** Adapter must bind all persistent/private memory reads and writes to this namespace. */
    val memoryNamespace: String
    suspend fun healthCheck(): DynamicAgentAdapterHealth
}

enum class DynamicAgentState {
    PROPOSED,
    PENDING_OWNER_APPROVAL,
    ACTIVE,
    SUSPENDED,
    RETIRED
}

/**
 * Agent identity, permissions and resource scope are separate from provider selection and
 * Character presentation. A dynamic agent can use only its declared skill/engine and its own
 * memory namespace. Board membership is never inferred from agent registration.
 */
data class DynamicAgentSpec(
    val id: String,
    val displayName: String,
    val purpose: String,
    val domain: AgentDomain,
    val personaStyle: String,
    val evidenceRole: String,
    val speakerId: String,
    val voiceProfileId: String,
    val skillId: String,
    val requiredEngines: Set<String>,
    val permissionIds: Set<String>,
    val dataSensitivity: AgentDataClass,
    val allowNetwork: Boolean,
    val allowedOrigins: Set<String> = emptySet(),
    val allowPersonalDataTransfer: Boolean = false,
    val maxConcurrentTasks: Int = 1,
    val maxTaskDurationMillis: Long = 30_000L,
    val maxOutputChars: Int = 12_000,
    /** Informational eligibility request only; this does not add the agent to the Board roster. */
    val boardEligibilityRequested: Boolean = false,
    val requiresOwnerApprovalPerTask: Boolean = false
) {
    val roleId: String get() = "dynamic.$id"
    val characterId: String get() = "dynamic.$id"
    val memoryNamespace: String get() = "agent:$id"
}

data class DynamicAgentRecord(
    val spec: DynamicAgentSpec,
    val state: DynamicAgentState,
    val stateReason: String? = null,
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

/**
 * Persistent dynamic-agent lifecycle. Only host-supplied SpecialistWorkerAdapter instances
 * can execute. No model-generated code is accepted. Persisted ACTIVE agents restore as
 * SUSPENDED and must be explicitly reactivated with a newly attached, health-checked adapter.
 */
class DynamicAgentRegistry(
    context: Context,
    private val characters: CharacterRegistry,
    private val workers: SpecialistWorkerRegistry,
    private val skills: SkillRegistry,
    private val dynamicSkills: DynamicSkillRegistry
) : DynamicAgentExecutionGate {
    private val store = EncryptedRegistryDocumentStore(
        context,
        fileName = "dynamic-agents.v1.json.enc",
        keyAlias = "deadshot.dynamic.agents.registry.aes.v1"
    )
    private val records = LinkedHashMap<String, DynamicAgentRecord>()
    private val agentPermits = ConcurrentHashMap<String, Semaphore>()
    private val activeAgentTasks = ConcurrentHashMap<String, ConcurrentHashMap<String, Job>>()
    private val lifecycleMutex = Mutex()

    init {
        val array = store.read()
        for (index in 0 until array.length()) {
            val restored = decode(array.getJSONObject(index))
            require(!records.containsKey(restored.spec.id)) {
                "Persisted dynamic agent IDs are duplicated."
            }
            registerRoleAndBinding(restored.spec)
            val profile = restored.spec.toCharacterProfile()
            val existing = characters.find(profile.characterId)
            if (existing == null) {
                characters.register(profile)
            } else {
                require(existing == profile) {
                    "Persisted dynamic Character identity conflicts with an existing profile."
                }
            }
            records[restored.spec.id] = restored.copy(
                state = when (restored.state) {
                    DynamicAgentState.RETIRED -> DynamicAgentState.RETIRED
                    else -> DynamicAgentState.SUSPENDED
                },
                stateReason = if (restored.state == DynamicAgentState.RETIRED) {
                    restored.stateReason
                } else {
                    "App restarted. Reattach and health-check the host adapter, then obtain owner approval before activation."
                },
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        }
        if (records.isNotEmpty()) persistLocked()
    }

    @Synchronized
    fun propose(spec: DynamicAgentSpec): DynamicAgentRecord {
        validate(spec)
        require(!records.containsKey(spec.id)) { "Dynamic agent ID is already registered." }
        require(characters.find(spec.characterId) == null) { "Dynamic Character ID already exists." }
        require(AgentRoleCatalog.find(spec.roleId) == null) { "Dynamic specialist Role ID is already registered." }
        require(AgentRoleSkillBindings.find(spec.roleId) == null) { "Dynamic role already has a Skill binding." }
        require(workers.find(spec.roleId) == null) { "Dynamic role already has an execution adapter." }
        require(skills.find(spec.skillId) != null) { "The referenced real Skill handler is not registered." }
        if (dynamicSkills.isManaged(spec.skillId)) {
            require(dynamicSkills.isActive(spec.skillId)) {
                "The referenced dynamic Skill must be ACTIVE before an Agent can use it."
            }
        }

        val record = DynamicAgentRecord(
            spec = spec,
            state = DynamicAgentState.PROPOSED,
            stateReason = "Agent specification registered. Owner approval and a real host worker adapter are required."
        )
        registerRoleAndBinding(spec)
        try {
            characters.register(spec.toCharacterProfile())
            records[spec.id] = record
            persistLocked()
            return record
        } catch (failure: Exception) {
            records.remove(spec.id)
            characters.unregisterDynamic(spec.characterId)
            AgentRoleSkillBindings.unregisterDynamic(spec.roleId)
            AgentRoleCatalog.unregisterDynamic(spec.roleId)
            throw failure
        }
    }

    /**
     * Activate only with an explicit owner action and a concrete host-side adapter.
     * Adapter-generated/model-generated source code is never accepted as an executable adapter.
     */
    suspend fun approveAndActivate(
        agentId: String,
        ownerApproved: Boolean,
        adapter: SpecialistWorkerAdapter
    ): DynamicAgentRecord {
        lifecycleMutex.lock()
        return try {
        val current = synchronized(this) {
            records[agentId] ?: error("Dynamic agent was not found.")
        }
        check(current.state != DynamicAgentState.RETIRED) { "A retired agent cannot be activated." }
        require(ownerApproved) { "Explicit owner approval is required to activate a dynamic agent." }
        val spec = current.spec
        require(adapter.roleId == spec.roleId) { "Worker adapter role does not match this agent." }
        val dynamicAdapter = adapter as? DynamicAgentHostAdapter
            ?: error("Dynamic agents require a host adapter with a real health check and isolated memory contract.")
        require(dynamicAdapter.memoryNamespace == spec.memoryNamespace) {
            "Worker adapter memory namespace does not match the agent's isolated namespace."
        }
        require(adapter.requiredEngineId in spec.requiredEngines) {
            "Worker adapter requires an engine outside the agent allowlist."
        }
        require(adapter.adapterId.isNotBlank() && adapter.version.isNotBlank())
        val skill = skills.find(spec.skillId)
            ?: error("The agent's real Skill handler is no longer registered.")
        if (dynamicSkills.isManaged(spec.skillId)) {
            check(dynamicSkills.isActive(spec.skillId)) {
                "The agent's dynamic Skill is not ACTIVE."
            }
        }
        check(workers.find(spec.roleId) == null) {
            "A different adapter is already registered for this dynamic role."
        }

        // A candidate health check happens before persistent activation or worker registration.
        val health = try {
            dynamicAdapter.healthCheck()
        } catch (cancelled: CancellationException) {
            throw cancelled
        }
        if (!health.ready) {
            return synchronized(this) {
                updateLocked(
                    requireNotNull(records[agentId]),
                    DynamicAgentState.SUSPENDED,
                    "Worker adapter health check failed: " + (health.reason ?: "not ready")
                )
            }
        }

        var registeredAdapter = false
        try {
            synchronized(this) {
                val latest = records[agentId]
                check(latest != null && latest.state != DynamicAgentState.RETIRED &&
                    latest.updatedAtEpochMillis == current.updatedAtEpochMillis
                ) {
                    "Agent state changed during health check. Activation was cancelled; review the latest state."
                }
                workers.register(adapter)
                registeredAdapter = true
                val active = current.copy(
                    state = DynamicAgentState.ACTIVE,
                    stateReason = "Owner approved; host adapter, Skill, engine and memory scope are bound.",
                    updatedAtEpochMillis = System.currentTimeMillis()
                )
                records[agentId] = active
                persistLocked()
                agentPermits.getOrPut(agentId) { Semaphore(spec.maxConcurrentTasks) }
                active
            }
        } catch (failure: Exception) {
            if (registeredAdapter) workers.unregisterDynamic(spec.roleId)
            synchronized(this) {
                records[agentId] = current.copy(
                    state = DynamicAgentState.SUSPENDED,
                    stateReason = "Activation failed and was rolled back: " +
                        (failure.message ?: failure.javaClass.simpleName)
                )
                runCatching { persistLocked() }
            }
            throw failure
        }
        } finally {
            lifecycleMutex.unlock()
        }
    }

    fun suspend(agentId: String, reason: String = "Suspended by owner or host policy."): DynamicAgentRecord {
        val (updated, jobs) = synchronized(this) {
            val current = records[agentId] ?: error("Dynamic agent was not found.")
            check(current.state != DynamicAgentState.RETIRED) { "A retired agent cannot be changed." }
            workers.find(current.spec.roleId)?.let { workers.unregisterDynamic(current.spec.roleId) }
            val next = updateLocked(current, DynamicAgentState.SUSPENDED, reason)
            next to activeAgentTasks[agentId]?.values?.toList().orEmpty()
        }
        jobs.forEach { it.cancel(CancellationException("Dynamic agent $agentId was suspended by owner or host policy.")) }
        return updated
    }

    fun retire(agentId: String): DynamicAgentRecord {
        val (updated, jobs) = synchronized(this) {
            val current = records[agentId] ?: error("Dynamic agent was not found.")
            if (current.state == DynamicAgentState.RETIRED) return current
            workers.find(current.spec.roleId)?.let { workers.unregisterDynamic(current.spec.roleId) }
            val next = updateLocked(
                current,
                DynamicAgentState.RETIRED,
                "Retired. Execution is blocked; identity, role mapping and audit history are retained."
            )
            next to activeAgentTasks[agentId]?.values?.toList().orEmpty()
        }
        jobs.forEach { it.cancel(CancellationException("Dynamic agent $agentId was retired.")) }
        return updated
    }

    @Synchronized
    fun find(agentId: String): DynamicAgentRecord? = records[agentId]

    @Synchronized
    fun all(): List<DynamicAgentRecord> = records.values.toList()

    @Synchronized
    override fun validateTask(task: AgentTask): String? {
        val roleIsDynamic = AgentRoleCatalog.isDynamicRole(task.roleId)
        if (!roleIsDynamic && task.agentId == null && task.scope.memoryNamespace == null) return null
        val agentId = task.agentId
            ?: return "Dynamic specialist task must carry its exact agent ID."
        val record = records[agentId]
            ?: return "Dynamic agent identity is not registered."
        val spec = record.spec
        if (record.state != DynamicAgentState.ACTIVE) return "Dynamic agent is not ACTIVE."
        if (task.roleId != spec.roleId) return "Task role does not match the selected agent."
        if (task.scope.memoryNamespace != spec.memoryNamespace) {
            return "Dynamic agent memory namespace does not match; cross-agent memory access is blocked."
        }
        if (task.scope.allowedEngineIds != spec.requiredEngines) {
            return "Task engine scope does not exactly match the dynamic agent's engine allowlist."
        }
        if (task.scope.maxOutputChars > spec.maxOutputChars ||
            task.timeoutMillis > spec.maxTaskDurationMillis) {
            return "Task exceeds the dynamic agent's output or execution budget."
        }
        if (task.scope.dataClass.ordinal > spec.dataSensitivity.ordinal) {
            return "Task data classification exceeds the dynamic agent's approved data scope."
        }
        if (task.scope.allowNetwork && !spec.allowNetwork) {
            return "Network access is outside the dynamic agent's approved scope."
        }
        if (task.scope.allowNetwork && !spec.allowedOrigins.containsAll(task.scope.allowedOrigins)) {
            return "Task network origin is outside the dynamic agent's allowlist."
        }
        if (task.scope.dataClass == AgentDataClass.PERSONAL &&
            task.scope.allowNetwork &&
            (!spec.allowPersonalDataTransfer || !task.scope.ownerApprovedDataTransfer)) {
            return "Personal-data transfer requires explicit agent and per-task owner approval."
        }
        if (!spec.permissionIds.containsAll(task.scope.permissionIds)) {
            return "Task requests a permission outside the dynamic agent's allowlist."
        }
        if (spec.requiresOwnerApprovalPerTask && !task.scope.ownerApprovedAction) {
            return "This dynamic agent requires fresh owner approval for every task."
        }
        return null
    }

    override suspend fun acquireTaskPermit(task: AgentTask): Boolean {
        val agentId = task.agentId ?: return true
        val job = currentCoroutineContext()[Job] ?: return false
        val semaphore = synchronized(this) {
            val record = records[agentId]
            if (record?.state != DynamicAgentState.ACTIVE) null else agentPermits[agentId]
        } ?: return false
        semaphore.acquire()
        val admitted = synchronized(this) {
            val active = records[agentId]?.state == DynamicAgentState.ACTIVE &&
                workers.find(task.roleId) != null
            if (!active) {
                false
            } else {
                val tasks = activeAgentTasks.getOrPut(agentId) { ConcurrentHashMap() }
                tasks.putIfAbsent(task.id, job) == null
            }
        }
        if (!admitted) {
            semaphore.release()
            return false
        }
        return true
    }

    override fun releaseTaskPermit(task: AgentTask) {
        val agentId = task.agentId ?: return
        synchronized(this) {
            activeAgentTasks[agentId]?.remove(task.id)
            if (activeAgentTasks[agentId]?.isEmpty() == true) activeAgentTasks.remove(agentId)
            agentPermits[agentId]?.release()
        }
    }

    private fun registerRoleAndBinding(spec: DynamicAgentSpec) {
        AgentRoleCatalog.registerDynamic(
            AgentRoleDefinition(
                id = spec.roleId,
                displayName = spec.displayName,
                domain = spec.domain,
                purpose = spec.purpose,
                requiredEngines = spec.requiredEngines.sorted(),
                evidenceRequirements = listOf("skill-output", "independent-verification-receipt")
            )
        )
        AgentRoleSkillBindings.registerDynamic(
            AgentRoleSkillBinding(spec.roleId, spec.skillId)
        )
    }

    private fun updateLocked(
        current: DynamicAgentRecord,
        state: DynamicAgentState,
        reason: String
    ): DynamicAgentRecord {
        val updated = current.copy(
            state = state,
            stateReason = reason.take(500),
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        records[current.spec.id] = updated
        persistLocked()
        return updated
    }

    private fun persistLocked() {
        val array = JSONArray()
        records.values.forEach { array.put(encode(it)) }
        store.write(array)
    }

    private fun validate(spec: DynamicAgentSpec) {
        require(spec.id.matches(Regex("[a-z][a-z0-9_-]{1,47}"))) {
            "Dynamic agent ID must be a stable lowercase identifier."
        }
        require(spec.displayName.isNotBlank() && spec.displayName.length <= 100)
        require(spec.purpose.isNotBlank() && spec.purpose.length <= 1_500)
        require(spec.personaStyle.isNotBlank() && spec.personaStyle.length <= 1_000)
        require(spec.evidenceRole.isNotBlank() && spec.evidenceRole.length <= 1_000)
        require(spec.speakerId.matches(Regex("speaker\\.dynamic\\.[a-z][a-z0-9._-]{1,63}")))
        require(spec.voiceProfileId.matches(Regex("voice\\.bn-BD\\.dynamic\\.[a-z][a-z0-9._-]{1,63}")))
        require(spec.skillId.matches(Regex("[a-z][a-z0-9._-]{1,79}")))
        require(spec.requiredEngines.isNotEmpty() && spec.requiredEngines.size <= 8)
        require(spec.requiredEngines.all { it.matches(Regex("[a-z][a-z0-9._-]{1,79}")) })
        require(spec.permissionIds.size <= 32 &&
            spec.permissionIds.all { it.matches(Regex("[a-z][a-z0-9._-]{1,79}")) })
        require(spec.allowNetwork || spec.allowedOrigins.isEmpty()) {
            "Offline-only agents cannot have network origin allowlists."
        }
        require(spec.allowedOrigins.size <= 16 &&
            spec.allowedOrigins.all { it.matches(Regex("[a-z0-9.-]{1,253}")) })
        require(!spec.allowPersonalDataTransfer || spec.allowNetwork)
        require(spec.dataSensitivity != AgentDataClass.CONFIDENTIAL &&
            spec.dataSensitivity != AgentDataClass.HIGHLY_CONFIDENTIAL || !spec.allowNetwork) {
            "Confidential and highly confidential agent scopes are local-only."
        }
        require(spec.maxConcurrentTasks in 1..3) {
            "Per-agent concurrency cannot exceed the shared mobile worker budget."
        }
        require(spec.maxTaskDurationMillis in 100L..300_000L)
        require(spec.maxOutputChars in 1..32_000)
        require(!spec.boardEligibilityRequested) {
            "Dynamic agent Board membership requires a separate approved Board seat definition and is not auto-enabled."
        }
    }

    private fun encode(record: DynamicAgentRecord): JSONObject {
        val s = record.spec
        return JSONObject()
            .put("id", s.id)
            .put("displayName", s.displayName)
            .put("purpose", s.purpose)
            .put("domain", s.domain.name)
            .put("personaStyle", s.personaStyle)
            .put("evidenceRole", s.evidenceRole)
            .put("speakerId", s.speakerId)
            .put("voiceProfileId", s.voiceProfileId)
            .put("skillId", s.skillId)
            .put("requiredEngines", array(s.requiredEngines))
            .put("permissionIds", array(s.permissionIds))
            .put("dataSensitivity", s.dataSensitivity.name)
            .put("allowNetwork", s.allowNetwork)
            .put("allowedOrigins", array(s.allowedOrigins))
            .put("allowPersonalDataTransfer", s.allowPersonalDataTransfer)
            .put("maxConcurrentTasks", s.maxConcurrentTasks)
            .put("maxTaskDurationMillis", s.maxTaskDurationMillis)
            .put("maxOutputChars", s.maxOutputChars)
            .put("boardEligibilityRequested", s.boardEligibilityRequested)
            .put("requiresOwnerApprovalPerTask", s.requiresOwnerApprovalPerTask)
            .put("state", record.state.name)
            .put("stateReason", record.stateReason)
            .put("updatedAtEpochMillis", record.updatedAtEpochMillis)
    }

    private fun decode(json: JSONObject): DynamicAgentRecord {
        val spec = DynamicAgentSpec(
            id = json.getString("id"),
            displayName = json.getString("displayName"),
            purpose = json.getString("purpose"),
            domain = AgentDomain.valueOf(json.getString("domain")),
            personaStyle = json.getString("personaStyle"),
            evidenceRole = json.getString("evidenceRole"),
            speakerId = json.getString("speakerId"),
            voiceProfileId = json.getString("voiceProfileId"),
            skillId = json.getString("skillId"),
            requiredEngines = readStrings(json.getJSONArray("requiredEngines")),
            permissionIds = readStrings(json.getJSONArray("permissionIds")),
            dataSensitivity = AgentDataClass.valueOf(json.getString("dataSensitivity")),
            allowNetwork = json.optBoolean("allowNetwork", false),
            allowedOrigins = readStrings(json.optJSONArray("allowedOrigins") ?: JSONArray()),
            allowPersonalDataTransfer = json.optBoolean("allowPersonalDataTransfer", false),
            maxConcurrentTasks = json.optInt("maxConcurrentTasks", 1),
            maxTaskDurationMillis = json.optLong("maxTaskDurationMillis", 30_000L),
            maxOutputChars = json.optInt("maxOutputChars", 12_000),
            boardEligibilityRequested = json.optBoolean("boardEligibilityRequested", false),
            requiresOwnerApprovalPerTask = json.optBoolean("requiresOwnerApprovalPerTask", false)
        )
        validate(spec)
        return DynamicAgentRecord(
            spec,
            DynamicAgentState.valueOf(json.getString("state")),
            json.optString("stateReason").takeIf { it.isNotBlank() && it != "null" },
            json.optLong("updatedAtEpochMillis", 0L)
        )
    }

    private fun array(values: Collection<String>) =
        JSONArray().also { value -> values.sorted().forEach(value::put) }

    private fun readStrings(value: JSONArray): Set<String> =
        (0 until value.length()).mapNotNull { value.optString(it).takeIf(String::isNotBlank) }.toSet()

    private fun DynamicAgentSpec.toCharacterProfile() = CharacterProfile(
        characterId = characterId,
        speakerId = speakerId,
        voiceProfileId = voiceProfileId,
        personaStyle = personaStyle,
        evidenceRole = evidenceRole,
        avatarAssetId = null
    )

    companion object { /* persistent format is versioned by the encrypted store filename */ }
}

