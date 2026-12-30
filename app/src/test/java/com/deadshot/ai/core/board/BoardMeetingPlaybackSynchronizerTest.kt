package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.audio.SpeechPlaybackEvent
import com.deadshot.ai.core.audio.SpeechPlaybackPhase
import com.deadshot.ai.core.character.CharacterRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class BoardMeetingPlaybackSynchronizerTest {
    @Test fun onlyExactRegisteredSpeakerAndVoiceProfileCanDriveMemberAvatarState() {
        val controller = BoardMeetingController(
            BoardRosterResolver(CharacterRegistry(), workerRegistry())
        )
        val id = "board-00000000-0000-0000-0000-000000000111"
        controller.create(id, BoardTeamId.NORMAL, "Design review", listOf(
            BoardAgendaItem("design", "Design", "Review the design evidence")
        ))
        controller.activate(id)
        val sync = BoardMeetingPlaybackSynchronizer(controller)
        val started = sync.onPlaybackEvent(id, event(
            "normal_n1", "speaker.normal.n1", "voice.bn-BD.normal.n1",
            "research_evidence", SpeechPlaybackPhase.STARTED
        ))
        assertNotNull(started)
        assertEquals("speaker.normal.n1", controller.get(id)!!.activeSpeakerId)

        assertNull(sync.onPlaybackEvent(id, event(
            "normal_n1", "speaker.normal.n2", "voice.bn-BD.normal.n1",
            "research_evidence", SpeechPlaybackPhase.COMPLETED
        )))
        assertEquals("speaker.normal.n1", controller.get(id)!!.activeSpeakerId)

        sync.onPlaybackEvent(id, event(
            "normal_n1", "speaker.normal.n1", "voice.bn-BD.normal.n1",
            "research_evidence", SpeechPlaybackPhase.COMPLETED
        ))
        assertNull(controller.get(id)!!.activeSpeakerId)
    }

    private fun event(
        characterId: String, speakerId: String, voiceProfileId: String,
        roleId: String, phase: SpeechPlaybackPhase
    ) = SpeechPlaybackEvent(
        utteranceId = "test-utterance-0001",
        characterId = characterId,
        speakerId = speakerId,
        voiceProfileId = voiceProfileId,
        boardRoleId = roleId,
        phase = phase,
        voiceName = "bn-BD-offline-$characterId"
    )

    private fun workerRegistry(): SpecialistWorkerRegistry {
        val registry = SpecialistWorkerRegistry()
        BoardTeamCatalog.definitions().flatMap { it.members }.flatMap { it.roleIds }.distinct().forEach { roleId ->
            registry.register(FakeWorker(roleId, AgentRoleSkillBindings.find(roleId)!!.requiredEngineId))
        }
        return registry
    }

    private class FakeWorker(
        override val roleId: String,
        override val requiredEngineId: String
    ) : SpecialistWorkerAdapter {
        override val adapterId = "playback-test-$roleId"
        override val version = "test"
        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            error("Playback identity tests do not execute worker tasks.")
    }
}
