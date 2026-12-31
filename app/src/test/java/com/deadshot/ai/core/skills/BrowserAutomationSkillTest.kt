package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.browser.BrowserSessionController
import com.deadshot.ai.core.domain.ActionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAutomationSkillTest {
    private fun skill(): BrowserAutomationSkill {
        val profile = requireNotNull(ProfessionalSkillCatalog.find("browser_automation"))
        return BrowserAutomationSkill(profile, BrowserSessionController())
    }

    private fun task(instruction: String) = BrainTask(
        id = "browser-contract-001",
        instruction = instruction,
        skillId = "browser_automation",
        actionKind = ActionKind.SCROLL_OR_SEARCH
    )

    @Test fun onlyReadOnlyBrowserActionsAreAccepted() = runBlocking {
        val result = skill().execute(
            task("BROWSER_ACTION: CLICK\nBROWSER_URL: https://example.com")
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("read-only"))
    }

    @Test fun rejectsHttpAndMissingUrlBeforeLoading() = runBlocking {
        val http = skill().execute(
            task("BROWSER_ACTION: OPEN_AND_INSPECT\nBROWSER_URL: http://example.com")
        )
        val missing = skill().execute(
            task("BROWSER_ACTION: OPEN_AND_INSPECT")
        )
        assertTrue(http.isFailure)
        assertTrue(missing.isFailure)
    }

    @Test fun approvedContractDoesNotGrantBrowserInteractionCapabilities() {
        assertFalse(
            skill().requiresOwnerApproval(
                task("BROWSER_ACTION: OPEN_AND_INSPECT\nBROWSER_URL: https://example.com")
            )
        )
        // Approval is unnecessary only because this adapter is strictly read-only.
        // It never exposes click/fill/submit operations through the skill contract.
    }
}
