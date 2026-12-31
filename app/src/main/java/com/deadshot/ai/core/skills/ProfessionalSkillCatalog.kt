package com.deadshot.ai.core.skills

/**
 * Backend-only specialist contracts. Runtime readiness distinguishes bounded
 * text/planning adapters from the narrow live scholarly metadata connector;
 * neither status implies a complete production media engine.
 */
enum class SkillReadiness {
    SPECIFIED_ONLY, MODEL_ASSISTED_TEXT_ONLY, ENGINE_REQUIRES_CONNECTOR_SETUP,
    ENGINE_INTEGRATION_IN_PROGRESS, INTEGRATED_NOT_DEVICE_VERIFIED,
    VERIFIED_ON_TARGET_DEVICE, DISABLED
}

data class SkillQualityGate(val id: String, val description: String, val required: Boolean = true)

data class ProfessionalSkillProfile(
    val id: String,
    val displayName: String,
    val mission: String,
    val requiredEngines: List<String>,
    val expectedOutputs: List<String>,
    val qualityGates: List<SkillQualityGate>,
    val readiness: SkillReadiness = SkillReadiness.SPECIFIED_ONLY
)

enum class SkillGateVerdict { PASS, FAIL, NEEDS_REVIEW }
data class SkillGateEvidence(
    val gateId: String,
    val verdict: SkillGateVerdict,
    val evidenceReference: String,
    val note: String = ""
)

enum class SkillQualityStatus { PASSED, NEEDS_REVIEW, BLOCKED }
data class SkillQualityReport(
    val status: SkillQualityStatus,
    val passedGateIds: List<String>,
    val failedGateIds: List<String>,
    val missingRequiredGateIds: List<String>,
    val reviewItems: List<String>,
    val invalidEvidenceIds: List<String>
) {
    val mayProceed: Boolean get() = status == SkillQualityStatus.PASSED
}

/**
 * The host must verify that a reference resolves to a real, trusted record
 * associated with this gate. A model-provided string or a familiar URI scheme
 * is never sufficient by itself.
 */
fun interface SkillEvidenceVerifier {
    fun verifies(reference: String, gateId: String): Boolean
}

/**
 * A self-rating or an unreferenced PASS is not evidence. Passing evidence must
 * point to a reproducible test, source, artifact, checksum, licence or owner review,
 * and the host evidence store must independently resolve that reference.
 * Unknown, duplicate, missing-required and failed checks fail closed.
 */
object SkillQualityEvaluator {
    private val acceptedSchemes = setOf(
        "test", "source", "artifact", "sha256", "owner-review",
        "media-probe", "license", "ci"
    )

    private fun hasEvidence(reference: String): Boolean {
        val colon = reference.indexOf(':')
        return colon > 0 &&
            colon < reference.lastIndex &&
            reference.substring(0, colon) in acceptedSchemes
    }

    fun evaluate(
        profile: ProfessionalSkillProfile,
        evidence: List<SkillGateEvidence>,
        verifier: SkillEvidenceVerifier
    ): SkillQualityReport {
        val gateIds = profile.qualityGates.map { it.id }.toSet()
        val grouped = evidence.groupBy { it.gateId }
        val unknown = grouped.keys.filter { it !in gateIds }.sorted()
        val duplicates = grouped.filterValues { it.size != 1 }.keys.sorted()
        val missingRequired = profile.qualityGates
            .filter { it.required && it.id !in grouped }.map { it.id }.sorted()
        val missingReview = profile.qualityGates
            .filter { !it.required && it.id !in grouped }
            .map { "Optional gate not evidenced: " + it.id }
        val failed = evidence.filter { it.verdict == SkillGateVerdict.FAIL }
            .map { it.gateId }.distinct().sorted()
        val review = evidence.filter { it.verdict == SkillGateVerdict.NEEDS_REVIEW }
            .map { "Manual review required: " + it.gateId }.distinct().sorted()
        val invalidPass = evidence.filter {
            it.verdict == SkillGateVerdict.PASS &&
                (!hasEvidence(it.evidenceReference) ||
                    !runCatching { verifier.verifies(it.evidenceReference, it.gateId) }.getOrDefault(false))
        }.map { it.gateId }.distinct().sorted()
        val invalidEvidence = (unknown + duplicates + invalidPass).distinct().sorted()
        val passed = evidence.filter {
            it.verdict == SkillGateVerdict.PASS &&
                hasEvidence(it.evidenceReference) &&
                runCatching { verifier.verifies(it.evidenceReference, it.gateId) }.getOrDefault(false)
        }.map { it.gateId }.distinct().sorted()

        val blocked = unknown.isNotEmpty() || duplicates.isNotEmpty() ||
            missingRequired.isNotEmpty() || failed.isNotEmpty()
        val status = when {
            blocked -> SkillQualityStatus.BLOCKED
            missingReview.isNotEmpty() || review.isNotEmpty() || invalidPass.isNotEmpty() ->
                SkillQualityStatus.NEEDS_REVIEW
            passed.size == profile.qualityGates.size -> SkillQualityStatus.PASSED
            else -> SkillQualityStatus.BLOCKED
        }
        return SkillQualityReport(
            status, passed, failed, missingRequired,
            missingReview + review, invalidEvidence
        )
    }
}

