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
        val teamMember = event.characterId
        val member = when (session.teamId) {
            BoardTeamId.NORMAL, BoardTeamId.DARK -> teamMember
        }
        val isSpeakerIdentityValid = when (member) {
            "normal_n1" -> event.speakerId == "speaker.normal.n1"
            "normal_n2" -> event.speakerId == "speaker.normal.n2"
            "normal_n3" -> event.speakerId == "speaker.normal.n3"
            "dark_d1" -> event.speakerId == "speaker.dark.d1"
            "dark_d2" -> event.speakerId == "speaker.dark.d2"
            "dark_d3" -> event.speakerId == "speaker.dark.d3"
            else -> false
        }
        if (!isSpeakerIdentityValid) return null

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
            SpeechPlaybackPhase.UNAVAILABLE -> null
        }
    }
}
