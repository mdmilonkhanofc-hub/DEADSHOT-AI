package com.deadshot.ai.core.board

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardSkillPermissionPolicyTest {
    @Test fun allDarkOnlySkillsAreDeniedToNormalAndAllowedToDark() {
        BoardSkillPermissionPolicy.darkOnlySkillIds().forEach { skill ->
            assertFalse(BoardSkillPermissionPolicy.isAllowed(BoardTeamId.NORMAL, skill))
            assertTrue(BoardSkillPermissionPolicy.isAllowed(BoardTeamId.DARK, skill))
        }
    }

    @Test fun sharedSkillsRemainAvailableToBothBoards() {
        listOf("research_verification", "github_repository", "workflow_orchestrator").forEach { skill ->
            assertTrue(BoardSkillPermissionPolicy.isAllowed(BoardTeamId.NORMAL, skill))
            assertTrue(BoardSkillPermissionPolicy.isAllowed(BoardTeamId.DARK, skill))
        }
    }
}
