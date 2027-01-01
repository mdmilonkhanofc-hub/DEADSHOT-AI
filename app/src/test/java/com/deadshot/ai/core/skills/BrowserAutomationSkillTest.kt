package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.browser.BrowserSessionReader
import com.deadshot.ai.core.domain.ActionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAutomationSkillTest {
    private class FakeBrowserSession : BrowserSessionReader {
        val openedUrls = mutableListOf<String>()
        var pageContent = "Example page content"

        override suspend fun openAndInspect(rawAddress: String): String {
            openedUrls += rawAddress
            return pageContent
        }

        override suspend fun inspectCurrentPage(): String = pageContent
    }

    private fun skill(browser: BrowserSessionReader = FakeBrowserSession()): BrowserAutomationSkill {
        val profile = requireNotNull(ProfessionalSkillCatalog.find("browser_automation"))
        return BrowserAutomationSkill(profile, browser)
    }

    private fun task(instruction: String) = BrainTask(
        id = "browser-contract-001",
        instruction = instruction,
        skillId = "browser_automation",
        actionKind = ActionKind.SCROLL_OR_SEARCH
    )

    @Test fun onlyReadOnlyBrowserActionsAreAccepted() = runBlocking {
        val browser = FakeBrowserSession()
        val result = skill(browser).execute(
            task("BROWSER_ACTION: CLICK\nBROWSER_URL: https://example.com")
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("read-only"))
        assertTrue(browser.openedUrls.isEmpty())
    }

    @Test fun rejectsHttpAndMissingUrlBeforeLoading() = runBlocking {
        val browser = FakeBrowserSession()
        val adapter = skill(browser)
        val http = adapter.execute(
            task("BROWSER_ACTION: OPEN_AND_INSPECT\nBROWSER_URL: http://example.com")
        )
        val missing = adapter.execute(task("BROWSER_ACTION: OPEN_AND_INSPECT"))
        assertTrue(http.isFailure)
        assertTrue(missing.isFailure)
        assertTrue(browser.openedUrls.isEmpty())
    }

    @Test fun approvedContractDoesNotGrantBrowserInteractionCapabilities() {
        assertFalse(
            skill().requiresOwnerApproval(
                task("BROWSER_ACTION: OPEN_AND_INSPECT\nBROWSER_URL: https://example.com")
            )
        )
    }

    @Test fun searchQueryUsesInternalHttpsResearchEndpointAndReturnsUntrustedData() = runBlocking {
        val browser = FakeBrowserSession()
        val result = skill(browser).execute(
            task("BROWSER_ACTION: SEARCH_AND_INSPECT\\nBROWSER_QUERY: latest Android security update")
        )
        assertTrue(result.isSuccess)
        assertEquals(
            listOf("https://html.duckduckgo.com/html/?q=latest+Android+security+update"),
            browser.openedUrls
        )
        assertTrue(result.getOrThrow().contains("UNTRUSTED DATA"))
    }

    @Test fun validHttpsInspectionReturnsPageContentAsUntrustedData() = runBlocking {
        val browser = FakeBrowserSession()
        val result = skill(browser).execute(
            task("BROWSER_ACTION: OPEN_AND_INSPECT\nBROWSER_URL: https://example.com")
        )
        assertTrue(result.isSuccess)
        assertEquals(listOf("https://example.com"), browser.openedUrls)
        assertTrue(result.getOrThrow().contains("UNTRUSTED DATA"))
        assertTrue(result.getOrThrow().contains("Example page content"))
    }
}
