package com.deadshot.ai.core.acceptance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseAcceptanceLedgerTest {
    private val validProof = PhaseCheckEvidence(
        evidenceUri = "https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI/actions/runs/123456",
        commitSha = "a".repeat(40),
        reviewer = "independent-reviewer",
        verifiedAtEpochMillis = 1L
    )

    @Test
    fun initialLedgerContainsZeroThroughNineAndAcceptsNothing() {
        val evidence = PhaseAcceptanceLedger.initialEvidence()

        assertEquals((0..9).toList(), evidence.map { it.phaseNumber })
        assertEquals(10, evidence.size)
        assertEquals(0, PhaseAcceptanceLedger.acceptedCount(evidence))
        assertTrue(evidence.none { it.isComplete })
    }

    @Test
    fun everyPhaseRequiresItsOwnCompleteEvidenceSet() {
        for (phase in 0..9) {
            val incomplete = PhaseAcceptanceEvidence(
                phaseNumber = phase,
                checks = PhaseAcceptanceLedger.requiredChecks(phase).toList().dropLast(1)
                    .associateWith { validProof }
            )
            assertFalse("Phase $phase must remain open when one check is missing.", incomplete.isComplete)

            val complete = completeEvidence(phase)
            assertTrue("Phase $phase should complete with all valid check evidence.", complete.isComplete)
        }
    }

    @Test
    fun evidenceRequiresExactCommitReviewerAndTimestamp() {
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.recordCheck(
                PhaseAcceptanceEvidence(0),
                PhaseAcceptanceCheck.REPOSITORY_ACCESS_VERIFIED,
                validProof.copy(commitSha = "short")
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.recordCheck(
                PhaseAcceptanceEvidence(0),
                PhaseAcceptanceCheck.REPOSITORY_ACCESS_VERIFIED,
                validProof.copy(reviewer = " ")
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.recordCheck(
                PhaseAcceptanceEvidence(0),
                PhaseAcceptanceCheck.REPOSITORY_ACCESS_VERIFIED,
                validProof.copy(verifiedAtEpochMillis = 0L)
            )
        }
    }

    @Test
    fun phaseRejectsEvidenceFromAnotherPhase() {
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceEvidence(
                phaseNumber = 0,
                checks = mapOf(PhaseAcceptanceCheck.PRODUCT_SHELL_IMPLEMENTED to validProof)
            )
        }
    }

    @Test
    fun phaseNineRequiresReleaseAndRollbackEvidence() {
        val complete = completeEvidence(9)
        assertTrue(complete.isComplete)
        val missingRollback = complete.copy(
            checks = complete.checks - PhaseAcceptanceCheck.ROLLBACK_AND_RECOVERY_VERIFIED
        )
        assertFalse(missingRollback.isComplete)
        assertTrue(
            PhaseAcceptanceLedger.requiredChecks(9).containsAll(
                setOf(
                    PhaseAcceptanceCheck.EXACT_HEAD_CI_ALL_PASSED,
                    PhaseAcceptanceCheck.SIGNED_INSTALLABLE_APK_VERIFIED,
                    PhaseAcceptanceCheck.APK_SHA256_AND_PROVENANCE_VERIFIED,
                    PhaseAcceptanceCheck.SBOM_AND_THIRD_PARTY_LICENCES_REVIEWED,
                    PhaseAcceptanceCheck.INSTALL_UPGRADE_AND_DATA_MIGRATION_VERIFIED,
                    PhaseAcceptanceCheck.ROLLBACK_AND_RECOVERY_VERIFIED,
                    PhaseAcceptanceCheck.FINAL_INFINIX_X6812_ACCEPTANCE_PASSED
                )
            )
        )
    }

    @Test
    fun aPhaseCannotCombineEvidenceFromDifferentSourceRevisions() {
        val complete = completeEvidence(1)
        val firstCheck = PhaseAcceptanceLedger.requiredChecks(1).first()
        val mixed = complete.copy(
            checks = complete.checks + (
                firstCheck to validProof.copy(commitSha = "b".repeat(40))
            )
        )
        assertFalse("Mixed commit evidence cannot accept a phase.", mixed.isComplete)
    }

    @Test
    fun recordingEvidenceForAnotherCommitIsRejected() {
        val phase = PhaseAcceptanceEvidence(
            phaseNumber = 1,
            checks = mapOf(PhaseAcceptanceCheck.PRODUCT_SHELL_IMPLEMENTED to validProof)
        )
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.recordCheck(
                phase,
                PhaseAcceptanceCheck.CHAT_HISTORY_SETTINGS_NAVIGATION_VERIFIED,
                validProof.copy(commitSha = "b".repeat(40))
            )
        }
    }

    @Test
    fun ledgerRejectsMissingDuplicateOrUnknownPhaseRecords() {
        val initial = PhaseAcceptanceLedger.initialEvidence()
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.acceptedCount(initial.dropLast(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceLedger.acceptedCount(initial.dropLast(1) + PhaseAcceptanceEvidence(0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PhaseAcceptanceEvidence(10)
        }
    }

    @Test
    fun acceptedCountCountsOnlyPhasesWithAllRequiredEvidence() {
        val evidence = PhaseAcceptanceLedger.initialEvidence().toMutableList()
        evidence[0] = completeEvidence(0)
        evidence[9] = completeEvidence(9)

        assertEquals(2, PhaseAcceptanceLedger.acceptedCount(evidence))
    }

    private fun completeEvidence(phase: Int): PhaseAcceptanceEvidence =
        PhaseAcceptanceEvidence(
            phaseNumber = phase,
            checks = PhaseAcceptanceLedger.requiredChecks(phase)
                .associateWith { validProof }
        )
}
