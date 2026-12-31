package com.deadshot.ai.core.skills

import android.content.Context
import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import com.deadshot.ai.core.capability.OfflineBehavior
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class DynamicSkillState {
    REGISTERED,
    NEEDS_SETUP,
    PENDING_OWNER_APPROVAL,
    READY,
    ACTIVE,
    SUSPENDED,
    RETIRED
}

data class SkillResourceBudget(
    val maxExecutionMillis: Long = 30_000L,
    val maxInputChars: Int = 16_000,
    val maxOutputChars: Int = 16_000,
    val maxWorkingMemoryBytes: Long = 128L * 1024L * 1024L
)

data class DynamicSkillManifest(
    val id: String,
    val version: String,
    val displayName: String,
    val description: String,
    val category: String,
    val groupAffinity: BrainGroup,
    val capabilityTags: Set<String>,
    val inputSchemaJson: String,
    val outputSchemaJson: String,
    val requiredEngines: Set<String>,
    val dependencies: Set<String>,
    val permissionIds: Set<String>,
    val riskClass: String,
    val dataSensitivity: DataSensitivity,
    val offlineBehavior: OfflineBehavior,
    val resourceBudget: SkillResourceBudget = SkillResourceBudget(),
    val verificationContract: String,
    val requiresOwnerApprovalAtActivation: Boolean = true,
    val requiresOwnerApprovalPerExecution: Boolean = false,
    /** Must be owner-reviewed and adapter-opted-in before this Skill may share a parallel wave. */
    val parallelExecutionSafe: Boolean = false
)

