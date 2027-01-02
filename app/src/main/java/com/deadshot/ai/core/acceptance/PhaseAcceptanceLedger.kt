package com.deadshot.ai.core.acceptance

/**
 * Required, phase-specific proof categories for the zero-based implementation plan.
 * A class, screen, adapter, registration or source-only test is not acceptance evidence.
 */
enum class PhaseAcceptanceCheck {
    // Phase 0 — Truth, Inventory & Architecture Lock
    REPOSITORY_ACCESS_VERIFIED,
    SOURCE_AND_BRANCH_INVENTORY_VERIFIED,
    SOURCE_PROVENANCE_LICENCE_AND_DEPENDENCIES_REVIEWED,
    TARGET_DEVICE_PROFILE_MEASURED,
    PROVIDER_FREE_TIER_REGION_AND_QUOTA_REVIEWED,
    FRONTEND_BACKEND_ARCHITECTURE_APPROVED,
    RELEASE_SCOPE_REGISTER_COMPLETE,

    // Phase 1 — Android Foundation & Product Shell
    PRODUCT_SHELL_IMPLEMENTED,
    CHAT_HISTORY_SETTINGS_NAVIGATION_VERIFIED,
    DOMAIN_DATA_BOUNDARIES_VERIFIED,
    PERSISTENCE_AND_MIGRATION_TESTS_PASSED,
    REPRODUCIBLE_BUILD_PASSED,

    // Phase 2 — Motion & Presentation
    SHARED_MOTION_RUNTIME_VERIFIED,
    SKILL_MOTION_AUTOPROVISIONER_VERIFIED,
    EVENT_TO_PRESENTATION_TESTS_PASSED,
    ACCESSIBILITY_AND_REDUCED_MOTION_VERIFIED,
    TARGET_DEVICE_FRAME_PACING_VERIFIED,

    // Phase 3 — Voice & Realtime Perception
    OFFLINE_AUDIO_RUNTIME_VERIFIED,
    BANGLA_BANGLISH_ASR_VERIFIED,
    NORMAL_DARK_AND_BOARD_VOICE_IDENTITIES_VERIFIED,
    TTS_INTERRUPT_AND_BARGE_IN_VERIFIED,
    MIC_SCREEN_AND_MEDIA_PERMISSION_LIFECYCLE_VERIFIED,
    FRESH_INSTALL_OFFLINE_VOICE_ACCEPTANCE_PASSED,

    // Phase 4 — Master Brain & Memory
    MODEL_AGNOSTIC_BRAIN_GATEWAY_VERIFIED,
    ZERO_PAID_SPEND_AND_PROVIDER_QUOTA_GUARD_VERIFIED,
    PROVIDER_SWAP_STREAMING_AND_FAILOVER_TESTS_PASSED,
    ENCRYPTED_MEMORY_RAG_AND_CONTEXT_VERIFIED,
    BANGLA_BRAIN_AND_RETRIEVAL_EVALUATION_PASSED,
    TARGET_DEVICE_RAM_THERMAL_BENCHMARK_PASSED,

    // Phase 5 — Unified Execution, Skills & Proof
    CANONICAL_CAPABILITY_REGISTRY_VERIFIED,
    MISSION_DAG_CHECKPOINT_CANCELLATION_AND_RECOVERY_VERIFIED,
    SENTINEL_APPROVAL_AND_SECRET_BROKER_VERIFIED,
    ALL_MANDATORY_SKILLS_END_TO_END_ACCEPTED,
    DEBATE_AND_REGISTRY_DRIVEN_BOARDROOM_VERIFIED,
    EVIDENCE_RECEIPTS_AND_POSTCONDITIONS_VERIFIED,

    // Phase 6 — Connectors, Git, Browser & Android Operator
    MCP_OAUTH_SCOPE_TOKEN_LIFECYCLE_VERIFIED,
    LIVE_CONNECTOR_ACCOUNT_TESTS_PASSED,
    REAL_GIT_HISTORY_AND_QUARANTINED_POWER_INTAKE_VERIFIED,
    BROWSER_AUTOMATION_POSTCONDITIONS_VERIFIED,
    OFFLINE_ANDROID_OPERATOR_ACTION_MATRIX_VERIFIED,