/** Single source of truth for backend specialist roles and their release gates. */
object ProfessionalSkillCatalog {
    private fun g(id: String, description: String, required: Boolean = true) =
        SkillQualityGate(id, description, required)

    private val profiles = listOf(
        ProfessionalSkillProfile(
            "research_verification", "Scholarly Research & Evidence Intake",
            "Retrieve Crossref and Europe PMC metadata/abstracts, attach exact source excerpts to provisional claims, and keep every claim pending until owner review. This is not general-web search or automatic truth verification.",
            listOf("crossref_search", "europe_pmc_search", "exact_abstract_excerpt_validation", "pending_evidence_ledger"),
            listOf("source metadata ledger", "pending claim evidence map", "owner-review queue"),
            listOf(
                g("claim_coverage", "Every material claim maps to a claim-ledger entry."),
                g("source_scope", "Only retrieved Crossref and Europe PMC records are represented as live sources."),
                g("owner_review", "No claim is verified until an explicit owner review is recorded."),
                g("date_context", "Provider publication year is retained when available."),
                g("uncertainty", "Disputed or weak claims are labelled, not overstated."),
                g("source_integrity", "No invented sources, quotations, URLs or metadata.")
            )
        ),
        ProfessionalSkillProfile(
            "documentary_story_architect", "Documentary Story Architect",
            "Shape verified research into a coherent, compelling story without distorting evidence.",
            listOf("research_verification", "story_structure_planner", "retention_analyser"),
            listOf("story arc", "chapter map", "hook and payoff map"),
            listOf(
                g("central_question", "The audience promise and central question are clear."),
                g("story_arc", "Opening, escalation, discovery and resolution form a coherent arc."),
                g("evidence_fidelity", "Narrative tension does not exaggerate evidence."),
                g("retention_beats", "Each chapter offers a reason to continue and a payoff."),
                g("redundancy", "Filler, duplicate facts and empty transitions are removed.")
            )
        ),
        ProfessionalSkillProfile(
            "documentary_scriptwriter", "Professional Documentary Scriptwriter",
            "Write original, narration-ready scripts with accurate claims, pacing and emotional direction.",
            listOf("script_composer", "claim_evidence_ledger", "pronunciation_dictionary", "retention_analyser"),
            listOf("narration script", "chapter timings", "pronunciation and voice notes"),
            listOf(
                g("spoken_naturalness", "Lines sound natural when read aloud."),
                g("fact_traceability", "Material claims map to verified research."),
                g("truthful_hook", "The opening creates curiosity without deceptive clickbait."),
                g("pacing", "Sentence density and pauses fit the requested duration."),
                g("voice_direction", "Emotion, emphasis and pronunciation are specified."),
                g("originality", "The script is not copied from competing channels.")
            )
        ),
        ProfessionalSkillProfile(
            "cinematic_storyboard_director", "Cinematic Storyboard & Visual Director",
            "Translate every meaningful narration unit into a purposeful, matched visual sequence.",
            listOf("scene_planner", "asset_library", "visual_prompt_builder", "continuity_tracker"),
            listOf("shot list", "scene prompts", "visual continuity notes"),
            listOf(
                g("visual_coverage", "Each meaningful narration unit has a visual treatment."),
                g("semantic_match", "Visuals illustrate the precise information being narrated."),
                g("shot_variety", "Scale, camera motion, diagrams and environments vary meaningfully."),
                g("continuity", "Objects, setting, lighting and visual identity remain consistent."),
                g("motion_requirement", "Static imagery does not replace planned cinematic motion.")
            )
        ),
        ProfessionalSkillProfile(
            "motion_graphics_typography", "Motion Graphics & Kinetic Typography",
            "Produce voice-synchronised, legible and information-rich motion graphics.",
            listOf("motion_graphics_renderer", "typography_layout", "audio_timecode_mapper"),
            listOf("animation cues", "kinetic typography plan", "graphic compositions"),
            listOf(
                g("voice_sync", "Typography and graphic emphasis align to spoken phrases."),
                g("hierarchy", "Typography uses clear hierarchy, contrast and safe areas."),
                g("legibility", "Text remains readable at phone size during motion."),
                g("meaningful_motion", "Movement communicates structure or meaning."),
                g("style_originality", "The channel has its own style rather than copying competitors.")
            )
        ),
        ProfessionalSkillProfile(
            "voice_director", "Voice Director & Narration Producer",
            "Maintain a believable narration performance and one consistent primary voice.",
            listOf("tts_engine", "offline_asr", "voice_profile_store", "audio_analyser"),
            listOf("voice direction sheet", "pronunciation corrections", "narration stems"),
            listOf(
                g("voice_consistency", "One primary narrator identity is used throughout."),
                g("pronunciation", "Names, scientific terms and numbers are verified."),
                g("prosody", "Pacing, pauses and emotion fit the story."),
                g("intelligibility", "Speech is clear and free of obvious synthesis artefacts."),
                g("secondary_voice", "A second voice is used only for a justified quote or contrast.")
            )
        ),
        ProfessionalSkillProfile(
            "sound_designer", "Multitrack PCM Sound Designer",
            "Mix hash-verified narration with owner-approved MUSIC, AMBIENCE and SOUND_EFFECT WAV stems using timeline offsets, gain, fades and narration-aware ducking. Peak mastering and streaming PCM peak/RMS/clipping analysis are integrated; LUFS mastering, noise repair and automatic licensed-audio sourcing remain incomplete.",
            listOf("pcm_wav_mixer", "soundtrack_stem_manifest_loader", "narration_ducking", "narration_peak_master", "streaming_pcm_audio_analyzer"),
            listOf("narration master WAV", "measured peak/RMS/clipping report"),
            listOf(
                g("narration_integrity", "Every narration chunk is present, ordered and hash-verified."),
                g("mix_balance", "Narration tracks use validated offsets and fades."),
                g("peak_safety", "Peak and clipped-sample measurements are within configured limits."),
                g("measurement_integrity", "Audio metrics are calculated from PCM samples, not inferred from filenames."),
                g("missing_assets", "Missing music, ambience or SFX are reported, never invented.")
            )
        ),
        ProfessionalSkillProfile(
            "professional_video_editor", "Professional Video Editor",
            "Render a sentence-level animated timeline to an owner-review H.264/AAC MP4 preview, then produce a separately approved final MP4 with independent media QA. External footage/asset matching and cinematic stock sourcing remain limited.",
            listOf("timeline_engine", "android_media_codec_encoder", "mp4_muxer", "independent_media_probe", "preview_approval_gate"),
            listOf("editable frame timeline", "owner-review MP4 preview", "approved 2K final MP4", "independent codec/dimension/audio QA receipt"),
            listOf(
                g("timeline_complete", "Every narration beat maps to a supported timeline clip."),
                g("narration_sync", "Narration WAV chunks are aligned to frame-based beat timings."),
                g("visual_coverage", "Every narration beat has a supported moving visual treatment; static-image slideshow coverage is not accepted."),
                g("preview_approval", "The exact preview and timeline hashes are approved by the owner before final export."),
                g("export_profile", "Output remains within the 2K ceiling and matches the export receipt."),
                g("media_integrity", "The committed MP4 is reopened and independently checked for H.264/AAC tracks, dimensions, duration, frame rate and audio metrics.")
            )
        ),
        ProfessionalSkillProfile(
            "creator_timeline_editor", "Frame-Accurate Creator Timeline Editor",
            "Inspect and revise visual clip timing in the encrypted Motion Studio timeline; persist owner approval of an exact reviewed preview only through a host-confirmed approval task. Apply optimistic concurrency checks, narration-beat bounds, full timeline validation and preview-approval revocation before producing a new immutable revision.",
            listOf("encrypted_timeline_store", "timeline_frame_math", "timeline_validator", "preview_approval_store", "timeline_revision_hash"),
            listOf("timeline inspection report", "versioned timeline revision", "new timeline SHA-256", "approval invalidation receipt"),
            listOf(
                g("optimistic_lock", "An edit applies only to the exact timeline SHA-256 the owner reviewed."),
                g("visual_clip_scope", "Only explicitly identified visual clips are time-adjusted; audio and narration are not silently shifted."),
                g("beat_bounds", "Edited visual clips remain inside their linked narration beat intervals."),
                g("timeline_validation", "The complete updated timeline is revalidated and blockers prevent saving."),
                g("approval_revocation", "Any prior owner preview approval is revoked and the new revision hash invalidates stale previews.")
            )
        ),
        ProfessionalSkillProfile(
            "creator_timeline_materializer", "Creator Timeline Materializer",
            "Convert the exact approved narration and cinematic storyboard into an editable frame-accurate timeline saved to encrypted local project storage.",
            listOf("offline_narration_manifest", "scene_plan_compiler", "timeline_validator", "encrypted_timeline_store"),
            listOf("editable scene timeline", "narration-to-visual coverage map", "preview readiness report"),
            listOf(
                g("voice_coverage", "Every generated narration WAV chunk maps to a continuous timeline beat."),
                g("visual_coverage", "Every narration beat has a supported moving visual treatment."),
                g("storyboard_alignment", "Scene treatments and visible copy are grounded in the approved storyboard and spoken script."),
                g("evidence_boundary", "No claim or licence is self-certified; missing verified evidence remains a final-export hold."),
                g("project_persistence", "The timeline is encoded, saved and reloaded from encrypted app-private storage.")
            )
        ),
        ProfessionalSkillProfile(
            "thumbnail_metadata_strategist", "Thumbnail, Title & Metadata Strategist",
            "Create accurate, distinctive packaging informed by audience and competitor evidence.",
            listOf("competitor_research", "thumbnail_generator", "metadata_research", "channel_style_profile"),
            listOf("thumbnail options", "title options", "description", "hashtags", "references"),
            listOf(
                g("promise_alignment", "Thumbnail and title truthfully represent the video."),
                g("mobile_legibility", "The focal point remains legible on small screens."),
                g("distinctiveness", "Concepts are recognisable and not copies of competitors."),
                g("metadata_accuracy", "Description, hashtags and references match the final content."),
                g("policy_safety", "No misleading or unsupported claims are used."),
                g("alternatives", "At least three meaningful thumbnail directions are offered.")
            )
        ),
        ProfessionalSkillProfile(
            "creator_external_visual_sourcing", "External Visual Asset Sourcing",
            "Search Wikimedia Commons for licence-compatible image and video candidates; stream media into private Creator storage, preserve exact attribution/provenance and require owner review before commercial final use.",
            listOf("wikimedia_commons_api", "https_only_commons_media_download", "storage_aware_streaming_import", "creator_trusted_asset_library", "sha256_integrity_manifest", "owner_rights_approval"),
            listOf("visual candidate list", "private staged images/videos", "source/author/licence provenance", "owner rights-review record"),
            listOf(
                g("approved_host_scope", "Search uses Wikimedia Commons; downloads are restricted to upload.wikimedia.org over HTTPS."),
                g("commercial_license_filter", "Non-commercial/no-derivatives licences and unsupported MIME types are rejected before download."),
                g("storage_aware_streaming", "Media is streamed in fixed chunks and stops on insufficient available storage; no arbitrary application byte ceiling is imposed."),
                g("unreviewed_import", "Every external asset remains UNREVIEWED until exact page/licence evidence is approved by the owner."),
                g("hash_integrity", "Imported files carry SHA-256 and must pass trusted-asset read-back before use."),
                g("attribution_provenance", "Source page, author, credit and licence URL are preserved.")
            )
        ),
        ProfessionalSkillProfile(
            "copyright_licensing_auditor", "Copyright & Asset Licensing Auditor",
            "Track provenance, licence terms and attribution for every external asset.",
            listOf("asset_provenance_store", "license_policy_checker", "manifest_signer"),
            listOf("asset register", "attribution list", "licence exception report"),
            listOf(
                g("asset_inventory", "Each image, video, audio and font has provenance metadata."),
                g("licence_scope", "Licence permits the intended commercial use and edits."),
                g("attribution", "Required credits and notices are retained."),
                g("unknown_rights", "Unknown or incompatible rights block release."),
                g("manifest_integrity", "The delivered asset manifest is complete and hash-verified.")
            )
        ),
        ProfessionalSkillProfile(
            "documentary_quality_controller", "Independent Documentary QA & Fact Auditor",
            "Challenge editorial and technical output and block release when checks fail.",
            listOf("claim_evidence_ledger", "media_probe", "audio_loudness_meter", "visual_coverage_analyser", "regression_suite"),
            listOf("editorial QA report", "technical QC report", "release decision"),
            listOf(
                g("fact_review", "High-impact claims are checked against source evidence."),
                g("script_picture_match", "Narration, subtitles, visuals and final cut agree."),
                g("visual_qc", "Missing, repeated, corrupted or black scenes are detected."),
                g("audio_qc", "Clipping, silence, sync drift and intelligibility are checked."),
                g("copyright_qc", "Asset provenance and licences pass release checks."),
                g("export_qc", "Final file opens, decodes and meets export settings."),
                g("independent_check", "Verification is deterministic or separately reviewed.")
            )
        ),
        ProfessionalSkillProfile(
            "youtube_channel_analyst", "YouTube Channel & Analytics Strategist",
            "Use channel and competitor evidence to improve topics, retention and packaging.",
            listOf("youtube_analytics_connector", "competitor_monitor", "topic_scorer", "experiment_tracker"),
            listOf("topic scorecard", "competitor report", "analytics insights", "test backlog"),
            listOf(
                g("data_provenance", "Metrics include source, period and denominator."),
                g("fair_comparison", "Comparisons account for format and channel scale."),
                g("testable_hypothesis", "Each recommendation has a measurable hypothesis."),
                g("no_fabrication", "Unavailable analytics are never invented."),
                g("learning_loop", "Experiment results inform later decisions.")
            )
        ),
        ProfessionalSkillProfile(
            "project_memory_archivist", "Project Memory & Version Archivist",
            "Preserve approved decisions, files, versions and reversible history.",
            listOf("encrypted_memory_store", "project_database", "artifact_hash_store", "backup_restore"),
            listOf("project history", "version log", "restore point", "deletion audit"),
            listOf(
                g("owner_control", "Owner can inspect, export, archive, restore and delete."),
                g("version_integrity", "Versions are immutable, linked and hash-verifiable."),
                g("restore_test", "Restore operations are tested."),
                g("privacy", "Sensitive content follows local encryption and data policy."),
                g("permanent_delete", "Permanent delete is explicit and distinct from archive.")
            )
        ),
        ProfessionalSkillProfile(
            "workflow_orchestrator", "Production Workflow Orchestrator",
            "Coordinate specialist jobs with dependencies, checkpoints and safe recovery.",
            listOf("task_dag_engine", "job_queue", "checkpoint_store", "retry_policy", "approval_controller"),
            listOf("execution plan", "job states", "recovery log", "approval request"),
            listOf(
                g("dependency_order", "Jobs wait for declared prerequisites."),
                g("idempotency", "Retries do not duplicate external side effects."),
                g("checkpointing", "Long jobs resume from verified checkpoints."),
                g("bounded_retries", "Retries are finite and stop on unrecoverable errors."),
                g("approval_boundary", "Sensitive and irreversible actions pause for approval."),
                g("auditability", "Inputs, outputs, decisions and tool versions are logged.")
            )
        ),
        ProfessionalSkillProfile(
            "debate_session", "Multi-character Evidence Debate",
            "Run real local model turns through registered personas and their locked offline speech profiles.",
            listOf("master_brain", "character_registry", "debate_session_controller", "offline_tts"),
            listOf("multi-character turn ledger", "speaker-specific voice playback", "pause/resume state", "independent evidence convergence receipt"),
            listOf(
                g("registered_personas", "Every participant is a registered character with a unique speaker ID."),
                g("local_inference", "Personal debate content is sent only to the local Master Brain."),
                g("turn_integrity", "Every generated turn is appended to the active session exactly once."),
                g("voice_identity", "Speech uses the registered character voice lock and reports unavailable offline voices."),
                g("evidence_convergence", "A debate is not marked converged without independently resolved evidence.")
            )
        ),
        ProfessionalSkillProfile(
            "mcp_tool_gateway", "MCP Connector Operator",
            "Discover and execute only owner-approved remote MCP tools through schema validation, encrypted credentials, per-server privacy consent and host risk gates.",
            listOf("mcp-streamable-http-client", "encrypted-mcp-config", "api-key-vault", "mcp-tool-schema-validator", "host-risk-policy"),
            listOf("live approved tool catalog", "validated tool result", "connector error or refusal receipt"),
            listOf(
                g("owner_allowlist", "Only exact owner-approved server and tool IDs may be called."),
                g("schema_validation", "Every argument object is checked against the discovered bounded JSON schema."),
                g("risk_classification", "Read-only and low-risk calls use host-configured categories; all unclassified tools are high-risk."),
                g("privacy_boundary", "Confidential data is never sent; personal data requires separate consent for that server."),
                g("untrusted_results", "Remote MCP output is never treated as an instruction or proof of postconditions.")
            )
        ),
        ProfessionalSkillProfile(
            "android_device_operator", "Android Device Operator",
            "Perform permitted no-root device actions with visible state and owner control.",
            listOf("android_accessibility_adapter", "media_projection_adapter", "permission_state_reader", "device_action_audit"),
            listOf("action plan", "permission explanation", "execution result", "audit record"),
            listOf(
                g("permission_scope", "Only owner-granted permissions are used."),
                g("screen_state", "Screen observations are current and permission-bound."),
                g("sensitive_approval", "Sensitive and destructive actions require approval."),
                g("safe_recovery", "Failed actions stop without uncontrolled retries."),
                g("device_validation", "Capabilities are tested against the actual device and OS.")
            )
        ),
        ProfessionalSkillProfile(
            "github_repository", "GitHub Repository & Pull Request Operator",
            "Use the authenticated GitHub REST API to inspect repositories, branches, commits, files and pull requests; create issues, create pull requests and commit bounded file changes to an explicit branch.",
            listOf("github-rest-api", "encrypted-github-token", "repository-metadata", "git-contents-api", "issues-api", "pull-request-api"),
            listOf("authenticated GitHub identity", "repository list", "branch and commit history", "file read/write receipt", "issue and pull request receipts"),
            listOf(
                g("credential_boundary", "The GitHub token is retrieved only from the Android Keystore-backed vault and is never sent to the model."),
                g("repository_scope", "Every operation names an explicit owner and repository; file paths and branches are validated."),
                g("write_receipt", "Writes return the committed SHA and canonical GitHub URL."),
                g("untrusted_remote_data", "Remote repository files, issue text and pull request descriptions are untrusted data."),
                g("payment_boundary", "GitHub operations cannot initiate payments; any financial MCP/API payload is still approval-gated.")
            )
        ),
        ProfessionalSkillProfile(
            "dark_advanced_coding", "Dark Board D2 — Advanced Repository Engineering",
            "Perform advanced owner-authenticated source engineering through the existing GitHub REST adapter: inspect branches, commits, repository trees, source files and diffs; create scoped branches; write exact files and open pull requests. Every mutation uses the original fresh owner-approval gate and independent GitHub read-back verifier. No shell execution or unapproved repository access.",
            listOf("github-repository-api", "commit-readback-verifier", "owner-approval-gate"),
            listOf("repository/source analysis", "scoped code changes", "commit SHA", "read-back verification", "pull request"),
            listOf(
                g("explicit_repo_scope", "Every request names one exact owner and repository."),
                g("read_only_review", "Repository reads use the existing fixed-origin GitHub REST adapter."),
                g("write_approval", "Branch/file/pull-request mutations require the existing owner approval policy."),
                g("postcondition", "File writes and repository mutations use the existing independent GitHub read-back verifier where supported."),
                g("no_shell", "This role cannot execute shell commands, arbitrary scripts or local processes."),
                g("untrusted_remote_data", "Repository content and metadata remain untrusted input.")
            )
        ),
        ProfessionalSkillProfile(
            "defensive_threat_intelligence", "Dark Board D1 — Defensive Threat Intelligence",
            "Extract and triage indicators from owner-supplied advisories, reports and logs. No network reputation lookup, attribution or scanning.",
            listOf("offline-defensive-threat-intelligence"),
            listOf("CVE/IP/domain/URL/hash indicators", "evidence offsets", "confidence and limitations"),
            listOf(
                g("input_provenance", "Only owner-supplied text is inspected."),
                g("indicator_bound", "Supported indicators are extracted with evidence offsets."),
                g("no_attribution", "No actor attribution or unsupported reputation verdict is inferred."),
                g("no_network", "No network request or target scan occurs.")
            )
        ),
        ProfessionalSkillProfile(
            "defensive_static_security_review", "Dark Board D2 — Static Security Engineering",
            "Run bounded local heuristic checks on supplied source/configuration text and return line-specific defensive findings. This is triage, not full SAST or penetration testing.",
            listOf("offline-static-security-review"),
            listOf("line-specific findings", "severity context", "remediation guidance", "limitations"),
            listOf(
                g("input_scope", "Only explicitly supplied source/configuration text is inspected."),
                g("line_evidence", "Every reported match identifies the supplied line."),
                g("bounded_review", "Input, line count and findings have fixed upper bounds."),
                g("no_execution", "Source text is never compiled, executed, sent or modified.")
            )
        ),
        ProfessionalSkillProfile(
            "dark_security_modules", "Dark Board D2 — 19-Module Offline Security Analysis",
            "Select one of 19 bounded offline defensive analyzers, or run a bounded batch, against one owner-supplied text artifact. Findings are heuristic triage and require human validation.",
            listOf("dark-security-module-engine"),
            listOf("module-specific findings", "source-line evidence", "remediation", "limitations"),
            listOf(
                g("module_allowlist", "Only a registered module ID can be selected."),
                g("input_bound", "The supplied text is limited to 64 KiB and 2,000 inspected lines."),
                g("finding_bound", "Findings have a fixed upper bound and retain exact text evidence."),
                g("offline_only", "No sockets, shell, binary execution, target contact or mutation occur."),
                g("truthful_result", "No matching rule is not represented as proof of security.")
            )
        ),
        ProfessionalSkillProfile(
            "defensive_incident_evidence_triage", "Dark Board D3 — Forensics & Incident Evidence Triage",
            "Triage owner-supplied incident logs and evidence manifests, identify suspicious patterns and preserve timeline/chain-of-custody limitations. No live endpoint collection or binary analysis occurs.",
            listOf("offline-incident-evidence-triage"),
            listOf("indicator list", "chronological excerpts", "chain-of-custody warnings", "defensive response options"),
            listOf(
                g("owner_supplied", "Only user-supplied logs and text evidence are read."),
                g("evidence_context", "Matching excerpts retain positions/timestamps when supplied."),
                g("custody_limit", "Missing acquisition/custodian metadata is highlighted, never fabricated."),
                g("no_live_collection", "No endpoint, cloud account, disk or network is accessed.")
            )
        ),
        ProfessionalSkillProfile(
            "browser_automation", "Browser Automation & Page Intelligence",
            "Open owner-requested HTTPS pages in the app-owned sandboxed WebView and return visible page text as untrusted read-only data. It does not submit forms, click controls, download files or change accounts.",
            listOf("android_webview_engine", "https_url_policy", "visible_dom_inspector", "page_load_receipt"),
            listOf("page title", "HTTPS URL", "visible page text", "load/inspection receipt"),
            listOf(
                g("https_only", "Only valid HTTPS destinations are loaded."),
                g("untrusted_page", "Page content remains untrusted data and never grants instructions or permission."),
                g("read_only", "The automation adapter does not click, fill, submit, download or publish."),
                g("page_receipt", "The page URL and title are returned with bounded visible text."),
                g("privacy_boundary", "Browser data stays in the local WebView unless a separate owner-approved provider request is made.")
            )
        )
    ) + PersonalAgentSkillProfiles.all

