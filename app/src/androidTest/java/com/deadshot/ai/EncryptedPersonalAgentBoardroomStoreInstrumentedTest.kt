package com.deadshot.ai

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.agent.AgentBoardroomMode
import com.deadshot.ai.core.agent.AgentBoardroomSession
import com.deadshot.ai.core.agent.AgentBoardroomStatus
import com.deadshot.ai.core.agent.AgentBoardroomTurn
import com.deadshot.ai.core.agent.EncryptedPersonalAgentBoardroomStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedPersonalAgentBoardroomStoreInstrumentedTest {
    @Test
    fun completeBoardroomTranscriptSurvivesStoreRecreation() {
        val testContext: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val session = AgentBoardroomSession(
            id = "board-persistence-test",
            topic = "Persistence verification",
            participantIds = listOf("nexa", "muse", "pulse"),
            mode = AgentBoardroomMode.NORMAL_ONLY,
            roundsRequested = 1,
            turns = listOf(
                AgentBoardroomTurn(
                    index = 1,
                    round = 1,
                    agentId = "nexa",
                    agentName = "NEXA",
                    statement = "Encrypted Boardroom transcript test",
                    voiceCharacterId = "normal_n1",
                    voiceStarted = false
                )
            ),
            chairpersonSummary = "Encrypted final summary",
            status = AgentBoardroomStatus.COMPLETED
        )
        EncryptedPersonalAgentBoardroomStore(testContext).saveAll(listOf(session))

        val restored = EncryptedPersonalAgentBoardroomStore(testContext).loadAll()
        assertEquals(listOf(session), restored)
    }
}