    // Phase 7 — Knowledge, Productivity & Creator
    SOURCE_GROUNDED_RESEARCH_AND_CITATIONS_VERIFIED,
    DOCUMENT_IMPORT_EXPORT_AND_ARTIFACT_INTEGRITY_VERIFIED,
    SCHEDULING_NOTIFICATION_AND_SHARE_FLOWS_VERIFIED,
    CREATOR_MEDIA_QA_AND_UPLOAD_RECOVERY_VERIFIED,
    LARGE_MEDIA_STREAMING_AND_RESUME_VERIFIED,

    // Phase 8 — Security, Performance & Reliability
    THREAT_MODEL_AND_CRITICAL_FINDINGS_CLOSED,
    TASK_SANDBOX_AND_SECRET_ISOLATION_VERIFIED,
    SECURITY_PRIVACY_AND_ACCESSIBILITY_REVIEW_PASSED,
    PERFORMANCE_BATTERY_THERMAL_AND_NETWORK_STRESS_PASSED,
    NO_UNRESOLVED_CRITICAL_RELEASE_BLOCKERS,

    // Phase 9 — Release Engineering & Final Acceptance
    EXACT_HEAD_CI_ALL_PASSED,
    SIGNED_INSTALLABLE_APK_VERIFIED,
    APK_SHA256_AND_PROVENANCE_VERIFIED,
    SBOM_AND_THIRD_PARTY_LICENCES_REVIEWED,
    INSTALL_UPGRADE_AND_DATA_MIGRATION_VERIFIED,
    ROLLBACK_AND_RECOVERY_VERIFIED,
    FINAL_INFINIX_X6812_ACCEPTANCE_PASSED,
    RELEASE_NOTES_AND_KNOWN_LIMITATIONS_PUBLISHED
}

/** One evidence pointer is bound to the exact commit and reviewer that verified it. */
data class PhaseCheckEvidence(
    val evidenceUri: String,
    val commitSha: String,
    val reviewer: String,
    val verifiedAtEpochMillis: Long
) {
    val isValid: Boolean
        get() = evidenceUri.isNotBlank() &&
            commitSha.matches(Regex("^[0-9a-fA-F]{40}$")) &&
            reviewer.isNotBlank() &&
            verifiedAtEpochMillis > 0L
}

data class PhaseAcceptanceEvidence(
    val phaseNumber: Int,
    val checks: Map<PhaseAcceptanceCheck, PhaseCheckEvidence> = emptyMap()
) {
    init {
        require(phaseNumber in 0..9) { "Phase number must be between 0 and 9." }
        require(checks.keys.all { it in PhaseAcceptanceLedger.requiredChecks(phaseNumber) }) {
            "Evidence contains a check that does not belong to this phase."
        }
    }

    /**
     * A phase is one verified snapshot of source. CI, emulator and device evidence
     * from different revisions cannot be combined into a false acceptance.
     */
    val isComplete: Boolean
        get() {
            val evidence = PhaseAcceptanceLedger.requiredChecks(phaseNumber).mapNotNull(checks::get)
            val sameCommit = evidence.map { it.commitSha.lowercase() }.distinct().size <= 1
            return sameCommit && PhaseAcceptanceLedger.requiredChecks(phaseNumber).all { check ->
                checks[check]?.isValid == true
            }
        }
}

/**
 * This ledger defines phase-specific evidence requirements. It starts empty by design.
 * A phase can only be accepted when every required check has a real evidence URI, exact
 * commit SHA, named reviewer and verification timestamp.
 */