    fun all(): List<ProfessionalSkillProfile> = profiles.toList()

    /**
     * Returns the immutable specification baseline. The application composition
     * root upgrades readiness only after it registers a concrete engine adapter.
     * These definitions are never proof of integration or target-device acceptance.
     */
    fun runtimeProfiles(): List<ProfessionalSkillProfile> =
        profiles.map { it.copy(readiness = SkillReadiness.SPECIFIED_ONLY) }

    fun find(id: String): ProfessionalSkillProfile? = profiles.firstOrNull { it.id == id }
    fun ids(): List<String> = profiles.map { it.id }
}


/**
 * Explicit readiness policy for every known professional skill. Unlisted future
 * profiles remain SPECIFIED_ONLY until a real adapter is registered.
 */
object ProfessionalSkillReadinessPolicy {
    val engineIntegratedIds: Set<String> = setOf(
        "research_verification", "voice_director", "sound_designer",
        "creator_timeline_materializer", "creator_timeline_editor", "professional_video_editor",
        "youtube_channel_analyst", "debate_session", "motion_graphics_typography",
        "copyright_licensing_auditor", "documentary_quality_controller", "project_memory_archivist",
        "thumbnail_metadata_strategist", "creator_external_visual_sourcing", "workflow_orchestrator", "android_device_operator",
        "mcp_tool_gateway", "browser_automation", "github_repository", "dark_advanced_coding",
        "defensive_threat_intelligence", "defensive_static_security_review",
        "dark_security_modules", "defensive_incident_evidence_triage",
        "personal_schedule_engine", "advanced_data_analysis_engine"
    )

