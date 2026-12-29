package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.github.GitHubRestClient
import com.deadshot.ai.core.domain.ActionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubRepositorySkillTest {
    private fun skill() = GitHubRepositorySkill(
        requireNotNull(ProfessionalSkillCatalog.find("github_repository")),
        GitHubRestClient { null }
    )

    private fun task(instruction: String) = BrainTask(
        id = "github-contract-001",
        instruction = instruction,
        skillId = "github_repository",
        actionKind = ActionKind.EDIT_LOCAL_DRAFT
    )

    @Test fun rejectsUnsupportedDeleteAndArbitraryActions() = runBlocking {
        val result = skill().execute(task("GITHUB_ACTION: DELETE_REPOSITORY\nGITHUB_OWNER: owner\nGITHUB_REPOSITORY: repo"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Unsupported GitHub action"))
    }

    @Test fun verifyIdentityFailsClosedWithoutAnEncryptedToken() = runBlocking {
        val result = skill().execute(task("GITHUB_ACTION: VERIFY_IDENTITY"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("not connected"))
    }

    @Test fun connectorDoesNotTreatRemoteReadAsAnApprovalBearingPayment() {
        assertFalse(skill().requiresOwnerApproval(task("GITHUB_ACTION: READ_FILE")))
        assertFalse(skill().requiresOwnerApproval(task("GITHUB_ACTION: LIST_TREE")))
        assertFalse(skill().requiresOwnerApproval(task("GITHUB_ACTION: COMPARE_BRANCHES")))
    }

    @Test fun branchCreationRequiresOwnerApproval() {
        assertTrue(skill().requiresOwnerApproval(task("GITHUB_ACTION: CREATE_BRANCH")))
    }

    @Test fun repositoryMutationsRequireOwnerApprovalWithoutStandingAuthority() {
        assertTrue(skill().requiresOwnerApproval(task("GITHUB_ACTION: WRITE_FILE")))
        assertTrue(skill().requiresOwnerApproval(task("GITHUB_ACTION: CREATE_ISSUE")))
        assertTrue(skill().requiresOwnerApproval(task("GITHUB_ACTION: CREATE_PULL_REQUEST")))
    }
}