object PhaseAcceptanceLedger {
    private val requirements: Map<Int, Set<PhaseAcceptanceCheck>> = mapOf(
        0 to setOf(
            PhaseAcceptanceCheck.REPOSITORY_ACCESS_VERIFIED,
            PhaseAcceptanceCheck.SOURCE_AND_BRANCH_INVENTORY_VERIFIED,
            PhaseAcceptanceCheck.SOURCE_PROVENANCE_LICENCE_AND_DEPENDENCIES_REVIEWED,
            PhaseAcceptanceCheck.TARGET_DEVICE_PROFILE_MEASURED,
            PhaseAcceptanceCheck.PROVIDER_FREE_TIER_REGION_AND_QUOTA_REVIEWED,
            PhaseAcceptanceCheck.FRONTEND_BACKEND_ARCHITECTURE_APPROVED,
            PhaseAcceptanceCheck.RELEASE_SCOPE_REGISTER_COMPLETE
        ),
        1 to setOf(
            PhaseAcceptanceCheck.PRODUCT_SHELL_IMPLEMENTED,
            PhaseAcceptanceCheck.CHAT_HISTORY_SETTINGS_NAVIGATION_VERIFIED,
            PhaseAcceptanceCheck.DOMAIN_DATA_BOUNDARIES_VERIFIED,
            PhaseAcceptanceCheck.PERSISTENCE_AND_MIGRATION_TESTS_PASSED,
            PhaseAcceptanceCheck.REPRODUCIBLE_BUILD_PASSED
        ),
        2 to setOf(
            PhaseAcceptanceCheck.SHARED_MOTION_RUNTIME_VERIFIED,
            PhaseAcceptanceCheck.SKILL_MOTION_AUTOPROVISIONER_VERIFIED,
            PhaseAcceptanceCheck.EVENT_TO_PRESENTATION_TESTS_PASSED,
            PhaseAcceptanceCheck.ACCESSIBILITY_AND_REDUCED_MOTION_VERIFIED,
            PhaseAcceptanceCheck.TARGET_DEVICE_FRAME_PACING_VERIFIED
        ),
        3 to setOf(
            PhaseAcceptanceCheck.OFFLINE_AUDIO_RUNTIME_VERIFIED,
            PhaseAcceptanceCheck.BANGLA_BANGLISH_ASR_VERIFIED,
            PhaseAcceptanceCheck.NORMAL_DARK_AND_BOARD_VOICE_IDENTITIES_VERIFIED,
            PhaseAcceptanceCheck.TTS_INTERRUPT_AND_BARGE_IN_VERIFIED,
            PhaseAcceptanceCheck.MIC_SCREEN_AND_MEDIA_PERMISSION_LIFECYCLE_VERIFIED,
            PhaseAcceptanceCheck.FRESH_INSTALL_OFFLINE_VOICE_ACCEPTANCE_PASSED
        ),
        4 to setOf(
            PhaseAcceptanceCheck.MODEL_AGNOSTIC_BRAIN_GATEWAY_VERIFIED,
            PhaseAcceptanceCheck.ZERO_PAID_SPEND_AND_PROVIDER_QUOTA_GUARD_VERIFIED,
            PhaseAcceptanceCheck.PROVIDER_SWAP_STREAMING_AND_FAILOVER_TESTS_PASSED,
            PhaseAcceptanceCheck.ENCRYPTED_MEMORY_RAG_AND_CONTEXT_VERIFIED,
            PhaseAcceptanceCheck.BANGLA_BRAIN_AND_RETRIEVAL_EVALUATION_PASSED,
            PhaseAcceptanceCheck.TARGET_DEVICE_RAM_THERMAL_BENCHMARK_PASSED
        ),
        5 to setOf(
            PhaseAcceptanceCheck.CANONICAL_CAPABILITY_REGISTRY_VERIFIED,
            PhaseAcceptanceCheck.MISSION_DAG_CHECKPOINT_CANCELLATION_AND_RECOVERY_VERIFIED,
            PhaseAcceptanceCheck.SENTINEL_APPROVAL_AND_SECRET_BROKER_VERIFIED,
            PhaseAcceptanceCheck.ALL_MANDATORY_SKILLS_END_TO_END_ACCEPTED,
            PhaseAcceptanceCheck.DEBATE_AND_REGISTRY_DRIVEN_BOARDROOM_VERIFIED,
            PhaseAcceptanceCheck.EVIDENCE_RECEIPTS_AND_POSTCONDITIONS_VERIFIED
        ),
        6 to setOf(
            PhaseAcceptanceCheck.MCP_OAUTH_SCOPE_TOKEN_LIFECYCLE_VERIFIED,
            PhaseAcceptanceCheck.LIVE_CONNECTOR_ACCOUNT_TESTS_PASSED,
            PhaseAcceptanceCheck.REAL_GIT_HISTORY_AND_QUARANTINED_POWER_INTAKE_VERIFIED,
            PhaseAcceptanceCheck.BROWSER_AUTOMATION_POSTCONDITIONS_VERIFIED,
            PhaseAcceptanceCheck.OFFLINE_ANDROID_OPERATOR_ACTION_MATRIX_VERIFIED
        ),
        7 to setOf(
            PhaseAcceptanceCheck.SOURCE_GROUNDED_RESEARCH_AND_CITATIONS_VERIFIED,
            PhaseAcceptanceCheck.DOCUMENT_IMPORT_EXPORT_AND_ARTIFACT_INTEGRITY_VERIFIED,
            PhaseAcceptanceCheck.SCHEDULING_NOTIFICATION_AND_SHARE_FLOWS_VERIFIED,
            PhaseAcceptanceCheck.CREATOR_MEDIA_QA_AND_UPLOAD_RECOVERY_VERIFIED,
            PhaseAcceptanceCheck.LARGE_MEDIA_STREAMING_AND_RESUME_VERIFIED
        ),
        8 to setOf(
            PhaseAcceptanceCheck.THREAT_MODEL_AND_CRITICAL_FINDINGS_CLOSED,
            PhaseAcceptanceCheck.TASK_SANDBOX_AND_SECRET_ISOLATION_VERIFIED,
            PhaseAcceptanceCheck.SECURITY_PRIVACY_AND_ACCESSIBILITY_REVIEW_PASSED,
            PhaseAcceptanceCheck.PERFORMANCE_BATTERY_THERMAL_AND_NETWORK_STRESS_PASSED,
            PhaseAcceptanceCheck.NO_UNRESOLVED_CRITICAL_RELEASE_BLOCKERS
        ),
        9 to setOf(
            PhaseAcceptanceCheck.EXACT_HEAD_CI_ALL_PASSED,
            PhaseAcceptanceCheck.SIGNED_INSTALLABLE_APK_VERIFIED,
            PhaseAcceptanceCheck.APK_SHA256_AND_PROVENANCE_VERIFIED,
            PhaseAcceptanceCheck.SBOM_AND_THIRD_PARTY_LICENCES_REVIEWED,
            PhaseAcceptanceCheck.INSTALL_UPGRADE_AND_DATA_MIGRATION_VERIFIED,
            PhaseAcceptanceCheck.ROLLBACK_AND_RECOVERY_VERIFIED,
            PhaseAcceptanceCheck.FINAL_INFINIX_X6812_ACCEPTANCE_PASSED,
            PhaseAcceptanceCheck.RELEASE_NOTES_AND_KNOWN_LIMITATIONS_PUBLISHED
        )
    )