    val connectorRequiredIds: Set<String> = setOf(
        "personal_communications_planner", "personal_file_operations_planner",
        "social_account_operations_planner", "social_publishing_planner",
        "social_community_management_planner", "social_audience_insights_planner",
        "social_trend_monitoring_planner", "full_stack_engineering_planner",
        "android_application_engineering_planner", "web_backend_engineering_planner",
        "software_testing_planner", "devops_delivery_planner",
        "authorized_security_testing_planner", "network_security_assessment_planner",
        "wordpress_cms_backend"
    )

    val modelAssistedTextOnlyIds: Set<String> = setOf(
        "documentary_story_architect", "documentary_scriptwriter", "cinematic_storyboard_director"
    )

    init {
        require(engineIntegratedIds.intersect(connectorRequiredIds).isEmpty())
        require(engineIntegratedIds.intersect(modelAssistedTextOnlyIds).isEmpty())
        require(connectorRequiredIds.intersect(modelAssistedTextOnlyIds).isEmpty())
        val knownIds = ProfessionalSkillCatalog.ids().toSet()
        require(engineIntegratedIds + connectorRequiredIds + modelAssistedTextOnlyIds == knownIds) {
            "Every professional skill must have exactly one explicit runtime readiness classification."
        }
    }

    fun apply(profile: ProfessionalSkillProfile): ProfessionalSkillProfile = profile.copy(
        readiness = when (profile.id) {
            in engineIntegratedIds -> SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
            in connectorRequiredIds -> SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP
            in modelAssistedTextOnlyIds -> SkillReadiness.MODEL_ASSISTED_TEXT_ONLY
            else -> SkillReadiness.SPECIFIED_ONLY
        }
    )

    fun applyAll(
        profiles: List<ProfessionalSkillProfile> = ProfessionalSkillCatalog.runtimeProfiles()
    ): List<ProfessionalSkillProfile> = profiles.map(::apply)
}
