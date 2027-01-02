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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.ui.MotionTestOverrides
import com.deadshot.ai.core.documents.OfficeArtifactEngine
import com.deadshot.ai.core.documents.OfficeArtifactFormat
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private var previousDeterministicMotion = false

    @Before
    fun pauseContinuousProductMotionForDeterministicUiTests() {
        // Restore the process-global test override after each test; otherwise later
        // instrumentation classes can accidentally inherit zero-scaled app motion.
        previousDeterministicMotion = MotionTestOverrides.deterministic
        MotionTestOverrides.deterministic = true
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @After
    fun restoreProductMotionAfterUiTest() {
        MotionTestOverrides.deterministic = previousDeterministicMotion
    }

    private fun settleMotionTransitions() {
        // Compose auto-advances finite entrance and scroll animations. Drawer motion
        // is already zero-scaled by MotionTestOverrides in instrumentation.
        compose.waitForIdle()
    }

    private fun openWorkspace(title: String) {
        // Specialist surfaces are opened contextually from Chat, not exposed as permanent
        // primary navigation destinations.
        compose.onNode(hasSetTextAction())
            .performTextInput("Open $title")
        compose.onNodeWithContentDescription("Send message")
            .assertHasClickAction()
            .performClick()
        // Sending the command is asynchronous: Compose becoming idle does not mean
        // the ViewModel has delivered the contextual-surface request yet. Wait for the
        // actual navigation state instead of racing the event channel on fast emulators.
        waitForContentDescription("Return to Chat")
        compose.onNodeWithContentDescription("Return to Chat").assertHasClickAction()
        settleMotionTransitions()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 15_000L) {
            val matches = compose.onAllNodesWithText(text, substring = false)
            matches.fetchSemanticsNodes().indices.any { index ->
                runCatching { matches[index].assertIsDisplayed() }.isSuccess
            }
        }
    }

    private fun waitForContentDescription(description: String) {
        compose.waitUntil(timeoutMillis = 15_000L) {
            val matches = compose.onAllNodesWithContentDescription(description)
            matches.fetchSemanticsNodes().indices.any { index ->
                runCatching {
                    matches[index].assertIsDisplayed().assertHasClickAction()
                }.isSuccess
            }
        }
    }

    private fun waitForAccessibleControl(vararg descriptions: String) {
        require(descriptions.isNotEmpty()) { "At least one accessible label is required." }
        var visibleDescription: String? = null
        compose.waitUntil(timeoutMillis = 15_000L) {
            visibleDescription = descriptions.firstOrNull { description ->
                val matches = compose.onAllNodesWithContentDescription(description)
                matches.fetchSemanticsNodes().indices.any { index ->
                    runCatching {
                        matches[index].assertIsDisplayed().assertHasClickAction()
                    }.isSuccess
                }
            }
            visibleDescription != null
        }
        compose.onNodeWithContentDescription(requireNotNull(visibleDescription))
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test(timeout = 90_000)
    fun drawerNavigatesBetweenChatHistoryAndSettings() {
        waitForText("Chat")

        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()

        // assertDoesNotExist is a SemanticsNodeInteraction member, not a top-level import.
        compose.onNodeWithText("Browser").assertDoesNotExist()
        compose.onNodeWithText("Fullboard").assertDoesNotExist()
        compose.onNodeWithText("Studio").assertDoesNotExist()
        compose.onNodeWithText("History").assertIsDisplayed().performClick()
        settleMotionTransitions()
        waitForText("Search chat history")

        compose.onNodeWithContentDescription("Open navigation").performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Settings").assertIsDisplayed().performClick()
        settleMotionTransitions()
        compose.onNodeWithText("AI model providers", substring = false)
            .assertIsDisplayed()
            .performClick()
        settleMotionTransitions()
        waitForText("API key")
        compose.onNodeWithText("← All Settings").performClick()
        settleMotionTransitions()

        // The Settings category chips are horizontally scrollable on phone-sized screens.
        // Bring Integrations into the viewport before asserting visibility and selecting it.
        compose.onNodeWithTag("settings-category-filters")
            .performScrollToNode(hasText("Integrations"))
        compose.onAllNodesWithText("Integrations", substring = false)[0]
            .assertIsDisplayed()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Plugin Marketplace", substring = false)
            .assertIsDisplayed()
            .performClick()
        settleMotionTransitions()
        waitForText("PLUGIN MARKETPLACE")
        waitForText("SUPPORTED APPS")
        compose.onNodeWithText("Connectors", substring = false).assertDoesNotExist()
        compose.onNodeWithText("MCP HTTPS endpoint", substring = false).assertDoesNotExist()
        compose.onNodeWithText("GitHub fine-grained personal access token", substring = false).assertDoesNotExist()
    }

    @Test(timeout = 90_000)
    fun documentStudioIsAContextualSurfaceWithBackNavigation() {
        openWorkspace("Document Studio")
        waitForText("Output format")
        waitForText("Import DOCX, XLSX, PPTX, CSV or TXT")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("Chat")
    }

    @Test(timeout = 45_000)
    fun browserAndFullboardAreNotUserFacingNavigationDestinations() {
        waitForText("Chat")
        compose.onNodeWithContentDescription("Open navigation")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("Browser", substring = false).assertDoesNotExist()
        compose.onNodeWithText("Fullboard", substring = false).assertDoesNotExist()
        compose.onNodeWithText("Boardroom", substring = false).assertDoesNotExist()
    }

    @Test(timeout = 90_000)
    fun creatorStudioOpensSavedTimelineBrowserAndReturnsToChat() {
        openWorkspace("Creator Studio")
        waitForText("CREATOR STUDIO")
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("Chat")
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
            "[Content_Types].xml" to
                """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to
                """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sales" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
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
            listOf(
                listOf("SHEET Sales"),
                listOf("Name", "Amount"),
                listOf("Alice", "=1+2")
            ),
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


    @Test(timeout = 90_000)
    fun chatIsCleanAndBoardroomAndAgentsHaveNoVisualNavigationRoute() {
        waitForText("Chat")
        compose.onNodeWithText("SYSTEM DASHBOARD", substring = false).assertDoesNotExist()
        compose.onNodeWithText("AGENT BOARD ROOM", substring = false).assertDoesNotExist()
        compose.onNodeWithText("PERSONAL AGENT CENTER", substring = false).assertDoesNotExist()
        compose.onNodeWithText("SCREEN INTELLIGENCE", substring = false).assertDoesNotExist()

        openWorkspace("System Dashboard")
        waitForText("SYSTEM DASHBOARD")
        compose.onNodeWithText("SCREEN INTELLIGENCE", substring = false).assertIsDisplayed()
        waitForText("DEVICE DIAGNOSTICS")
        compose.onNodeWithTag("system-dashboard-scroll")
            .performScrollToNode(hasText("Available RAM"))
        waitForText("Available RAM")
        compose.onNodeWithTag("system-dashboard-scroll")
            .performScrollToNode(hasText("Available internal storage"))
        waitForText("Available internal storage")
        compose.onNodeWithText("Details", substring = false)
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        compose.onNodeWithText("PHASE 0–9 ACCEPTANCE", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        settleMotionTransitions()
        waitForText("Chat")
    }

    @Test(timeout = 45_000)
    fun navigationAndVoiceControlsExposeAccessibleNames() {
        // This integration test also runs when earlier tests have populated Chat.
        waitForText("Chat")
        compose.onNodeWithContentDescription("Open navigation")
            .assertIsDisplayed()
            .assertHasClickAction()
        // The toggle's accessible name reflects the persisted owner preference.
        waitForAccessibleControl("Turn voice mode on", "Turn voice mode off")
        waitForContentDescription("Send message")
    }
}
