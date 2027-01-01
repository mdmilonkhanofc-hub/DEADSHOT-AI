package com.deadshot.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.agent.AgentPresenceState
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.ui.AgentPresenceStage
import com.deadshot.ai.ui.DeadshotTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentCommandCenterInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun summonedAgentPresenceShowsIdentityStatusAndDismissAction() {
        compose.setContent {
            DeadshotTheme {
                AgentPresenceStage(
                    profile = PersonalAgentCatalog.find("nexa")!!,
                    presence = AgentPresenceState.ENTERING,
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("NEXA").assertIsDisplayed()
        compose.onNodeWithText("DISMISS AGENT").assertIsDisplayed()
        compose.onNodeWithText("SUMMONING · উপস্থিত হচ্ছে").assertIsDisplayed()
    }
}
