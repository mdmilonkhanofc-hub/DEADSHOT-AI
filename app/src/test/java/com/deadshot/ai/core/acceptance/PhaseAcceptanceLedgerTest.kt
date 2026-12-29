package com.deadshot.ai.core.acceptance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseAcceptanceLedgerTest {
    @Test
    fun initialLedgerDoesNotMarkAnyPhaseComplete() {
        val evidence = PhaseAcceptanceLedger.initialEvidence()

        assertEquals(10, evidence.size)
        assertEquals(0, PhaseAcceptanceLedger.acceptedCount(evidence))
        assertTrue(evidence.none { it.isComplete })
    }

    @Test
    fun missingMotionVerificationPreventsCompletion() {
        assertFalse(completeEvidence(2).copy(motionVerified = false).isComplete)
    }

    @Test
    fun phasesOneThroughNineRequireEveryExecutionGate() {
        for (phase in 1..9) {
            assertTrue(completeEvidence(phase).isComplete)
            assertFalse(completeEvidence(phase).copy(behaviorVerified = false).isComplete)
            assertFalse(completeEvidence(phase).copy(deviceAcceptancePassed = false).isComplete)
        }
    }

    @Test
    fun phaseTenAlsoRequiresSecurityAndReleaseRollbackEvidence() {
        val core = completeEvidence(10)
        assertFalse(core.isComplete)
        assertFalse(core.copy(securityReviewed = true).isComplete)
        assertTrue(core.copy(securityReviewed = true, releaseAndRollbackVerified = true).isComplete)
    }

    @Test
    fun ledgerRejectsMissingOrDuplicatePhaseRecords() {
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.acceptedCount(PhaseAcceptanceLedger.initialEvidence().dropLast(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.acceptedCount(
                PhaseAcceptanceLedger.initialEvidence().dropLast(1) + PhaseAcceptanceEvidence(1)
            )
        }
    }

    private fun completeEvidence(phase: Int) = PhaseAcceptanceEvidence(
        phaseNumber = phase,
        featureImplemented = true,
        integrationVerified = true,
        motionVerified = true,
        behaviorVerified = true,
        automatedTestsPassed = true,
        deviceAcceptancePassed = true,
        securityReviewed = phase == 10,
        releaseAndRollbackVerified = phase == 10
    )
}
