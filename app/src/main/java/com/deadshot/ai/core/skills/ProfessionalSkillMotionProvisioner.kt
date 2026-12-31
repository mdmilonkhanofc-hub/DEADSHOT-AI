package com.deadshot.ai.core.skills

import java.util.concurrent.ConcurrentHashMap

data class RegisteredSkillMotionBinding(
    val skillId: String,
    val profileId: String,
    val profileClass: MotionProfileClass,
    val version: String
)

/** Exact binding registry for real skills; no profile is created for an absent handler. */
class SkillMotionBindingRegistry {
    private val entries = ConcurrentHashMap<String, RegisteredSkillMotionBinding>()

    fun find(skillId: String): RegisteredSkillMotionBinding? = entries[skillId]

    fun all(): List<RegisteredSkillMotionBinding> =
        entries.values.sortedBy { it.skillId }

    @Synchronized
    fun bind(binding: RegisteredSkillMotionBinding) {
        require(binding.skillId.matches(Regex("[a-z][a-z0-9_]{1,80}"))) {
            "Registered skill ID is invalid."
        }
        require(binding.profileId.isNotBlank() && binding.version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) {
            "Skill motion profile binding is invalid."
        }
        val old = entries.putIfAbsent(binding.skillId, binding)
        require(old == null || old == binding) {
            "A different motion profile is already bound to skill " + binding.skillId
        }
    }
}

/**
 * Compiles a real declarative motion profile for every already registered skill.
 * Profile identity is version-bound and the registry refuses unknown skill IDs.
 */
class ProfessionalSkillMotionProvisioner(
    private val compiler: SkillMotionCompiler,
    private val profiles: MotionProfileCatalog,
    private val bindings: SkillMotionBindingRegistry
) {
    @Synchronized
    fun provisionRegisteredSkills(skills: SkillRegistry): List<CompiledMotionProfile> {
        val provisioned = mutableListOf<CompiledMotionProfile>()
        skills.all().forEach { skill ->
            val version = PROFILE_VERSION
            bindings.find(skill.id)?.let { existing ->
                require(existing.version == version) {
                    "Skill motion version changed; explicit migration is required for " + skill.id
                }
                require(profiles.get(existing.profileId) != null) {
                    "Skill points to a missing compiled motion profile: " + skill.id
                }
                return@forEach
            }

            val profileClass = profileClassFor(skill.id)
            val profileId = "skill." + skill.id + "@" + version
            val compiled = compiler.compile(
                SkillMotionManifest(
                    capabilityId = "skill." + skill.id,
                    capabilityVersion = version,
                    profileClass = profileClass,
                    states = SkillMotionState.entries.toSet(),
                    events = SkillMotionEvent.entries.toSet(),
                    progressSource = "workflow.step-events;registered-skill-adapter;verification-result",
                    accessibilityLabels = SkillMotionState.entries.associateWith(::labelFor),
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
            )
            require(compiled.id == profileId)
            profiles.put(compiled)
            try {
                bindings.bind(
                    RegisteredSkillMotionBinding(
                        skillId = skill.id,
                        profileId = compiled.id,
                        profileClass = profileClass,
                        version = version
                    )
                )
                provisioned += compiled
            } catch (failure: Throwable) {
                profiles.remove(compiled.id)
                throw failure
            }
        }
        return provisioned.toList()
    }

    private fun profileClassFor(skillId: String): MotionProfileClass = when {
        skillId.contains("voice") || skillId.contains("sound") -> MotionProfileClass.VOICE
        skillId.contains("research") -> MotionProfileClass.RESEARCH
        skillId.contains("git") -> MotionProfileClass.GIT
        skillId.contains("browser") -> MotionProfileClass.BROWSER
        skillId.contains("mcp") || skillId.contains("youtube") -> MotionProfileClass.CONNECTOR
        skillId.contains("device") || skillId.contains("android") -> MotionProfileClass.DEVICE
        skillId.contains("creator") || skillId.contains("video") ||
            skillId.contains("thumbnail") || skillId.contains("motion_graphics") ->
            MotionProfileClass.CREATOR
        else -> MotionProfileClass.GENERIC
    }

    private fun labelFor(state: SkillMotionState): String = when (state) {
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

    private companion object {
        const val PROFILE_VERSION = "1.0.0"
    }
}
