package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask

/**
 * Dark-only role boundary for the already-registered GitHub repository engine.
 * The underlying adapter remains the sole implementation of API scope,
 * mutation approval and independent read-back verification.
 */
class DarkAdvancedCodingSkill(
    private val profile: ProfessionalSkillProfile,
    private val repositorySkill: GitHubRepositorySkill
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override fun requiresOwnerApproval(task: BrainTask): Boolean {
        require(task.skillId == id) { "Task skill ID does not match Dark Advanced Coding." }
        requireSupportedAction(task)
        return repositorySkill.requiresOwnerApproval(task.copy(skillId = repositorySkill.id))
    }

    override suspend fun execute(task: BrainTask): Result<String> {
        require(task.skillId == id) { "Task skill ID does not match Dark Advanced Coding." }
        requireSupportedAction(task)
        return repositorySkill.execute(task.copy(skillId = repositorySkill.id))
    }

    override suspend fun verifyExecution(task: BrainTask, output: String) =
        repositorySkill.verifyExecution(
            task.copy(skillId = repositorySkill.id),
            output
        )?.copy(skillId = id)

    private fun requireSupportedAction(task: BrainTask) {
        val action = ACTION.find(task.instruction)?.groupValues?.get(1)?.uppercase()
            ?: throw IllegalArgumentException("GITHUB_ACTION is required for Dark Advanced Coding.")
        require(action in ALLOWED_ACTIONS) {
            "Dark Advanced Coding does not support this GitHub action: $action"
        }
    }

    private companion object {
        val ACTION = Regex("(?im)^GITHUB_ACTION:\\s*([A-Z_]+)\\s*$")
        val ALLOWED_ACTIONS = setOf(
            "VERIFY_IDENTITY", "LIST_REPOSITORIES", "LIST_BRANCHES", "LIST_COMMITS",
            "LIST_TREE", "COMPARE_BRANCHES", "READ_FILE", "CREATE_BRANCH", "WRITE_FILE",
            "LIST_PULL_REQUESTS", "CREATE_PULL_REQUEST"
        )
    }
}
