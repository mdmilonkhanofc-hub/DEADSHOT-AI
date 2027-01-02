package com.deadshot.ai

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.documents.OfficeArtifactEngine
import com.deadshot.ai.core.documents.OfficeArtifactFormat
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import com.deadshot.ai.ui.MotionFrameClockTestControl
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    private val composeRule = createAndroidComposeRule<MainActivity>()

    private val freezeMotionForUiTest = object : TestRule {
        override fun apply(base: Statement, description: Description): Statement =
            object : Statement() {
                override fun evaluate() {
                    MotionFrameClockTestControl.freezeContinuousUpdates = true
                    try {
                        base.evaluate()
                    } finally {
                        MotionFrameClockTestControl.freezeContinuousUpdates = false
                    }
                }
            }
    }

    @get:Rule
    val rules: TestRule = RuleChain.outerRule(freezeMotionForUiTest).around(composeRule)

    private fun sendCharacterModeCommand(command: String) {
        composeRule.onNodeWithTag("chat-composer").performTextInput(command)
        composeRule.onNodeWithContentDescription("Send message").performClick()
    }

    private fun waitForDisplayedText(text: String) {
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeRule.onAllNodesWithText(text, substring = false)[0].assertIsDisplayed()
            }.isSuccess
        }
    }

    private fun waitForDisplayedDescription(description: String) {
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeRule.onAllNodesWithContentDescription(description)[0].assertIsDisplayed()
            }.isSuccess
        }
    }

    private fun waitForMode(label: String) {
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText(label, substring = false)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForConfirmation(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun switchingConversationModesKeepsChatAndNavigationAlive() {
        composeRule.onAllNodesWithText("DEADSHOT AI", substring = false)[0].assertIsDisplayed()

        sendCharacterModeCommand("normal mode")
        waitForConfirmation("Normal mode সক্রিয়")
        waitForMode("NORMAL CHARACTER")

        sendCharacterModeCommand("dark mode")
        waitForConfirmation("Dark mode সক্রিয়")
        waitForMode("DARK CHARACTER")

        sendCharacterModeCommand("normal mode")
        waitForConfirmation("Normal mode সক্রিয়")
        waitForMode("NORMAL CHARACTER")

        composeRule.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("AI model providers"))
        composeRule.onNodeWithText("AI model providers").assertIsDisplayed()
    }

    @Test
    fun drawerNavigatesBetweenChatHistoryAndSettings() {
        composeRule.onAllNodesWithText("Chat", substring = false)[0].assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()

        composeRule.onNodeWithText("Browser").assertDoesNotExist()
        composeRule.onNodeWithText("Studio").assertDoesNotExist()
        composeRule.onNodeWithText("History", substring = false).assertIsDisplayed().performClick()
        waitForDisplayedText("Search chat history")
        composeRule.onNodeWithText("Search chat history").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Open navigation").performClick()
        composeRule.onNodeWithText("Settings").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("AI model providers"))
        composeRule.onNodeWithText("AI model providers").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("Plugins"))
        composeRule.onNodeWithText("Plugins").assertIsDisplayed()
        composeRule.onNodeWithText("Search apps and services").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("Connect YouTube · read-only"))
        composeRule.onNodeWithText("Connect YouTube · read-only").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("All categories"))
        composeRule.onNodeWithText("All categories").performClick()
        composeRule.onNodeWithText("Development").performClick()
        composeRule.onNodeWithText("GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Gmail").assertDoesNotExist()
        composeRule.onNodeWithText("MCP HTTPS endpoint").assertDoesNotExist()
        composeRule.onNodeWithText("GitHub personal access token").assertDoesNotExist()
    }

    @Test
    fun browserRemainsInternalAndDocumentStudioKeepsBackNavigation() {
        composeRule.onNodeWithText("Open browser").assertDoesNotExist()
        composeRule.onNodeWithText("Browser").assertDoesNotExist()

        composeRule.onNodeWithText("Open Document Studio", substring = false)
            .performScrollTo()
            .assertHasClickAction()
            .performClick()
        waitForDisplayedText("Output format")
        composeRule.onNodeWithText("Import DOCX, XLSX, CSV or TXT", substring = false)
            .performScrollTo()
            .assertIsDisplayed()
        waitForDisplayedDescription("Return to Chat")
        composeRule.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        composeRule.onAllNodesWithText("DEADSHOT AI", substring = false)[0].assertIsDisplayed()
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
        composeRule.onNodeWithContentDescription("DEADSHOT প্রস্তুত").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Open navigation")
            .assertIsDisplayed()
            .assertHasClickAction()
        waitForDisplayedDescription("Start voice listening")
        composeRule.onNodeWithContentDescription("Start voice listening")
            .assertHasClickAction()
        composeRule.onNodeWithContentDescription("Send message")
            .assertIsDisplayed()
    }
}
