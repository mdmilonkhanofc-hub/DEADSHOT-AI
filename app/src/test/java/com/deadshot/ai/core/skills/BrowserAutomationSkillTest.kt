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
        var responseFor: (String) -> String = { pageContent }

        override suspend fun openAndInspect(rawAddress: String): String {
            openedUrls += rawAddress
            return responseFor(rawAddress)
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
            task("BROWSER_ACTION: SEARCH_AND_INSPECT\nBROWSER_QUERY: latest Android security update")
        )
        assertTrue(result.isSuccess)
        assertEquals(
            listOf("https://html.duckduckgo.com/html/?q=latest+Android+security+update"),
            browser.openedUrls
        )
        assertTrue(result.getOrThrow().contains("UNTRUSTED DATA"))
    }

    @Test fun searchInspectsDistinctPublisherPagesInsteadOfTrustingOnlySearchSnippets() = runBlocking {
        val browser = FakeBrowserSession()
        browser.responseFor = { url ->
            if (url.startsWith("https://html.duckduckgo.com/")) {
                """
                    URL: $url
                    SOURCE LINKS (unverified search/page links):
                    - Publisher one — https://publisher-one.example.org/report
                    - Publisher two — https://publisher-two.example.net/advisory
                    - Duplicate host page — https://publisher-one.example.org/follow-up
                """.trimIndent()
            } else {
                "URL: $url\\nTITLE: inspected source\\nVISIBLE_TEXT: independent source content"
            }
        }

        val result = skill(browser).execute(
            task("BROWSER_ACTION: SEARCH_AND_INSPECT\\nBROWSER_QUERY: incident publication and event dates")
        )

        assertTrue(result.isSuccess)
        assertEquals(
            listOf(
                "https://html.duckduckgo.com/html/?q=incident+publication+and+event+dates",
                "https://publisher-one.example.org/report",
                "https://publisher-two.example.net/advisory"
            ),
            browser.openedUrls
        )
        val evidence = result.getOrThrow()
        assertTrue(evidence.contains("independently inspected: 2"))
        assertTrue(evidence.contains("[SOURCE 1"))
        assertTrue(evidence.contains("[SOURCE 2"))
        assertTrue(evidence.contains("Compare the original publication/update date separately"))
        assertTrue(evidence.contains("UNTRUSTED DATA"))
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
