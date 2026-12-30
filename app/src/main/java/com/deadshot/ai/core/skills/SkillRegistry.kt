package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.SkillVerificationReceipt

interface DeadshotSkill {
    val id: String
    val displayName: String

    /** Opt-in only for adapters proven safe to run beside other independent Skills. */
    val supportsConcurrentExecution: Boolean get() = false

    /** Host-side dynamic gate for skills whose risk depends on a selected connector/tool. */
    fun requiresOwnerApproval(task: BrainTask): Boolean = false

    suspend fun execute(task: BrainTask): Result<String>

    /**
     * Must independently re-open/check the real artifact or external postcondition.
     * Return null when the adapter cannot prove that the requested result exists.
     * Model self-review and a successful execute() call are not verification.
     */
    suspend fun verifyExecution(task: BrainTask, output: String): SkillVerificationReceipt? = null
}

class SkillRegistry {
    private val skills = LinkedHashMap<String, DeadshotSkill>()

    @Synchronized
    fun register(skill: DeadshotSkill) {
        require(skill.id.isNotBlank()) { "Skill id cannot be blank." }
        require(!skills.containsKey(skill.id)) { "A skill with id '${skill.id}' is already registered." }
        skills[skill.id] = skill
    }

    @Synchronized
    fun find(id: String): DeadshotSkill? = skills[id]

    @Synchronized
    fun all(): List<DeadshotSkill> = skills.values.toList()
}
