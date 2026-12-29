package com.deadshot.ai.core.skills

import com.deadshot.ai.core.capability.CapabilityDescriptor
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import java.util.concurrent.ConcurrentHashMap

enum class SkillMotionState { IDLE, PREPARING, RUNNING, WAITING_APPROVAL, VERIFYING, SUCCESS, RECOVERABLE_ERROR, FAILED, PAUSED, CANCELLED, OFFLINE_DEGRADED }
enum class SkillMotionEvent { START, STEP_STARTED, PROGRESS, APPROVAL_REQUESTED, STEP_COMPLETED, VERIFICATION_STARTED, VERIFIED, RETRY, CHECKPOINT, RESUME, CANCEL, ERROR }
enum class MotionProfileClass { GENERIC, VOICE, RESEARCH, GIT, BROWSER, FILE, CONNECTOR, CREATOR, DEVICE }
enum class MotionIntensity { STATIC, REDUCED, STANDARD }

data class SkillMotionTestVector(val events: List<SkillMotionEvent>, val expectedFinalState: SkillMotionState)
data class SkillMotionManifest(
    val capabilityId: String,
    val capabilityVersion: String,
    val profileClass: MotionProfileClass,
    val states: Set<SkillMotionState>,
    val events: Set<SkillMotionEvent>,
    val progressSource: String,
    val accessibilityLabels: Map<SkillMotionState, String>,
    val reducedMotionFallback: MotionIntensity,
    val lowResourceProfile: MotionIntensity,
    val testVectors: List<SkillMotionTestVector>
)
data class CompiledMotionProfile(
    val id: String,
    val capabilityId: String,
    val capabilityVersion: String,
    val profileClass: MotionProfileClass,
    val transitions: Map<SkillMotionEvent, SkillMotionState>,
    val accessibilityLabels: Map<SkillMotionState, String>,
    val reducedMotionFallback: MotionIntensity,
    val lowResourceProfile: MotionIntensity
)