data class DynamicSkillRecord(
    val manifest: DynamicSkillManifest,
    val state: DynamicSkillState,
    val stateReason: String? = null,
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

data class DynamicSkillHealth(
    val state: DynamicSkillState,
    val reason: String? = null
)

/**
 * Host-owned lifecycle and manifest authority for future Skills.
 *
 * This registry does not create code, run model-generated scripts, or grant permissions.
 * A Skill can become ACTIVE only after a real host adapter is registered, its independent
 * verification contract is declared, dependencies and health pass, and owner approval is
 * supplied where required. Existing production Skills remain in the legacy host registry
 * and are unaffected unless explicitly adopted with a manifest.
 */
class DynamicSkillRegistry(
    context: Context,
    private val handlers: SkillRegistry
) : DynamicSkillExecutionGate {
    private val store = EncryptedRegistryDocumentStore(
        context,
        fileName = "dynamic-skills.v1.json.enc",
        keyAlias = "deadshot.dynamic.skills.registry.aes.v1"
    )
    private val records = LinkedHashMap<String, DynamicSkillRecord>()

    init {
        store.read().let { array ->
            for (index in 0 until array.length()) {
                val record = decodeRecord(array.getJSONObject(index))
                val restoredState = when (record.state) {
                    DynamicSkillState.RETIRED -> DynamicSkillState.RETIRED
                    else -> DynamicSkillState.SUSPENDED
                }
                records[record.manifest.id] = record.copy(
                    state = restoredState,
                    stateReason = if (restoredState == DynamicSkillState.SUSPENDED) {
                        "Process restarted. Revalidate the host adapter and explicitly reactivate this Skill."
                    } else {
                        record.stateReason
                    }
                )
            }
        }
        if (records.isNotEmpty()) persistLocked()
    }

    @Synchronized
    fun registerManifest(manifest: DynamicSkillManifest): DynamicSkillRecord {
        validateManifest(manifest)
        require(!records.containsKey(manifest.id)) { "A dynamic Skill with this ID is already registered." }
        require(handlers.find(manifest.id) == null) {
            "This Skill ID already belongs to a host-registered production Skill."
        }
        val record = DynamicSkillRecord(
            manifest = manifest,
            state = DynamicSkillState.REGISTERED,
            stateReason = "Manifest registered. A real host adapter and health check are still required."
        )
        records[manifest.id] = record
        persistLocked()
        return record
    }

    /** Attach a compiled host-side adapter. Model responses cannot supply executable code here. */
    @Synchronized
    fun attachHostAdapter(adapter: DynamicSkillHandler): DynamicSkillRecord {
        val current = records[adapter.id]
            ?: error("Register a validated Skill manifest before attaching its host adapter.")
        check(current.state != DynamicSkillState.RETIRED) { "A retired Skill cannot be reactivated." }
        require(adapter.verifierId.isNotBlank() && adapter.verifierVersion.isNotBlank()) {
            "A dynamic Skill must declare an independent verifier identity and version."
        }
        val existing = handlers.find(adapter.id)
        if (existing == null) {
            handlers.register(adapter)
        } else {
            require(existing === adapter) {
                "A different host handler is already registered for this Skill ID."
            }
        }
        val updated = current.copy(
            state = DynamicSkillState.NEEDS_SETUP,
            stateReason = "Host adapter attached. Health and dependencies must pass before activation.",
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        records[adapter.id] = updated
        persistLocked()
        return updated
    }

    suspend fun activate(skillId: String, ownerApproved: Boolean): DynamicSkillRecord {
        val startingRecord: DynamicSkillRecord
        val manifest: DynamicSkillManifest
        val adapter: DynamicSkillHandler
        synchronized(this) {
            val current = records[skillId] ?: error("Dynamic Skill manifest was not found.")
            check(current.state != DynamicSkillState.RETIRED) { "A retired Skill cannot be activated." }
            startingRecord = current
            manifest = current.manifest
            adapter = handlers.find(skillId) as? DynamicSkillHandler
                ?: run {
                    updateLocked(current, DynamicSkillState.NEEDS_SETUP,
                        "No executable DynamicSkillHandler is attached.")
                    error("A real, health-checkable host adapter is required.")
                }
        }

        if (manifest.requiresOwnerApprovalAtActivation && !ownerApproved) {
            return updateIfUnchanged(
                startingRecord,
                DynamicSkillState.PENDING_OWNER_APPROVAL,
                "Explicit owner approval is required before activation."
            )
        }

        val missingDependencies = synchronized(this) {
            manifest.dependencies.filter { dependency ->
                val dependencyRecord = records[dependency]
                when {
                    dependencyRecord != null -> dependencyRecord.state != DynamicSkillState.ACTIVE
                    else -> handlers.find(dependency) == null
                }
            }
        }
        if (missingDependencies.isNotEmpty()) {
            return updateIfUnchanged(
                startingRecord,
                DynamicSkillState.NEEDS_SETUP,
                "Dependencies are not active or registered: " + missingDependencies.joinToString()
            )
        }

        val health = try {
            adapter.healthCheck()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return updateIfUnchanged(
                startingRecord,
                DynamicSkillState.NEEDS_SETUP,
                "Host adapter health check failed: " + (failure.message ?: failure.javaClass.simpleName)
            )
        }

        return if (health.availability != SkillAvailability.READY) {
            updateIfUnchanged(
                startingRecord,
                DynamicSkillState.NEEDS_SETUP,
                health.reason ?: "Host adapter is not ready."
            )
        } else {
            updateIfUnchanged(
                startingRecord,
                DynamicSkillState.ACTIVE,
                "Owner policy, dependency, adapter health and manifest verification contract passed."
            )
        }
    }

    @Synchronized
    fun suspend(skillId: String, reason: String = "Suspended by owner or host policy."): DynamicSkillRecord {
        val current = records[skillId] ?: error("Dynamic Skill manifest was not found.")
        check(current.state != DynamicSkillState.RETIRED) { "A retired Skill cannot be changed." }
        return updateLocked(current, DynamicSkillState.SUSPENDED, reason)
    }

    @Synchronized
    fun retire(skillId: String): DynamicSkillRecord {
        val current = records[skillId] ?: error("Dynamic Skill manifest was not found.")
        val activeDependents = records.values.filter {
            it.state == DynamicSkillState.ACTIVE && skillId in it.manifest.dependencies
        }
        check(activeDependents.isEmpty()) {
            "Cannot retire a Skill while active Skills depend on it: " +
                activeDependents.joinToString { it.manifest.id }
        }
        return updateLocked(current, DynamicSkillState.RETIRED, "Retired. The host adapter is blocked from TaskOrchestrator execution.")
    }

    @Synchronized
    fun find(skillId: String): DynamicSkillRecord? = records[skillId]

    /** Explicit manifest affinity lets future Skills bypass heuristic prompt classification. */
    @Synchronized
    override fun groupFor(skillId: String): BrainGroup? = records[skillId]?.manifest?.groupAffinity

    @Synchronized
    fun matchingCapabilities(capabilityTag: String): List<DynamicSkillRecord> {
        require(capabilityTag.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        return records.values.filter {
            it.state == DynamicSkillState.ACTIVE && capabilityTag in it.manifest.capabilityTags
        }
    }

    @Synchronized
    fun all(): List<DynamicSkillRecord> = records.values.toList()

    @Synchronized
    override fun isManaged(skillId: String): Boolean = skillId in records

    @Synchronized
    override fun isActive(skillId: String): Boolean =
        records[skillId]?.state == DynamicSkillState.ACTIVE && handlers.find(skillId) != null

    @Synchronized
    override fun requiresOwnerApprovalPerExecution(skillId: String): Boolean {
        val manifest = records[skillId]?.manifest ?: return false
        return manifest.requiresOwnerApprovalPerExecution ||
            manifest.riskClass.equals("HIGH", ignoreCase = true) ||
            manifest.riskClass.equals("CRITICAL", ignoreCase = true)
    }

    @Synchronized
    override fun requiredSensitivity(skillId: String): DataSensitivity? =
        records[skillId]?.manifest?.dataSensitivity

    @Synchronized
    override fun supportsConcurrentExecution(skillId: String): Boolean =
        records[skillId]?.manifest?.parallelExecutionSafe == true

    /**
     * A health check may suspend while an owner suspends or retires the Skill.
     * Never let a stale activation result overwrite that newer lifecycle decision.
     */
    private fun updateIfUnchanged(
        expected: DynamicSkillRecord,
        nextState: DynamicSkillState,
        reason: String
    ): DynamicSkillRecord = synchronized(this) {
        val latest = records[expected.manifest.id]
            ?: error("Dynamic Skill was removed while activation was in progress.")
        check(
            latest.updatedAtEpochMillis == expected.updatedAtEpochMillis &&
                latest.manifest == expected.manifest &&
                latest.state == expected.state &&
                latest.state != DynamicSkillState.RETIRED
        ) {
            "Dynamic Skill state changed during health check. Activation was cancelled; review the latest state."
        }
        updateLocked(latest, nextState, reason)
    }

    private fun updateLocked(
        current: DynamicSkillRecord,
        nextState: DynamicSkillState,
        reason: String
    ): DynamicSkillRecord {
        val updated = current.copy(
            state = nextState,
            stateReason = reason.take(500),
            updatedAtEpochMillis = System.currentTimeMillis()
        )
        records[current.manifest.id] = updated
        persistLocked()
        return updated
    }

    private fun persistLocked() {
        val array = JSONArray()
        records.values.forEach { array.put(encodeRecord(it)) }
        store.write(array)
    }

    private fun validateManifest(manifest: DynamicSkillManifest) {
        require(manifest.id.matches(Regex("[a-z][a-z0-9._-]{1,79}"))) { "Skill ID is invalid." }
        require(manifest.version.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) { "Skill version must be semantic x.y.z." }
        require(manifest.displayName.isNotBlank() && manifest.displayName.length <= 120)
        require(manifest.description.isNotBlank() && manifest.description.length <= 2_000)
        require(manifest.category.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        require(manifest.capabilityTags.isNotEmpty() && manifest.capabilityTags.size <= 32)
        require(manifest.capabilityTags.all { it.matches(Regex("[a-z][a-z0-9._-]{1,63}")) })
        require(manifest.inputSchemaJson.length <= MAX_SCHEMA_CHARS)
        require(manifest.outputSchemaJson.length <= MAX_SCHEMA_CHARS)
        require(JSONObject(manifest.inputSchemaJson).optString("type") == "object")
        require(JSONObject(manifest.outputSchemaJson).optString("type") == "object")
        require(manifest.requiredEngines.isNotEmpty() && manifest.requiredEngines.size <= 16)
        require(manifest.requiredEngines.all { it.matches(Regex("[a-z][a-z0-9._-]{1,79}")) })
        require(manifest.dependencies.size <= 24 && manifest.dependencies.none { it == manifest.id })
        require(manifest.dependencies.all { it.matches(Regex("[a-z][a-z0-9._-]{1,79}")) })
        require(manifest.permissionIds.size <= 32)
        require(manifest.permissionIds.all { it.matches(Regex("[a-z][a-z0-9._-]{1,79}")) })
        require(manifest.riskClass in setOf("LOW", "MEDIUM", "HIGH", "CRITICAL"))
        require(manifest.verificationContract.isNotBlank() && manifest.verificationContract.length <= 2_000)
        require(manifest.resourceBudget.maxExecutionMillis in 100L..300_000L)
        require(manifest.resourceBudget.maxInputChars in 1..32_000)
        require(manifest.resourceBudget.maxOutputChars in 1..32_000)
        require(manifest.resourceBudget.maxWorkingMemoryBytes in (16L * MIB)..(2L * 1024L * MIB))
    }

    private fun encodeRecord(record: DynamicSkillRecord): JSONObject {
        val m = record.manifest
        return JSONObject()
            .put("id", m.id)
            .put("version", m.version)
            .put("displayName", m.displayName)
            .put("description", m.description)
            .put("category", m.category)
            .put("groupAffinity", m.groupAffinity.id)
            .put("capabilityTags", jsonArray(m.capabilityTags))
            .put("inputSchemaJson", m.inputSchemaJson)
            .put("outputSchemaJson", m.outputSchemaJson)
            .put("requiredEngines", jsonArray(m.requiredEngines))
            .put("dependencies", jsonArray(m.dependencies))
            .put("permissionIds", jsonArray(m.permissionIds))
            .put("riskClass", m.riskClass)
            .put("dataSensitivity", m.dataSensitivity.name)
            .put("offlineBehavior", m.offlineBehavior.name)
            .put("maxExecutionMillis", m.resourceBudget.maxExecutionMillis)
            .put("maxInputChars", m.resourceBudget.maxInputChars)
            .put("maxOutputChars", m.resourceBudget.maxOutputChars)
            .put("maxWorkingMemoryBytes", m.resourceBudget.maxWorkingMemoryBytes)
            .put("verificationContract", m.verificationContract)
            .put("requiresOwnerApprovalAtActivation", m.requiresOwnerApprovalAtActivation)
            .put("requiresOwnerApprovalPerExecution", m.requiresOwnerApprovalPerExecution)
            .put("parallelExecutionSafe", m.parallelExecutionSafe)
            .put("state", record.state.name)
            .put("stateReason", record.stateReason)
            .put("updatedAtEpochMillis", record.updatedAtEpochMillis)
    }

    private fun decodeRecord(json: JSONObject): DynamicSkillRecord {
        val id = json.getString("id")
        val manifest = DynamicSkillManifest(
            id = id,
            version = json.getString("version"),
            displayName = json.getString("displayName"),
            description = json.getString("description"),
            category = json.getString("category"),
            groupAffinity = requireNotNull(BrainGroup.fromId(json.getString("groupAffinity"))),
            capabilityTags = readStrings(json.getJSONArray("capabilityTags")),
            inputSchemaJson = json.getString("inputSchemaJson"),
            outputSchemaJson = json.getString("outputSchemaJson"),
            requiredEngines = readStrings(json.getJSONArray("requiredEngines")),
            dependencies = readStrings(json.getJSONArray("dependencies")),
            permissionIds = readStrings(json.getJSONArray("permissionIds")),
            riskClass = json.getString("riskClass"),
            dataSensitivity = DataSensitivity.valueOf(json.getString("dataSensitivity")),
            offlineBehavior = OfflineBehavior.valueOf(json.getString("offlineBehavior")),
            resourceBudget = SkillResourceBudget(
                maxExecutionMillis = json.getLong("maxExecutionMillis"),
                maxInputChars = json.getInt("maxInputChars"),
                maxOutputChars = json.getInt("maxOutputChars"),
                maxWorkingMemoryBytes = json.getLong("maxWorkingMemoryBytes")
            ),
            verificationContract = json.getString("verificationContract"),
            requiresOwnerApprovalAtActivation = json.optBoolean("requiresOwnerApprovalAtActivation", true),
            requiresOwnerApprovalPerExecution = json.optBoolean("requiresOwnerApprovalPerExecution", false),
            parallelExecutionSafe = json.optBoolean("parallelExecutionSafe", false)
        )
        validateManifest(manifest)
        return DynamicSkillRecord(
            manifest = manifest,
            state = DynamicSkillState.valueOf(json.getString("state")),
            stateReason = json.optString("stateReason").takeIf { it.isNotBlank() && it != "null" },
            updatedAtEpochMillis = json.optLong("updatedAtEpochMillis", 0L)
        )
    }

    private fun jsonArray(values: Collection<String>): JSONArray =
        JSONArray().also { array -> values.sorted().forEach(array::put) }

    private fun readStrings(array: JSONArray): Set<String> =
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()

    companion object {
        private const val MAX_SCHEMA_CHARS = 16_000
        private const val MIB = 1024L * 1024L
    }
}

interface DynamicSkillHandler : DeadshotSkill {
    val verifierId: String
    val verifierVersion: String
    suspend fun healthCheck(): SkillHealthResult
}

/** Gate injected into the existing TaskOrchestrator; unmanaged legacy Skills stay unchanged. */
interface DynamicSkillExecutionGate {
    fun isManaged(skillId: String): Boolean
    fun isActive(skillId: String): Boolean
    fun requiresOwnerApprovalPerExecution(skillId: String): Boolean
    /** Minimum sensitivity declared by the Skill manifest; null for unmanaged/native Skills. */
    fun requiredSensitivity(skillId: String): DataSensitivity? = null
    /** Dynamic Skills must explicitly declare parallel safety in their owner-approved manifest. */
    fun supportsConcurrentExecution(skillId: String): Boolean = false
    /** Host-approved provider routing affinity, null for unmanaged/native Skills. */
    fun groupFor(skillId: String): BrainGroup? = null
}
