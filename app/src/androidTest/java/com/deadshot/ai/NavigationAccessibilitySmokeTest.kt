package com.deadshot.ai

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.documents.OfficeArtifactEngine
import com.deadshot.ai.core.documents.OfficeArtifactFormat
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun pauseContinuousProductMotionForDeterministicUiTests() {
        // Keep the perpetual product frame clock deterministic, but explicitly advance
        // startup frames after the activity has composed so bounded entrances can finish.
        compose.mainClock.autoAdvance = false
        repeat(75) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun settleMotionTransitions() {
        // Step the frame clock rather than jumping the clock once. A destination's
        // LaunchedEffect may only subscribe to its first frame after the click recomposes.
        repeat(90) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun openWorkspace(title: String) {
        // Specialist surfaces are opened contextually from Chat, not exposed as permanent
        // primary navigation destinations.
        compose.onNode(hasSetTextAction())
            .performTextInput("Open $title")
        compose.onNodeWithContentDescription("Send message")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText(title, substring = false).assertIsDisplayed()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithText(text, substring = false).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText(text, substring = false)[0].assertIsDisplayed()
    }

    private fun waitForTag(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForContentDescription(description: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(description).assertIsDisplayed()
    }

    @Test
    fun drawerNavigatesBetweenChatHistoryAndSettings() {
        waitForText("Chat")

        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()

        // assertDoesNotExist is a SemanticsNodeInteraction member, not a top-level import.
        compose.onNodeWithText("Browser").assertDoesNotExist()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("History").assertIsDisplayed().performClick()
        settleMotionTransitions()
        waitForText("Search chat history")

        compose.onNodeWithContentDescription("Open navigation").performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        settleMotionTransitions()
        compose.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("AI model providers"))
        compose.onNodeWithText("AI model providers").assertIsDisplayed()
        compose.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("GitHub REST connector"))
        compose.onNodeWithText("GitHub REST connector").assertIsDisplayed()
        compose.onNodeWithText("GitHub personal access token").assertIsDisplayed()
    }

    @Test
    fun browserAndDocumentStudioAreContextualSurfacesWithBackNavigation() {
        openWorkspace("Browser")
        waitForText("HTTPS address")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")

        openWorkspace("Document Studio")
        waitForText("Output format")
        waitForText("Import DOCX, XLSX, CSV or TXT")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")
    }

    @Test
    fun personalAgentCenterOpensAndReturnsToChat() {
        openWorkspace("Personal Agent Center")
        waitForText("PERSONAL AGENT CENTER")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")
    }

    @Test
    fun personalAgentWorkspaceOpensIsolatedPrivateConversation() {
        openWorkspace("Personal Agent Center")
        waitForTag("personal-agent-workspace-list")
        compose.onNodeWithTag("personal-agent-workspace-list")
            .performScrollToNode(hasText("OPEN PRIVATE CONVERSATION"))
        compose.onNodeWithText("OPEN PRIVATE CONVERSATION")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("BACK TO AGENTS")
        waitForText("Private encrypted conversation loaded.")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")
    }

    @Test
    fun creatorStudioOpensSavedTimelineBrowserAndReturnsToChat() {
        openWorkspace("Creator Studio")
        waitForText("CREATOR STUDIO")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")
    }

    @Test
    fun documentStudioImportsDocxAsEditableText() {
        val bytes = officePackage(
            "word/document.xml" to
                """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>Quarterly report</w:t></w:r></w:p><w:p><w:r><w:t>Second paragraph</w:t></w:r></w:p></w:body></w:document>"""
        )
        val imported = OfficeArtifactImportEngine.importBytes(
            bytes,
            OfficeArtifactFormat.DOCX.mimeType,
            "quarterly-report.docx"
        )
        assertEquals("quarterly-report", imported.title)
        assertEquals(OfficeArtifactFormat.DOCX, imported.suggestedFormat)
        assertEquals("Quarterly report\nSecond paragraph", imported.body)
    }

    @Test
    fun documentStudioImportsSpreadsheetWithoutEvaluatingFormulas() {
        val bytes = officePackage(
            "xl/worksheets/sheet1.xml" to
                """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Name</t></is></c><c r="B1" t="inlineStr"><is><t>Amount</t></is></c></row><row r="2"><c r="A2" t="inlineStr"><is><t>Alice</t></is></c><c r="B2"><f>1+2</f><v>3</v></c></row></sheetData></worksheet>"""
        )
        val imported = OfficeArtifactImportEngine.importBytes(
            bytes,
            OfficeArtifactFormat.XLSX.mimeType,
            "sales.xlsx"
        )
        assertEquals(OfficeArtifactFormat.XLSX, imported.suggestedFormat)
        assertEquals(
            listOf(listOf("Name", "Amount"), listOf("Alice", "=1+2")),
            OfficeArtifactEngine.parseCsv(imported.body)
        )
    }

    @Test
    fun officeImportRejectsUnsupportedPdfInsteadOfPretendingToExtractText() {
        assertThrows(UnsupportedOperationException::class.java) {
            OfficeArtifactImportEngine.importBytes(
                byteArrayOf(37, 80, 68, 70),
                OfficeArtifactFormat.PDF.mimeType,
                "scan.pdf"
            )
        }
    }

    private fun officePackage(vararg entries: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }


    @Test
    fun chatIsCleanAndDashboardAndBoardRoomAreDedicatedWorkspaces() {
        waitForText("DEADSHOT AI")
        compose.onNodeWithText("SYSTEM DASHBOARD", substring = false).assertDoesNotExist()
        compose.onNodeWithText("AGENT BOARD ROOM", substring = false).assertDoesNotExist()
        compose.onNodeWithText("SCREEN INTELLIGENCE", substring = false).assertDoesNotExist()

        openWorkspace("System Dashboard")
        waitForText("SYSTEM DASHBOARD")
        waitForText("DEVICE DIAGNOSTICS")
        waitForText("Available RAM")
        waitForText("Available internal storage")
        compose.onNodeWithTag("device-diagnostics-card").assertIsDisplayed()
        compose.onNodeWithText("SCREEN INTELLIGENCE", substring = false).assertIsDisplayed()
        compose.onNodeWithText("Details", substring = false)
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("TEN-PHASE OPERATIONAL EVIDENCE · 0 / 10 ACCEPTED")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()

        openWorkspace("Agent Board Room")
        waitForText("AGENT BOARD ROOM")
        compose.onNodeWithText("Board Meeting-এর বিষয়").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("DEADSHOT AI")
    }

    @Test
    fun homeOrbAndNavigationControlExposeAccessibleNames() {
        waitForContentDescription("DEADSHOT প্রস্তুত")
        compose.onNodeWithContentDescription("Open navigation")
            .assertIsDisplayed()
            .assertHasClickAction()
        waitForContentDescription("Turn voice mode on")
        compose.onNodeWithContentDescription("Turn voice mode on").assertHasClickAction()
        waitForContentDescription("Send message")
    }
}