class SkillMotionCompiler {
    fun compile(manifest: SkillMotionManifest): CompiledMotionProfile {
        require(manifest.capabilityId.matches(Regex("[a-z][a-z0-9_]*([.][a-z0-9_]+)+"))) { "Invalid capability ID." }
        require(manifest.capabilityVersion.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Invalid semantic version." }
        require(manifest.progressSource.isNotBlank()) { "Progress source must be declared." }
        require(manifest.reducedMotionFallback != MotionIntensity.STATIC) {
            "Reduced-motion mode must retain a visible animation; use REDUCED intensity instead of STATIC."
        }
        require(manifest.lowResourceProfile != MotionIntensity.STATIC) {
            "Low-resource mode must retain a visible animation; use REDUCED intensity instead of STATIC."
        }
        val requiredStates = setOf(
            SkillMotionState.IDLE, SkillMotionState.PREPARING, SkillMotionState.RUNNING,
            SkillMotionState.VERIFYING, SkillMotionState.SUCCESS, SkillMotionState.FAILED,
            SkillMotionState.PAUSED, SkillMotionState.CANCELLED
        )
        val requiredEvents = setOf(
            SkillMotionEvent.START, SkillMotionEvent.STEP_STARTED, SkillMotionEvent.VERIFICATION_STARTED,
            SkillMotionEvent.VERIFIED, SkillMotionEvent.RETRY, SkillMotionEvent.CHECKPOINT,
            SkillMotionEvent.RESUME, SkillMotionEvent.CANCEL, SkillMotionEvent.ERROR
        )
        require(manifest.states.containsAll(requiredStates)) { "Motion manifest omits required states." }
        require(manifest.events.containsAll(requiredEvents)) { "Motion manifest omits required events." }
        require(manifest.accessibilityLabels.keys.containsAll(manifest.states)) { "Every declared state needs an accessibility label." }
        require(manifest.accessibilityLabels.values.all { it.isNotBlank() }) { "Accessibility labels cannot be blank." }

        val transitions = mapOf(
            SkillMotionEvent.START to SkillMotionState.PREPARING,
            SkillMotionEvent.STEP_STARTED to SkillMotionState.RUNNING,
            SkillMotionEvent.APPROVAL_REQUESTED to SkillMotionState.WAITING_APPROVAL,
            SkillMotionEvent.VERIFICATION_STARTED to SkillMotionState.VERIFYING,
            SkillMotionEvent.VERIFIED to SkillMotionState.SUCCESS,
            SkillMotionEvent.RETRY to SkillMotionState.PREPARING,
            SkillMotionEvent.CHECKPOINT to SkillMotionState.PAUSED,
            SkillMotionEvent.RESUME to SkillMotionState.RUNNING,
            SkillMotionEvent.CANCEL to SkillMotionState.CANCELLED,
            SkillMotionEvent.ERROR to SkillMotionState.FAILED
        ).filterKeys { it in manifest.events }

        manifest.testVectors.forEach { vector ->
            val finalState = vector.events.fold(SkillMotionState.IDLE) { state, event -> transition(state, event, transitions) }
            require(finalState == vector.expectedFinalState) { "Motion test vector failed for " + manifest.capabilityId }
        }
        return CompiledMotionProfile(
            id = manifest.capabilityId + "@" + manifest.capabilityVersion,
            capabilityId = manifest.capabilityId,
            capabilityVersion = manifest.capabilityVersion,
            profileClass = manifest.profileClass,
            transitions = transitions,
            accessibilityLabels = manifest.accessibilityLabels.toMap(),
            reducedMotionFallback = manifest.reducedMotionFallback,
            lowResourceProfile = manifest.lowResourceProfile
        )
    }

    private fun transition(current: SkillMotionState, event: SkillMotionEvent, transitions: Map<SkillMotionEvent, SkillMotionState>): SkillMotionState {
        if (event == SkillMotionEvent.VERIFIED && current != SkillMotionState.VERIFYING) return current
        return transitions[event] ?: current
    }
}

class MotionProfileCatalog {
    private val profiles = ConcurrentHashMap<String, CompiledMotionProfile>()
    fun get(id: String): CompiledMotionProfile? = profiles[id]
    internal fun put(profile: CompiledMotionProfile) {
        require(profiles.putIfAbsent(profile.id, profile) == null) { "Motion profile already exists." }
    }
    internal fun remove(id: String) { profiles.remove(id) }
}

class SkillRegistrationService(
    private val compiler: SkillMotionCompiler,
    private val profiles: MotionProfileCatalog,
    private val registry: CapabilityRegistry
) {
    @Synchronized fun register(
        manifest: SkillMotionManifest,
        title: String,
        offlineBehavior: OfflineBehavior,
        riskLevel: RiskLevel,
        requiresOwnerApproval: Boolean
    ): CompiledMotionProfile {
        require(registry.find(manifest.capabilityId) == null) { "Capability already registered." }
        val profile = compiler.compile(manifest)
        profiles.put(profile)
        try {
            registry.register(CapabilityDescriptor(
                id = manifest.capabilityId, title = title, offlineBehavior = offlineBehavior,
                riskLevel = riskLevel, requiresOwnerApproval = requiresOwnerApproval,
                version = manifest.capabilityVersion, motionProfileId = profile.id
            ))
        } catch (failure: Throwable) {
            profiles.remove(profile.id)
            throw failure
        }
        return profile
    }
}

/**
 * Creates and binds a version-matched declarative motion profile for every
 * already-registered capability that has no profile. It never creates a
 * capability, changes its risk/approval/offline policy, or marks work successful.
 *
 * Call after capability registration during application composition.
 */
class SkillMotionAutoProvisioner(
    private val compiler: SkillMotionCompiler,
    private val profiles: MotionProfileCatalog,
    private val capabilities: CapabilityRegistry
) {
    @Synchronized
    fun provisionUnboundCapabilities(): List<CompiledMotionProfile> {
        val provisioned = mutableListOf<CompiledMotionProfile>()
        capabilities.all().forEach { capability ->
            val existingId = capability.motionProfileId
            if (existingId != null) {
                require(profiles.get(existingId) != null) {
                    "Capability points to a missing motion profile: " + capability.id
                }
                return@forEach
            }
            val manifest = manifestFor(capability)
            val profile = compiler.compile(manifest)
            profiles.put(profile)
            try {
                capabilities.bindMotionProfile(
                    id = capability.id,
                    expectedVersion = capability.version,
                    profileId = profile.id
                )
                provisioned += profile
            } catch (failure: Throwable) {
                profiles.remove(profile.id)
                throw failure
            }
        }
        return provisioned.toList()
    }

    private fun manifestFor(capability: CapabilityDescriptor): SkillMotionManifest {
        val labels = SkillMotionState.entries.associateWith { state ->
            when (state) {
                SkillMotionState.IDLE -> "প্রস্তুত"
                SkillMotionState.PREPARING -> "প্রস্তুতি চলছে"
                SkillMotionState.RUNNING -> "কাজ চলছে"
                SkillMotionState.WAITING_APPROVAL -> "অনুমতির অপেক্ষায়"
                SkillMotionState.VERIFYING -> "ফল যাচাই হচ্ছে"
                SkillMotionState.SUCCESS -> "যাচাইকৃতভাবে সম্পন্ন"
                SkillMotionState.RECOVERABLE_ERROR -> "পুনরুদ্ধার দরকার"
                SkillMotionState.FAILED -> "কাজ সম্পন্ন হয়নি"
                SkillMotionState.PAUSED -> "কাজ বিরতিতে"
                SkillMotionState.CANCELLED -> "কাজ বাতিল"
                SkillMotionState.OFFLINE_DEGRADED -> "সীমিত স্থানীয় অবস্থা"
            }
        }
        return SkillMotionManifest(
            capabilityId = capability.id,
            capabilityVersion = capability.version,
            profileClass = profileClassFor(capability.id),
            states = SkillMotionState.entries.toSet(),
            events = SkillMotionEvent.entries.toSet(),
            progressSource = "capability.execution-events;independent-verification-receipt",
            accessibilityLabels = labels,
            reducedMotionFallback = MotionIntensity.REDUCED,
            lowResourceProfile = MotionIntensity.REDUCED,
            testVectors = listOf(
                SkillMotionTestVector(
                    listOf(
                        SkillMotionEvent.START,
                        SkillMotionEvent.STEP_STARTED,
                        SkillMotionEvent.VERIFICATION_STARTED,
                        SkillMotionEvent.VERIFIED
                    ),
                    SkillMotionState.SUCCESS
                ),
                SkillMotionTestVector(
                    listOf(SkillMotionEvent.VERIFIED),
                    SkillMotionState.IDLE
                ),
                SkillMotionTestVector(
                    listOf(SkillMotionEvent.START, SkillMotionEvent.CANCEL),
                    SkillMotionState.CANCELLED
                )
            )
        )
    }

    private fun profileClassFor(id: String): MotionProfileClass = when {
        id.startsWith("voice.") || id.contains("speech") -> MotionProfileClass.VOICE
        id.startsWith("research.") -> MotionProfileClass.RESEARCH
        id.startsWith("git.") -> MotionProfileClass.GIT
        id.startsWith("browser.") -> MotionProfileClass.BROWSER
        id.startsWith("file.") || id.startsWith("notes.") -> MotionProfileClass.FILE
        id.startsWith("mcp.") || id.startsWith("connector.") -> MotionProfileClass.CONNECTOR
        id.startsWith("creator.") || id.startsWith("media.") -> MotionProfileClass.CREATOR
        id.startsWith("device.") -> MotionProfileClass.DEVICE
        else -> MotionProfileClass.GENERIC
    }
}
