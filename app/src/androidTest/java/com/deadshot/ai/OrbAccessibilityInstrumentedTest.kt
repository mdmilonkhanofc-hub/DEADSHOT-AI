package com.deadshot.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.audio.AudioUiMode
import com.deadshot.ai.core.character.AssistantCharacterMode
import com.deadshot.ai.core.motion.MotionState
import com.deadshot.ai.ui.DeadshotTheme
import com.deadshot.ai.ui.Orb
import com.deadshot.ai.ui.OrbControlSurface
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbAccessibilityInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun orbControlSurfaceContainsSystemAndAgentRosterButNoRemovedDestinations() {
        compose.setContent {
            DeadshotTheme {
                OrbControlSurface(onDismiss = {}, onOpenSystem = {})
            }
        }

        compose.onNodeWithText("System settings & diagnostics").assertIsDisplayed()
        compose.onNodeWithText("AGENT ROSTER").assertIsDisplayed()
        compose.onNodeWithText("NEXA").assertIsDisplayed()
        compose.onNodeWithContentDescription("NEXA agent avatar").assertIsDisplayed()
        compose.onNodeWithText("MUSE").assertIsDisplayed()
        compose.onNodeWithTag("orb-agent-roster").performScrollToNode(hasText("ATLAS"))
        compose.onNodeWithText("ATLAS").assertIsDisplayed()
        compose.onNodeWithText("Fullboard").assertDoesNotExist()
        compose.onNodeWithText("Browser").assertDoesNotExist()
    }

    @Test
    fun offlineOrbAnnouncesLocalModeInsteadOfCloudReadiness() {
        compose.setContent {
            DeadshotTheme {
                Orb(
                    state = MotionState.IDLE,
                    audioMode = AudioUiMode.IDLE,
                    characterMode = AssistantCharacterMode.NORMAL,
                    connectivityState = com.deadshot.ai.core.network.ConnectivityState.OFFLINE_LOCAL
                )
            }
        }

        compose.onNodeWithContentDescription(
            "DEADSHOT অফলাইন লোকাল মোডে প্রস্তুত; ক্লাউড সংযোগ নেই"
        ).assertIsDisplayed()
    }

    @Test
    fun idleOrbExposesAccessibleName() {
        compose.setContent {
            DeadshotTheme {
                Orb(
                    state = MotionState.IDLE,
                    audioMode = AudioUiMode.IDLE,
                    characterMode = AssistantCharacterMode.NORMAL
                )
            }
        }

        compose.onNodeWithContentDescription("DEADSHOT প্রস্তুত").assertIsDisplayed()
    }
}
