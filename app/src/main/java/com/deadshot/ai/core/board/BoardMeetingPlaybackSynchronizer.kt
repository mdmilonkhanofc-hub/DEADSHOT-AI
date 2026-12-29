package com.deadshot.ai.core.board

import com.deadshot.ai.core.audio.SpeechPlaybackEvent
import com.deadshot.ai.core.audio.SpeechPlaybackPhase

/**
 * Maps the Android TTS lifecycle for one exact speaker back into Board state.
 * The caller must pass only events belonging to the currently displayed meeting.
 */
class BoardMeetingPlaybackSynchronizer(
    private val controller: BoardMeetingController
) {
    fun onPlaybackEvent(meetingId: String, event: SpeechPlaybackEvent): BoardMeetingSession? {
        val session = controller.get(meetingId) ?: return null
        if (event.characterId !in session.participantIds) return null
        if (!controller.matchesPlaybackIdentity(
                meetingId,
                event.characterId,
                event.speakerId,
                event.voiceProfileId
            )
        ) return null

        return when (event.phase) {
            SpeechPlaybackPhase.STARTED -> {
                val roleId = event.boardRoleId ?: return null
                controller.beginMemberPlayback(meetingId, event.characterId, roleId)
            }
            SpeechPlaybackPhase.COMPLETED,
            SpeechPlaybackPhase.INTERRUPTED,
            SpeechPlaybackPhase.FAILED -> {
                val current = controller.get(meetingId) ?: return null
                if (current.activeSpeakerId != event.speakerId) return null
                controller.endMemberPlayback(meetingId, event.characterId)
            }
            SpeechPlaybackPhase.UNAVAILABLE ->
                controller.setMemberState(meetingId, event.characterId, BoardMemberState.BLOCKED)
        }
    }
}
