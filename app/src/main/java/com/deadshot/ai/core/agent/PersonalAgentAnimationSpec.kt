package com.deadshot.ai.core.agent

/**
 * Immutable visual-direction manifest for the six owner-facing Personal Agents.
 *
 * The manifest deliberately contains presentation parameters only. It cannot
 * grant skills, change permissions, or claim voice/phoneme data that the audio
 * engine does not expose.
 */
enum class AgentVisualEffect {
    EXECUTIVE_HOLOGRAM,
    CREATIVE_PRISM,
    DIGITAL_PULSE,
    ENGINEERING_REACTOR,
    DEFENSE_SHADOW,
    SYSTEM_ORBIT
}

data class PersonalAgentAnimationSpec(
    val agentId: String,
    val idleCycleMillis: Long,
    val orbitCycleMillis: Long,
    val speechCycleMillis: Long,
    val particleCount: Int,
    val effect: AgentVisualEffect
) {
    init {
        require(agentId.matches(Regex("[a-z][a-z0-9_-]{1,31}")))
        require(idleCycleMillis in 1_200L..12_000L)
        require(orbitCycleMillis in 1_000L..16_000L)
        require(speechCycleMillis in 160L..900L)
        require(particleCount in 2..8)
    }
}

/** Six distinct, deterministic visual identities for the six male characters. */
object PersonalAgentAnimationCatalog {
    private val specs = listOf(
        PersonalAgentAnimationSpec("nexa", 2_700L, 7_200L, 310L, 4, AgentVisualEffect.EXECUTIVE_HOLOGRAM),
        PersonalAgentAnimationSpec("muse", 3_400L, 9_100L, 250L, 6, AgentVisualEffect.CREATIVE_PRISM),
        PersonalAgentAnimationSpec("pulse", 2_100L, 5_600L, 220L, 7, AgentVisualEffect.DIGITAL_PULSE),
        PersonalAgentAnimationSpec("forge", 2_500L, 6_400L, 290L, 5, AgentVisualEffect.ENGINEERING_REACTOR),
        PersonalAgentAnimationSpec("phantom", 4_100L, 10_800L, 360L, 3, AgentVisualEffect.DEFENSE_SHADOW),
        PersonalAgentAnimationSpec("atlas", 3_000L, 8_300L, 330L, 8, AgentVisualEffect.SYSTEM_ORBIT)
    )
    private val byId = specs.associateBy { it.agentId }

    init {
        require(byId.size == 6) { "Personal Agent animation IDs must be unique." }
        require(specs.map { it.effect }.distinct().size == 6) { "Every Personal Agent needs a distinct visual effect." }
    }

    fun all(): List<PersonalAgentAnimationSpec> = specs.toList()

    fun find(agentId: String): PersonalAgentAnimationSpec? = byId[agentId]

    fun forAgent(agentId: String): PersonalAgentAnimationSpec =
        find(agentId) ?: run {
            require(agentId.matches(Regex("[a-z][a-z0-9_-]{1,31}")))
            val hash = agentId.hashCode()
            val effects = AgentVisualEffect.values()
            PersonalAgentAnimationSpec(
                agentId, 2_400L + Math.floorMod(hash, 4_000).toLong(),
                3_200L + Math.floorMod(hash / 7, 8_000).toLong(),
                210L + Math.floorMod(hash / 13, 480).toLong(),
                3 + Math.floorMod(hash / 19, 6), effects[Math.floorMod(hash, effects.size)]
            )
        }
}
