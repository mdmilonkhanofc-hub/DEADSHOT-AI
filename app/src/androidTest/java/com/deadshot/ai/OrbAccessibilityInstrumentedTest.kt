package com.deadshot.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.audio.AudioUiMode
import com.deadshot.ai.core.character.AssistantCharacterMode
import com.deadshot.ai.core.motion.MotionState
import com.deadshot.ai.ui.DeadshotTheme
import com.deadshot.ai.ui.Orb
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbAccessibilityInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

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

    @Test
    fun orbTapTogglesVoiceAndLongPressOpensQuickControls() {
        var voiceToggled = false
        var agentsOpened = false
        compose.setContent {
            DeadshotTheme {
                Orb(
                    state = MotionState.IDLE,
                    audioMode = AudioUiMode.IDLE,
                    characterMode = AssistantCharacterMode.NORMAL,
                    onToggleVoice = { voiceToggled = true },
                    onOpenAgents = { agentsOpened = true }
                )
            }
        }
        compose.onNodeWithContentDescription("DEADSHOT প্রস্তুত").performClick()
        assert(voiceToggled)
        compose.onNodeWithContentDescription("DEADSHOT প্রস্তুত").performTouchInput { longClick() }
        compose.onNodeWithText("AGENTS").assertIsDisplayed().performClick()
        assert(agentsOpened)
    }
}
