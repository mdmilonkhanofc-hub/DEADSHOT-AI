package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterRegistry
import com.deadshot.ai.core.character.DebateEvidenceResolver
import com.deadshot.ai.core.character.DebateEvidenceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardMeetingVerificationTest {
    @Test
    fun hostReviewedEvidenceAndCurrentTranscriptAreRequiredToFinalize() {
        val resolver = evidenceResolver()
        val controller = controller(resolver)
        val id = meetingId()
        controller.create(
            id,
            BoardTeamId.NORMAL,
            "Review a research claim",
            listOf(BoardAgendaItem("review", "Research review", "Check the supplied claim")),
            evidenceIds = listOf("source-1")
        )
        controller.activate(id)
        controller.advanceAgenda(id)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())

        val beforeVerification = controller.get(id)!!
        val verified = controller.recordVerification(
            id = id,
            verifierId = BoardMeetingController.INDEPENDENT_VERIFIER_ID,
            evidenceIds = listOf("source-1"),
            passed = true,
            summary = "The cited claim is supported by the owner-reviewed excerpt.",
            minutesDraft = "The supplied claim is supported.",
            transcriptSha256 = controller.transcriptDigest(beforeVerification)
        )

        assertTrue(verified.verification!!.passed)
        assertThrows(IllegalStateException::class.java) {
            controller.finish(id, "Changed after verification.")
        }
        val finalSession = controller.finish(id, "The supplied claim is supported.")
        assertEquals(BoardMeetingStatus.ENDED, finalSession.status)
        assertEquals("The supplied claim is supported.", finalSession.minutes)
    }

    @Test
    fun verificationAndFinalMinutesRequireEveryAgendaCheckpointToBeCompleted() {
        val controller = controller(evidenceResolver())
        val id = meetingId()
        controller.create(
            id,
            BoardTeamId.NORMAL,
            "Agenda-gated research review",
            listOf(
                BoardAgendaItem("review", "Evidence review", "Assess the supplied claim"),
                BoardAgendaItem("decision", "Decision and dissent", "Record conclusion and unresolved issues")
            ),
            evidenceIds = listOf("source-1")
        )
        controller.activate(id)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())

        val beforeAgendaCompletion = controller.get(id)!!
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerification(
                id,
                BoardMeetingController.INDEPENDENT_VERIFIER_ID,
                listOf("source-1"),
                passed = true,
                summary = "Evidence supports the claim.",
                minutesDraft = "The claim is supported.",
                transcriptSha256 = controller.transcriptDigest(beforeAgendaCompletion)
            )
        }
        assertThrows(IllegalStateException::class.java) {
            controller.finish(id, "The claim is supported.")
        }

        controller.advanceAgenda(id)
        val finalCheckpoint = controller.advanceAgenda(id)
        assertNull(finalCheckpoint.activeAgendaItemId)
        assertEquals(2, finalCheckpoint.completedAgendaItemIds.size)

        val completeTranscript = controller.get(id)!!
        val verified = controller.recordVerification(
            id,
            BoardMeetingController.INDEPENDENT_VERIFIER_ID,
            listOf("source-1"),
            passed = true,
            summary = "Evidence and completed agenda were reviewed.",
            minutesDraft = "The claim is supported; the decision checkpoint is complete.",
            transcriptSha256 = controller.transcriptDigest(completeTranscript)
        )
        assertTrue(verified.verification!!.passed)
        assertEquals(
            BoardMeetingStatus.ENDED,
            controller.finish(id, "The claim is supported; the decision checkpoint is complete.").status
        )
    }

    @Test
    fun ownerOrMemberContentChangeInvalidatesTheVerifierResult() {
        val controller = controller(evidenceResolver())
        val id = createMeeting(controller)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())
        val current = controller.get(id)!!
        controller.recordVerification(
            id,
            BoardMeetingController.INDEPENDENT_VERIFIER_ID,
            listOf("source-1"),
            passed = true,
            summary = "Evidence supports the material claim.",
            minutesDraft = "Evidence supports the material claim.",
            transcriptSha256 = controller.transcriptDigest(current)
        )

        controller.recordOwnerTurn(id, "Add a new issue to the review.")
        assertNull(controller.get(id)!!.verification)
        assertThrows(IllegalStateException::class.java) {
            controller.finish(id, "Unverified minutes")
        }
    }

    @Test
    fun unknownAndUnattachedEvidenceCannotBeAddedToAMeeting() {
        val controller = controller(evidenceResolver())
        assertThrows(IllegalArgumentException::class.java) {
            controller.create(
                meetingId(),
                BoardTeamId.NORMAL,
                "Unknown evidence",
                listOf(BoardAgendaItem("a", "A", "B")),
                evidenceIds = listOf("not-verified")
            )
        }
        val id = createMeeting(controller)
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordWorkerResult(
                id,
                "normal_n1",
                citedWorkerResult().copy(
                    output = "Unsupported reference [EVIDENCE:other-project-claim]."
                )
            )
        }
    }

    @Test
    fun minutesBeyondVerifierReviewLimitCannotReceiveAPassReceipt() {
        val controller = controller(evidenceResolver())
        val id = createMeeting(controller)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())
        val current = controller.get(id)!!

        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerification(
                id,
                BoardMeetingController.INDEPENDENT_VERIFIER_ID,
                listOf("source-1"),
                passed = true,
                summary = "A short verifier summary.",
                minutesDraft = "x".repeat(BoardMeetingController.MAX_VERIFIER_MINUTES_CHARS + 1),
                transcriptSha256 = controller.transcriptDigest(current)
            )
        }
    }

    @Test
    fun evidenceWithoutOwnerReviewIdentityOrTimestampCannotEnterBoardSession() {
        val unreviewedResolver = DebateEvidenceResolver { evidenceId ->
            if (evidenceId != "source-unreviewed") null else DebateEvidenceSource(
                evidenceId = "source-unreviewed",
                projectId = "project-1",
                claimText = "A claim with incomplete owner review provenance.",
                sourceTitle = "Unreviewed provenance fixture",
                sourceUrl = "https://example.com/unreviewed",
                supportingExcerpt = "An excerpt that is present but lacks a reviewer timestamp.",
                publishedDate = "2026-12-01",
                reviewedBy = null,
                reviewedAtEpochMillis = null
            )
        }
        val controller = controller(unreviewedResolver)

        assertThrows(IllegalArgumentException::class.java) {
            controller.create(
                meetingId(),
                BoardTeamId.NORMAL,
                "Reject incomplete provenance",
                listOf(BoardAgendaItem("review", "Review", "Reject source without review metadata")),
                evidenceIds = listOf("source-unreviewed")
            )
        }
    }

    @Test
    fun attachingAnotherOwnerReviewedSourceInvalidatesPriorVerification() {
        val controller = controller(evidenceResolver())
        val id = createMeeting(controller)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())
        val current = controller.get(id)!!
        controller.recordVerification(
            id,
            BoardMeetingController.INDEPENDENT_VERIFIER_ID,
            listOf("source-1"),
            passed = true,
            summary = "The first source supports the claim.",
            minutesDraft = "The first source supports the claim.",
            transcriptSha256 = controller.transcriptDigest(current)
        )

        val updated = controller.attachEvidenceIds(id, listOf("source-2"))
        assertEquals(listOf("source-1", "source-2"), updated.availableEvidenceIds)
        assertNull(updated.verification)
    }

    @Test
    fun participantCannotActAsTheIndependentVerifier() {
        val controller = controller(evidenceResolver())
        val id = createMeeting(controller)
        controller.recordWorkerResult(id, "normal_n1", citedWorkerResult())
        val current = controller.get(id)!!
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerification(
                id,
                "normal_n2",
                listOf("source-1"),
                passed = true,
                summary = "Not independent.",
                minutesDraft = "Not independent.",
                transcriptSha256 = controller.transcriptDigest(current)
            )
        }
    }

    private fun createMeeting(controller: BoardMeetingController): String {
        val id = meetingId()
        controller.create(
            id,
            BoardTeamId.NORMAL,
            "Research review",
            listOf(BoardAgendaItem("review", "Review", "Check the source")),
            evidenceIds = listOf("source-1")
        )
        controller.activate(id)
        controller.advanceAgenda(id)
        return id
    }

    private fun citedWorkerResult() = AgentWorkerResult(
        taskId = "source-evidence-task",
        roleId = "research_evidence",
        status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
        output = "The reviewed source supports the supplied claim. [EVIDENCE:source-1]",
        adapterId = null,
        adapterVersion = null
    )

    private fun controller(resolver: DebateEvidenceResolver): BoardMeetingController =
        BoardMeetingController(
            roster = BoardRosterResolver(CharacterRegistry(), workerRegistry()),
            evidenceResolver = resolver
        )

    private fun evidenceResolver() = DebateEvidenceResolver { evidenceId ->
        when (evidenceId) {
            "source-1" -> DebateEvidenceSource(
                evidenceId = "source-1",
                projectId = "project-1",
                claimText = "A sample claim used only to test host evidence binding.",
                sourceTitle = "Owner-reviewed source",
                sourceUrl = "https://example.com/source",
                supportingExcerpt = "The exact source excerpt supports the sample claim.",
                publishedDate = "2026-12-01",
                reviewedBy = "owner",
                reviewedAtEpochMillis = 1_798_200_000_000L
            )
            "source-2" -> DebateEvidenceSource(
                evidenceId = "source-2",
                projectId = "project-1",
                claimText = "A second sample claim for source attachment.",
                sourceTitle = "Second owner-reviewed source",
                sourceUrl = "https://example.com/source-2",
                supportingExcerpt = "A second exact source excerpt.",
                publishedDate = "2026-12-02",
                reviewedBy = "owner",
                reviewedAtEpochMillis = 1_798_286_400_000L
            )
            else -> null
        }
    }

    private fun workerRegistry(): SpecialistWorkerRegistry {
        val registry = SpecialistWorkerRegistry()
        val roleIds = BoardTeamCatalog.definitions().flatMap { team ->
            team.members.flatMap { it.roleIds }
        }.distinct()
        roleIds.forEach { roleId ->
            val binding = AgentRoleSkillBindings.find(roleId)!!
            registry.register(FakeWorker(roleId, binding.requiredEngineId))
        }
        return registry
    }

    private class FakeWorker(
        override val roleId: String,
        override val requiredEngineId: String
    ) : SpecialistWorkerAdapter {
        override val adapterId = "board-verification-test-$roleId"
        override val version = "test"

        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            error("Board verification controller tests must not dispatch workers.")
    }

    private fun meetingId() = "board-00000000-0000-0000-0000-000000000003"
}
