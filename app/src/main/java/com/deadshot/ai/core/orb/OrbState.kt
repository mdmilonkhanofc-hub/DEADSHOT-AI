package com.deadshot.ai.core.orb

import com.deadshot.ai.core.audio.AudioUiMode
import com.deadshot.ai.core.motion.MotionState

/** Semantic Orb state. Every state is derived from host-observed runtime data. */
enum class OrbVisualState(val labelBn: String) {
    STANDBY("প্রস্তুত"),
    LISTENING("শুনছে"),
    THINKING("বিশ্লেষণ করছে"),
    GENERATING("উত্তর তৈরি করছে"),
    SPEAKING("কথা বলছে"),
    EXECUTING("কাজ চলছে"),
    WAITING_APPROVAL("অনুমতির অপেক্ষায়"),
    VERIFYING("ফলাফল যাচাই করছে"),
    VERIFIED("যাচাইকৃত"),
    PAUSED("বিরতিতে"),
    OFFLINE("অফলাইন · Local Brain"),
    ERROR("সমস্যা হয়েছে"),
    DISABLED("নিষ্ক্রিয়")
}

data class OrbStateInput(
    val audioMode: AudioUiMode,
    val motionState: MotionState,
    val generatingResponse: Boolean = false,
    val taskBusy: Boolean = false,
    val awaitingApproval: Boolean = false,
    val offline: Boolean = false,
    val enabled: Boolean = true
)

/** Deterministic precedence prevents contradictory visual states. */
object OrbStateReducer {
    fun resolve(input: OrbStateInput): OrbVisualState = when {
        !input.enabled -> OrbVisualState.DISABLED
        input.audioMode == AudioUiMode.ERROR -> OrbVisualState.ERROR
        input.motionState == MotionState.FAILED || input.motionState == MotionState.CANCELLED -> OrbVisualState.ERROR
        input.audioMode == AudioUiMode.LISTENING -> OrbVisualState.LISTENING
        input.audioMode == AudioUiMode.SPEAKING -> OrbVisualState.SPEAKING
        input.awaitingApproval || input.motionState == MotionState.AWAITING_APPROVAL -> OrbVisualState.WAITING_APPROVAL
        input.motionState == MotionState.VERIFYING || input.motionState == MotionState.COMPLETED -> OrbVisualState.VERIFYING
        input.motionState == MotionState.VERIFIED -> OrbVisualState.VERIFIED
        input.motionState == MotionState.PAUSED -> OrbVisualState.PAUSED
        input.generatingResponse -> OrbVisualState.GENERATING
        input.audioMode == AudioUiMode.THINKING || input.motionState == MotionState.THINKING -> OrbVisualState.THINKING
        input.motionState == MotionState.EXECUTING || input.taskBusy -> OrbVisualState.EXECUTING
        input.offline -> OrbVisualState.OFFLINE
        else -> OrbVisualState.STANDBY
    }
}
