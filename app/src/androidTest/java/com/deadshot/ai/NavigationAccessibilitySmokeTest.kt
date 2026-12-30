package com.deadshot.ai

import android.Manifest
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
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
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val grantRuntimePermissionBeforeLaunchingActivity = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO))
        .around(compose)

    @Before
    fun pauseContinuousProductMotionForDeterministicUiTests() {
        // The production app intentionally publishes a perpetual frame clock.
        // Pause Compose test time so Espresso can become idle between actions.
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_000L)
    }

    private fun settleMotionTransitions() {
        compose.mainClock.advanceTimeBy(800L)
    }

    @Test
    fun drawerNavigatesBetweenChatHistoryAndSettings() {
        compose.onNodeWithText("Chat").assertIsDisplayed()

        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()

        // assertDoesNotExist is a SemanticsNodeInteraction member, not a top-level import.
        compose.onNodeWithText("Browser").assertDoesNotExist()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("History").assertIsDisplayed().performClick()
        compose.onNodeWithText("History").assertIsDisplayed()
        compose.onNodeWithText("Search chat history").assertIsDisplayed()

        compose.onNodeWithContentDescription("Open navigation").performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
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
        compose.onNodeWithText("Open browser")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("HTTPS address").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()

        compose.onNodeWithText("Open Document Studio")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Output format").assertIsDisplayed()
        compose.onNodeWithText("Import DOCX, XLSX, CSV or TXT").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()
    }

    @Test
    fun personalAgentCenterOpensAndReturnsToChat() {
        compose.onNodeWithText("Personal Agent Center")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("PERSONAL AGENT CENTER").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Open browser").assertIsDisplayed()
    }

    @Test
    fun personalAgentWorkspaceOpensIsolatedPrivateConversation() {
        compose.onNodeWithText("Personal Agent Center")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithTag("personal-agent-workspace-list")
            .performScrollToNode(hasText("OPEN PRIVATE CONVERSATION"))
        compose.onNodeWithText("OPEN PRIVATE CONVERSATION")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("BACK TO AGENTS").assertIsDisplayed()
        compose.onNodeWithText("Private encrypted conversation loaded.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Open browser").assertIsDisplayed()
    }

    @Test
    fun creatorStudioOpensSavedTimelineBrowserAndReturnsToChat() {
        compose.onNodeWithText("Creator Studio")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("CREATOR STUDIO").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Open browser").assertIsDisplayed()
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
    fun homeOrbAndNavigationControlExposeAccessibleNames() {
        compose.onNodeWithContentDescription("DEADSHOT প্রস্তুত").assertIsDisplayed()
        compose.onNodeWithContentDescription("Open navigation")
            .assertIsDisplayed()
            .assertHasClickAction()
        compose.onNodeWithContentDescription("Turn voice mode off")
            .assertIsDisplayed()
            .assertHasClickAction()
        compose.onNodeWithContentDescription("Send message")
            .assertIsDisplayed()
    }
}
