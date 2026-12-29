package com.deadshot.ai

import androidx.compose.ui.test.assertDoesNotExist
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationAccessibilitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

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
            .performScrollToNode(hasText("GitHub REST connector"))
        compose.onNodeWithText("GitHub REST connector").assertIsDisplayed()
        compose.onNodeWithText("GitHub personal access token").assertIsDisplayed()
    }

    @Test
    fun browserAndDocumentStudioAreContextualSurfacesWithBackNavigation() {
        compose.onNodeWithText("Open browser")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("HTTPS address").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()

        compose.onNodeWithText("Open Document Studio")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("Output format").assertIsDisplayed()
        compose.onNodeWithContentDescription("Return to Chat")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("DEADSHOT AI").assertIsDisplayed()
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