    fun requiredChecks(phaseNumber: Int): Set<PhaseAcceptanceCheck> =
        requirements[phaseNumber] ?: throw IllegalArgumentException("Unknown phase: $phaseNumber.")

    fun initialEvidence(): List<PhaseAcceptanceEvidence> =
        (0..9).map(::PhaseAcceptanceEvidence)

    fun recordCheck(
        current: PhaseAcceptanceEvidence,
        check: PhaseAcceptanceCheck,
        evidence: PhaseCheckEvidence
    ): PhaseAcceptanceEvidence {
        require(check in requiredChecks(current.phaseNumber)) {
            "Check does not belong to phase ${current.phaseNumber}."
        }
        require(evidence.isValid) { "Acceptance evidence must include a URI, exact commit SHA, reviewer and timestamp." }
        val existingRevisions = current.checks.values.map { it.commitSha.lowercase() }.distinct()
        require(existingRevisions.size <= 1 &&
            (existingRevisions.isEmpty() || existingRevisions.single() == evidence.commitSha.lowercase())
        ) {
            "All checks in a phase must be verified against the same exact commit SHA."
        }
        return current.copy(checks = current.checks + (check to evidence))
    }

    fun acceptedCount(evidence: List<PhaseAcceptanceEvidence>): Int {
        require(evidence.size == 10) { "Exactly ten phase evidence records (0–9) are required." }
        require(evidence.map { it.phaseNumber }.toSet() == (0..9).toSet()) {
            "Evidence must contain each phase 0–9 exactly once."
        }
        return evidence.count { it.isComplete }
    }
}
