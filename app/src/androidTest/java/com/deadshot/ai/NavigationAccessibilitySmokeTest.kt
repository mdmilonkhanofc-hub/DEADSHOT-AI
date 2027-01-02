package com.deadshot.ai

import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun sendCharacterModeCommand(command: String) {
        compose.onNodeWithTag("chat-composer").performTextInput(command)
        compose.onNodeWithContentDescription("Send message").performClick()
    }

    private fun waitForMode(label: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(label, substring = false)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label, substring = false).assertIsDisplayed()
    }

    private fun waitForConfirmation(text: String) {
        compose.waitUntil(timeoutMillis = 5_000L) {
            compose.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun switchingConversationModesKeepsChatAndNavigationAlive() {
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()

        sendCharacterModeCommand("normal mode")
        waitForConfirmation("Normal mode সক্রিয়")
        waitForMode("NORMAL CHARACTER")

        sendCharacterModeCommand("dark mode")
        waitForConfirmation("Dark mode সক্রিয়")
        waitForMode("DARK CHARACTER")

        sendCharacterModeCommand("normal mode")
        waitForConfirmation("Normal mode সক্রিয়")
        waitForMode("NORMAL CHARACTER")

        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        compose.onNodeWithText("AI model providers").assertIsDisplayed()
    }

    @Test
    fun drawerNavigatesBetweenChatHistoryAndSettings() {
        compose.onNodeWithText("Chat").assertIsDisplayed()

        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()

        compose.onNodeWithText("Browser").assertDoesNotExist()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("History").assertIsDisplayed().performClick()
        compose.onNodeWithText("History").assertIsDisplayed()
        compose.onNodeWithText("Search chat history").assertIsDisplayed()

        compose.onNodeWithContentDescription("Open navigation").performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        compose.onNodeWithText("AI model providers").assertIsDisplayed()
        compose.onNodeWithTag("settings-scroll")
            .performScrollToNode(hasText("Plugins"))
        compose.onNodeWithText("Plugins").assertIsDisplayed()
        compose.onNodeWithText("Search apps and services").assertIsDisplayed()
        compose.onNodeWithText("Connect YouTube · read-only").assertIsDisplayed()
        compose.onNodeWithText("All categories").performClick()
        compose.onNodeWithText("Development").performClick()
        compose.onNodeWithText("GitHub").assertIsDisplayed()
        compose.onNodeWithText("Gmail").assertDoesNotExist()
        compose.onNodeWithText("MCP HTTPS endpoint").assertDoesNotExist()
        compose.onNodeWithText("GitHub personal access token").assertDoesNotExist()
    }

    @Test
    fun browserRemainsInternalAndDocumentStudioKeepsBackNavigation() {
        compose.onNodeWithText("Open browser").assertDoesNotExist()
        compose.onNodeWithText("Browser").assertDoesNotExist()

        compose.onNodeWithText("Open Document Studio")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("Output format").assertIsDisplayed()
        compose.onNodeWithText("Import DOCX, XLSX, CSV or TXT").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()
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
        compose.onNodeWithContentDescription("Start voice listening")
            .assertIsDisplayed()
            .assertHasClickAction()
        compose.onNodeWithContentDescription("Send message")
            .assertIsDisplayed()
    }
}
