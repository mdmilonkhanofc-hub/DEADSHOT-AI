package com.deadshot.ai.core.acceptance

/**
 * Evidence gates used by the operational dashboard.
 *
 * A source file, registered adapter, active runtime or generated artifact is not enough:
 * every phase requires feature implementation, end-to-end integration, motion behavior,
 * real behavior, passing automated tests and target-device acceptance. Phase 10 additionally
 * requires security review and release/rollback evidence.
 */
data class PhaseAcceptanceEvidence(
    val phaseNumber: Int,
    val featureImplemented: Boolean = false,
    val integrationVerified: Boolean = false,
    val motionVerified: Boolean = false,
    val behaviorVerified: Boolean = false,
    val automatedTestsPassed: Boolean = false,
    val deviceAcceptancePassed: Boolean = false,
    val securityReviewed: Boolean = false,
    val releaseAndRollbackVerified: Boolean = false
) {
    init {
        require(phaseNumber in 1..10) { "Phase number must be between 1 and 10." }
    }

    val isComplete: Boolean
        get() {
            val coreGatesPassed = featureImplemented &&
                integrationVerified &&
                motionVerified &&
                behaviorVerified &&
                automatedTestsPassed &&
                deviceAcceptancePassed
            return if (phaseNumber == 10) {
                coreGatesPassed && securityReviewed && releaseAndRollbackVerified
            } else {
                coreGatesPassed
            }
        }
}

/**
 * Initial evidence is intentionally empty. Verified build/test/device/release artifacts
 * must populate the ledger before the dashboard may report a phase as complete.
 */
object PhaseAcceptanceLedger {
    fun initialEvidence(): List<PhaseAcceptanceEvidence> =
        (1..10).map(::PhaseAcceptanceEvidence)

    fun acceptedCount(evidence: List<PhaseAcceptanceEvidence>): Int {
        require(evidence.size == 10) { "Exactly ten phase evidence records are required." }
        require(evidence.map { it.phaseNumber }.toSet() == (1..10).toSet()) {
            "Evidence must contain each phase exactly once."
        }
        return evidence.count { it.isComplete }
    }
}
