package com.deadshot.ai.core.agent

import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.McpToolGatewaySkill
import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import com.deadshot.ai.core.skills.ProfessionalSkillReadinessPolicy
import com.deadshot.ai.core.skills.SkillReadiness

enum class PersonalAgentMode { NORMAL, DARK }

enum class AgentGenderPresentation { MALE }

data class PersonalAgentSkill(
    val id: String,
    val name: String,
    val description: String,
    /** Exact production SkillRegistry ID. Null means the engine is not implemented yet. */
    val backendSkillId: String? = null
)

data class PersonalAgentSkillGroup(
    val id: String,
    val title: String,
    val description: String,
    val skills: List<PersonalAgentSkill>
)

data class PersonalAgentProfile(
    val id: String,
    val displayName: String,
    val mode: PersonalAgentMode,
    val domain: String,
    val summary: String,
    val personality: String,
    val boardroomStyle: String,
    val avatarMonogram: String,
    val avatarAccentArgb: Long,
    val avatarArchetype: String,
    /** Stable AndroidSpeechOutput profile key for this Agent's offline Bengali voice lock. */
    val voiceCharacterId: String,
    val inheritedAgentIds: List<String> = emptyList(),
    val skillGroups: List<PersonalAgentSkillGroup>,
    /** Exact parent backend SkillRegistry IDs permitted to cross the NORMAL → DARK boundary. */
    val inheritedBackendSkillIds: Set<String> = emptySet(),
    val genderPresentation: AgentGenderPresentation = AgentGenderPresentation.MALE,
    val characterIdentityId: String = "personal-agent.$id",
    val animationProfileId: String = "agent-motion.$id"
) {
    /** Stable, unique visual asset key consumed by the Agent avatar renderer. */
    val avatarAssetId: String get() = "agent-avatar.$id"
    init {
        require(id.matches(Regex("[a-z][a-z0-9_-]{1,31}")))
        require(displayName.isNotBlank() && domain.isNotBlank())
        require(avatarMonogram.isNotBlank() && voiceCharacterId.isNotBlank())
        require(genderPresentation == AgentGenderPresentation.MALE) { "Personal Agents must use male character presentation." }
        require(characterIdentityId.isNotBlank() && animationProfileId.isNotBlank())
        require(skillGroups.isNotEmpty())
        require(skillGroups.map { it.id }.distinct().size == skillGroups.size)
        require(skillGroups.all { it.skills.isNotEmpty() })
    }
}

enum class PersonalAgentSkillBackendType {
    NOT_CONNECTED,
    TEXT_PLANNING_ONLY,
    ENGINE_REQUIRES_CONNECTOR_SETUP,
    ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED,
    VERIFIED_ON_TARGET_DEVICE,
    REGISTERED_UNCLASSIFIED
}

enum class PersonalAgentAvailability {
    READY_WITH_LIMITS,
    VERIFIED_ON_TARGET_DEVICE,
    MIXED_CAPABILITIES,
    TEXT_PLANNING_ONLY,
    NEEDS_CONNECTOR_SETUP,
    PARTIALLY_CONNECTED,
    NEEDS_ENGINE_SETUP
}

/**
 * Exactly six user-facing, single-owner agents.
 *
 * Debate characters and the sixteen backend specialist worker roles remain separate
 * registries. A Personal Agent groups related skills; it is never one agent per skill.
 * A null backendSkillId is intentionally visible as not implemented, never executable.
 */
object PersonalAgentCatalog {
    private fun skill(id: String, name: String, description: String, backend: String? = null) =
        PersonalAgentSkill(id, name, description, backend)

    private fun group(id: String, title: String, description: String, vararg skills: PersonalAgentSkill) =
        PersonalAgentSkillGroup(id, title, description, skills.toList())

    private val normalAgentIds = listOf("nexa", "muse", "pulse")

    val all: List<PersonalAgentProfile> = listOf(
        PersonalAgentProfile(
            id = "nexa",
            displayName = "NEXA",
            mode = PersonalAgentMode.NORMAL,
            domain = "Personal Life & Device Operations",
            summary = "ব্যক্তিগত দৈনন্দিন কাজ, ডিভাইস, সময়সূচি ও ব্যক্তিগত তথ্য ব্যবস্থাপনা।",
            personality = "শান্ত, নির্ভরযোগ্য, সহায়ক, বাস্তবমুখী এবং কাজ শেষ হওয়ার প্রমাণে সতর্ক।",
            boardroomStyle = "ব্যবহারযোগ্যতা, ব্যক্তিগত জীবনে প্রভাব, সময় বাঁচানো ও নিরাপদ বাস্তবায়নকে অগ্রাধিকার দেবে।",
            avatarMonogram = "N",
            avatarAccentArgb = 0xFF3B82F6,
            avatarArchetype = "নীল-রূপালি, পরিষ্কার ও মানবিক Personal Operations avatar",
            voiceCharacterId = "normal_n1",
            skillGroups = listOf(
                group("device", "Device & Phone Operations", "Owner-approved Android and device operations.",
                    skill("android-control", "Android Device Control", "Supported no-root device actions.", "android_device_operator"),
                    skill("app-control", "App & Screen Operations", "App navigation and screen-aware assistance; OS permissions required.", "android_device_operator"),
                    skill("calls-messages", "Calls, SMS & Notifications", "Text-only call/message drafts and permission planning; no calls, SMS or notification access is performed.", "personal_communications_planner")
                ),
                group("personal", "Personal Productivity", "Tasks, reminders, schedules and daily routines.",
                    skill("schedule", "App Reminders & Scheduled Workflows", "Owner-approved app reminders and scheduled workflows through encrypted WorkManager storage; no Google Calendar sync.", "personal_schedule_engine"),
                    skill("routine", "Daily Routine Automation", "Owner-controlled repeatable personal routines.", "workflow_orchestrator"),
                    skill("task", "Personal Task Management", "Break personal goals into bounded tasks.", "workflow_orchestrator")
                ),
                group("memory", "Personal Files & Memory", "Organize private information and recoverable project records.",
                    skill("files", "File & Document Handling", "Text-only file organisation and document workflow planning; no arbitrary storage access or file mutation.", "personal_file_operations_planner"),
                    skill("memory", "Personal Knowledge & Project Memory", "Encrypted local project history and archive.", "project_memory_archivist")
                )
            )
        ),
        PersonalAgentProfile(
            id = "muse",
            displayName = "MUSE",
            mode = PersonalAgentMode.NORMAL,
            domain = "Creative & Content Intelligence",
            summary = "তোমার নিজস্ব কনটেন্ট, গবেষণা, লেখা, ভিডিও ও সৃজনশীল কাজ।",
            personality = "সৃজনশীল, কৌতূহলী, নান্দনিক, audience-aware এবং brand voice-এ ধারাবাহিক।",
            boardroomStyle = "নতুন ধারণা, গল্প বলার শক্তি, দর্শকের অভিজ্ঞতা ও কনটেন্টের মৌলিকত্ব নিয়ে প্রস্তাব দেবে।",
            avatarMonogram = "M",
            avatarAccentArgb = 0xFFA855F7,
            avatarArchetype = "বেগুনি-সোনালি Creative Intelligence holographic avatar",
            voiceCharacterId = "normal_n2",
            skillGroups = listOf(
                group("research-writing", "Research & Writing", "Research-led planning and written content.",
                    skill("research", "Content & Source Research", "Research and evidence-backed source collection.", "research_verification"),
                    skill("strategy", "Content Strategy & Calendar", "Topic planning, audience angle and content calendar.", "documentary_story_architect"),
                    skill("writing", "Scripts, Captions & Articles", "Narration, scripts and structured text artifacts.", "documentary_scriptwriter")
                ),
                group("visual", "Visual & Video Production", "Storyboard, motion, thumbnails and video projects.",
                    skill("storyboard", "Storyboard & Visual Direction", "Narrative-to-scene planning.", "cinematic_storyboard_director"),
                    skill("motion", "Motion Graphics", "Timeline-based visual composition.", "motion_graphics_typography"),
                    skill("video", "Video Editing & Timeline", "Editable timeline and real preview/export.", "professional_video_editor"),
                    skill("thumbnail", "Thumbnail & Metadata", "Truthful thumbnail and metadata variants.", "thumbnail_metadata_strategist"),
                    skill("external-assets", "External Visual Assets", "Search and privately stage source-attributed images/video; owner rights review is required.", "creator_external_visual_sourcing")
                ),
                group("audio-quality", "Audio, Rights & Quality", "Voice, sound, licensing and final checks.",
                    skill("voice", "Voiceover & Narration", "Offline narration rendering where a voice engine is ready.", "voice_director"),
                    skill("sound", "Sound Design", "Audio mixing and sound-design receipts.", "sound_designer"),
                    skill("rights", "Copyright & Asset Rights", "Asset provenance and licence audit.", "copyright_licensing_auditor"),
                    skill("qa", "Content Quality Assurance", "Independent media and fact QA.", "documentary_quality_controller")
                )
            )
        ),
        PersonalAgentProfile(
            id = "pulse",
            displayName = "PULSE",
            mode = PersonalAgentMode.NORMAL,
            domain = "Social Media & Digital Presence",
            summary = "তোমার নিজস্ব অনলাইন উপস্থিতি, সোশ্যাল প্ল্যাটফর্ম ও audience insights।",
            personality = "যোগাযোগে দক্ষ, audience-aware, সংযত, বিশ্লেষণধর্মী এবং brand-safe।",
            boardroomStyle = "Audience response, reach, engagement, platform fit ও online reputation-এর প্রভাব তুলে ধরবে।",
            avatarMonogram = "P",
            avatarAccentArgb = 0xFF06B6D4,
            avatarArchetype = "সায়ান-নীল, সংযুক্ত নেটওয়ার্ক ও pulse-ring digital avatar",
            voiceCharacterId = "normal_n3",
            skillGroups = listOf(
                group("social-accounts", "Social Account Operations", "Account-level operations for the owner's authorized accounts.",
                    skill("accounts", "Account Management", "Text-only account setup and OAuth planning; no account authentication or live inspection.", "social_account_operations_planner"),
                    skill("publishing", "Publishing & Scheduling", "Text-only post drafts and content calendars; no social post is published or scheduled.", "social_publishing_planner"),
                    skill("community", "Comments, Replies & DMs", "Text-only reply drafts from owner-supplied content; no inbox is read and no reply is sent.", "social_community_management_planner")
                ),
                group("analytics-growth", "Audience Analytics & Growth", "Analyze channel metrics and plan measurable improvements.",
                    skill("analytics", "Social & Channel Analytics", "Live authorized YouTube channel analytics.", "youtube_channel_analyst"),
                    skill("audience", "Audience & Sentiment Analysis", "Analysis of owner-supplied feedback only; no live audience data is fetched.", "social_audience_insights_planner"),
                    skill("growth", "Growth & Competitor Strategy", "Evidence-led experiments and growth planning.", "youtube_channel_analyst")
                ),
                group("brand-presence", "Brand & Online Presence", "Consistent personal brand communication.",
                    skill("brand", "Brand Voice & Reputation", "Keep personal communication consistent and owner-controlled.", "documentary_story_architect"),
                    skill("monitor", "Trend & Competitor Monitoring", "Text-only monitoring strategy; no continuous or live trend monitoring occurs.", "social_trend_monitoring_planner")
                )
            )
        ),
        PersonalAgentProfile(
            id = "forge",
            displayName = "FORGE",
            mode = PersonalAgentMode.DARK,
            domain = "Advanced Software & App Engineering",
            summary = "Software architecture, coding, app development, integration, testing ও deployment-এর Advanced Engineering workspace.",
            personality = "নির্ভুল, যুক্তিবাদী, পরীক্ষানির্ভর, implementation-focused এবং regression-aware।",
            boardroomStyle = "Architecture, implementation feasibility, dependencies, test evidence ও maintainability নিয়ে কঠোর বিশ্লেষণ দেবে।",
            avatarMonogram = "F",
            avatarAccentArgb = 0xFF8B5CF6,
            avatarArchetype = "অবসিডিয়ান-বেগুনি industrial engineering hologram",
            voiceCharacterId = "dark_d1",
            inheritedAgentIds = normalAgentIds,
            inheritedBackendSkillIds = setOf(
                "android_device_operator",
                "workflow_orchestrator",
                "project_memory_archivist",
                "research_verification"
            ),
            skillGroups = listOf(
                group("engineering", "Software Engineering", "Advanced engineering work; engine availability is checked independently.",
                    skill("coding", "Full-Stack Coding", "Text-only architecture and supplied-code review planning; no local code write, build or deployment.", "full_stack_engineering_planner"),
                    skill("android-apps", "Android & Mobile App Development", "Text-only Android implementation and device-test planning; no app compilation or installation.", "android_application_engineering_planner"),
                    skill("web-apps", "Web & Backend Application Development", "Text-only web/API design and implementation planning; no code execution or deployment.", "web_backend_engineering_planner")
                ),
                group("architecture", "Architecture & Integration", "Design robust systems and service boundaries.",
                    skill("architecture", "System & Database Architecture", "Architecture planning and data modeling.", "workflow_orchestrator"),
                    skill("apis", "API & Repository Operations", "Owner-authorized GitHub repository, branch and file operations.", "github_repository"),
                    skill("integration", "AI & Third-Party Integration", "Integrate approved connected capabilities.", "mcp_tool_gateway")
                ),
                group("quality", "Testing & Delivery", "Verification, regression control and release evidence.",
                    skill("testing", "Debugging & Automated Testing", "Text-only failure analysis and regression test planning; no test process is executed.", "software_testing_planner"),
                    skill("delivery", "DevOps & Deployment", "Text-only CI/CD and release planning; no cloud deployment or infrastructure change.", "devops_delivery_planner")
                )
            )
        ),
        PersonalAgentProfile(
            id = "phantom",
            displayName = "PHANTOM",
            mode = PersonalAgentMode.DARK,
            domain = "Cybersecurity & Digital Defense",
            summary = "তোমার নিজের বা স্পষ্টভাবে অনুমোদিত সিস্টেমের নিরাপত্তা পরীক্ষা, threat analysis ও defense.",
            personality = "সতর্ক, সন্দেহপ্রবণ, গোপনীয়তা-সচেতন, প্রমাণনির্ভর এবং risk-first।",
            boardroomStyle = "Threat model, attack surface, exploitability, impact, mitigation এবং অনুমতির সীমানা যাচাই করবে।",
            avatarMonogram = "PH",
            avatarAccentArgb = 0xFFDC2626,
            avatarArchetype = "কালো-ক্রিমসন defensive cyber guardian avatar",
            voiceCharacterId = "dark_d2",
            inheritedAgentIds = normalAgentIds,
            inheritedBackendSkillIds = setOf(
                "research_verification",
                "project_memory_archivist"
            ),
            skillGroups = listOf(
                group("assessment", "Authorized Security Assessment", "Security testing is restricted to owned or explicitly authorized targets.",
                    skill("ethical-testing", "Ethical Hacking & Penetration Testing", "Authorised-scope planning only; no penetration test, probing or exploit execution.", "authorized_security_testing_planner"),
                    skill("vulnerability", "Vulnerability Assessment", "Offline static source/configuration review only; no live network probing or validated exploitability claim.", "defensive_static_security_review"),
                    skill("web-mobile-security", "Web & Mobile App Security", "Offline static source/configuration review only; not a complete SAST/DAST or live app scan.", "defensive_static_security_review")
                ),
                group("defense", "Threat Intelligence & Defense", "Detection, incident handling and hardening.",
                    skill("network", "Network Security", "Authorised network assessment planning only; no host discovery or network scanning.", "network_security_assessment_planner"),
                    skill("forensics", "Incident Log & Evidence Triage", "Triage owner-supplied logs and evidence manifests; no binary execution, disk imaging or malware sandbox.", "defensive_incident_evidence_triage"),
                    skill("incident", "Incident Response & Hardening", "Evidence triage and recovery guidance from supplied artefacts; no automatic device isolation or cloud remediation.", "defensive_incident_evidence_triage")
                )
            )
        ),
        PersonalAgentProfile(
            id = "atlas",
            displayName = "ATLAS",
            mode = PersonalAgentMode.DARK,
            domain = "Advanced Systems & Automation",
            summary = "Complex automation, multi-agent coordination, technical research ও system-level optimization.",
            personality = "দূরদর্শী, পদ্ধতিগত, system-oriented, ধৈর্যশীল এবং dependency-aware।",
            boardroomStyle = "সমগ্র architecture, system-wide trade-off, automation boundaries, resilience ও long-term impact একত্র করবে।",
            avatarMonogram = "A",
            avatarAccentArgb = 0xFF0F9D8A,
            avatarArchetype = "টিল-সিলভার orbital systems architect hologram",
            voiceCharacterId = "dark_d3",
            inheritedAgentIds = normalAgentIds,
            inheritedBackendSkillIds = setOf(
                "android_device_operator",
                "workflow_orchestrator",
                "project_memory_archivist",
                "research_verification",
                "youtube_channel_analyst"
            ),
            skillGroups = listOf(
                group("orchestration", "Complex Workflow & Multi-Agent Orchestration", "Coordinate dependencies and bounded execution.",
                    skill("workflow", "Complex Workflow Automation", "Dependency-aware workflows, approvals and checkpoints.", "workflow_orchestrator"),
                    skill("agents", "Multi-Agent Orchestration", "Coordinate the registered personal agents and specialist worker adapters.", "workflow_orchestrator"),
                    skill("device", "Advanced Device Automation", "Owner-approved Android operations with OS permission boundaries.", "android_device_operator")
                ),
                group("systems", "Systems & Infrastructure", "System architecture, integrations and resource optimization.",
                    skill("architecture", "System Architecture", "Plan resilient system boundaries.", "workflow_orchestrator"),
                    skill("integrations", "API, MCP & Service Integration", "Owner-allowlisted connector tool execution.", "mcp_tool_gateway"),
                    skill("memory", "System Knowledge & Project Memory", "Encrypted local project history and records.", "project_memory_archivist")
                ),
                group("intelligence", "Advanced Research & Analysis", "Technical research and evidence-aware decision support.",
                    skill("research", "Technical Research", "Source-grounded scholarly retrieval.", "research_verification"),
                    skill("browser", "Browser & Web Inspection", "Read-only HTTPS page inspection.", "browser_automation"),
                    skill("data", "Advanced Data Analysis", "On-device CSV statistics and quality checks on owner-supplied data; no external transfer or arbitrary SQL execution.", "advanced_data_analysis_engine")
                )
            )
        )
    )

    private val byId = all.associateBy { it.id }

    init {
        require(all.size == 6) { "DEADSHOT must expose exactly six Personal Agents." }
        require(all.map { it.id }.distinct().size == 6) { "Personal Agent IDs must be unique." }
        require(all.count { it.mode == PersonalAgentMode.NORMAL } == 3)
        require(all.count { it.mode == PersonalAgentMode.DARK } == 3)
        require(byId.keys == setOf("nexa", "muse", "pulse", "forge", "phantom", "atlas"))
        require(all.all { it.genderPresentation == AgentGenderPresentation.MALE })
        require(all.map { it.characterIdentityId }.distinct().size == all.size)
        require(all.map { it.animationProfileId }.distinct().size == all.size)
        require(all.map { it.avatarAssetId }.distinct().size == all.size) {
            "Every Personal Agent must own a distinct avatar asset identity."
        }
        require(all.map { it.avatarMonogram }.distinct().size == all.size)
        require(all.map { it.avatarArchetype }.distinct().size == all.size)
        require(all.map { it.voiceCharacterId }.distinct().size == all.size)
        val normalProfiles = all.filter { it.mode == PersonalAgentMode.NORMAL }
        val darkProfiles = all.filter { it.mode == PersonalAgentMode.DARK }
        require(normalProfiles.all { it.inheritedAgentIds.isEmpty() && it.inheritedBackendSkillIds.isEmpty() }) {
            "NORMAL Agents must never inherit capabilities."
        }
        val normalBackendIds = normalProfiles.flatMap { profile ->
            profile.skillGroups.flatMap { it.skills }.mapNotNull { it.backendSkillId }
        }.toSet()
        darkProfiles.forEach { profile ->
            require(profile.inheritedAgentIds.all { parentId ->
                byId[parentId]?.mode == PersonalAgentMode.NORMAL
            }) { "DARK Agents may inherit only NORMAL Agent identities." }
            require(profile.inheritedBackendSkillIds.all { it in normalBackendIds }) {
                "A DARK Agent inherited a skill not declared by a NORMAL Agent."
            }
        }
    }

    fun find(id: String): PersonalAgentProfile? = byId[id]
    fun forMode(mode: PersonalAgentMode): List<PersonalAgentProfile> = all.filter { it.mode == mode }

    /** Runtime availability is derived only from real SkillRegistry entries. */
    class Directory(
        private val skills: SkillRegistry,
        private val dynamicProfiles: () -> List<PersonalAgentProfile> = { emptyList() },
        private val assignedSkillIds: (String) -> Set<String> = { emptySet() }
    ) {
        /** Shared, read-only research capability; never grants external page actions. */
        private val sharedInternalReadOnlySkillIds = setOf("browser_automation")
        fun allAgents(): List<PersonalAgentProfile> = (PersonalAgentCatalog.all + dynamicProfiles()).distinctBy { it.id }.map(::decorate)
        fun forMode(mode: PersonalAgentMode): List<PersonalAgentProfile> = allAgents().filter { it.mode == mode }
        fun findAgent(id: String): PersonalAgentProfile? =
            (PersonalAgentCatalog.find(id) ?: dynamicProfiles().firstOrNull { it.id == id })?.let(::decorate)
        private fun decorate(profile: PersonalAgentProfile): PersonalAgentProfile {
            val declared = profile.skillGroups.flatMap { it.skills }.mapNotNull { it.backendSkillId }.toSet()
            val additions = assignedSkillIds(profile.id).filter { it !in declared }.mapNotNull { id ->
                skills.find(id)?.let { skill -> PersonalAgentSkill("auto-" + id.take(80), skill.displayName,
                    "Auto-matched registered skill; execution remains gated by Sentinel and verification.", id) }
            }
            if (additions.isEmpty()) return profile
            return profile.copy(skillGroups = profile.skillGroups + PersonalAgentSkillGroup(
                "auto-assigned-${profile.id}", "Automatically Assigned Skills",
                "Capability-matched registered skills.", additions))
        }
        fun availableBackendSkillIds(profile: PersonalAgentProfile): Set<String> =
            resolveSkills(profile, linkedSetOf())
                .filter { skill ->
                    backendType(skill) != PersonalAgentSkillBackendType.NOT_CONNECTED &&
                        backendType(skill) != PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP
                }
                .mapNotNull { it.backendSkillId }
                .toSet()

        /**
         * Registry membership alone is not a claim that a Skill has a native action engine.
         * Preserve the Professional Skill readiness boundary in every Agent UI and execution list.
         */
        fun backendType(skill: PersonalAgentSkill): PersonalAgentSkillBackendType {
            val id = skill.backendSkillId ?: return PersonalAgentSkillBackendType.NOT_CONNECTED
            if (skills.find(id) == null) return PersonalAgentSkillBackendType.NOT_CONNECTED
            val profile = ProfessionalSkillCatalog.find(id)
                ?: return PersonalAgentSkillBackendType.REGISTERED_UNCLASSIFIED
            return when (ProfessionalSkillReadinessPolicy.apply(profile).readiness) {
                SkillReadiness.MODEL_ASSISTED_TEXT_ONLY ->
                    PersonalAgentSkillBackendType.TEXT_PLANNING_ONLY
                SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP -> {
                    val adapter = skills.find(id) as? McpToolGatewaySkill
                    if (adapter?.availableTools().isNullOrEmpty()) {
                        PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP
                    } else {
                        PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED
                    }
                }
                SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED ->
                    PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED
                SkillReadiness.VERIFIED_ON_TARGET_DEVICE ->
                    PersonalAgentSkillBackendType.VERIFIED_ON_TARGET_DEVICE
                SkillReadiness.SPECIFIED_ONLY,
                SkillReadiness.ENGINE_INTEGRATION_IN_PROGRESS,
                SkillReadiness.DISABLED ->
                    PersonalAgentSkillBackendType.REGISTERED_UNCLASSIFIED
            }
        }

        fun backendLabel(skill: PersonalAgentSkill): String = when (backendType(skill)) {
            PersonalAgentSkillBackendType.NOT_CONNECTED -> "SETUP REQUIRED"
            PersonalAgentSkillBackendType.TEXT_PLANNING_ONLY -> "TEXT ONLY · NO ACTION ENGINE"
            PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP -> "MCP ENGINE · CONNECTOR SETUP REQUIRED"
            PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED -> "ENGINE INTEGRATED · DEVICE UNVERIFIED"
            PersonalAgentSkillBackendType.VERIFIED_ON_TARGET_DEVICE -> "DEVICE VERIFIED"
            PersonalAgentSkillBackendType.REGISTERED_UNCLASSIFIED -> "REGISTERED · READINESS REVIEW"
        }

        fun backendCounts(profile: PersonalAgentProfile): Map<PersonalAgentSkillBackendType, Int> =
            resolveSkills(profile, linkedSetOf()).groupingBy(::backendType).eachCount()

        fun availability(profile: PersonalAgentProfile): PersonalAgentAvailability {
            val states = resolveSkills(profile, linkedSetOf()).map(::backendType)
            val operational = states.filter {
                it != PersonalAgentSkillBackendType.NOT_CONNECTED &&
                    it != PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP
            }
            val connectorSetupRequired = states.any {
                it == PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP
            }
            return when {
                operational.isEmpty() && connectorSetupRequired ->
                    PersonalAgentAvailability.NEEDS_CONNECTOR_SETUP
                operational.isEmpty() -> PersonalAgentAvailability.NEEDS_ENGINE_SETUP
                operational.size < states.size -> PersonalAgentAvailability.PARTIALLY_CONNECTED
                states.all { it == PersonalAgentSkillBackendType.TEXT_PLANNING_ONLY } ->
                    PersonalAgentAvailability.TEXT_PLANNING_ONLY
                states.all { it == PersonalAgentSkillBackendType.VERIFIED_ON_TARGET_DEVICE } ->
                    PersonalAgentAvailability.VERIFIED_ON_TARGET_DEVICE
                states.all { it == PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED } ->
                    PersonalAgentAvailability.READY_WITH_LIMITS
                else -> PersonalAgentAvailability.MIXED_CAPABILITIES
            }
        }

        fun isSkillConnected(skill: PersonalAgentSkill): Boolean =
            backendType(skill) != PersonalAgentSkillBackendType.NOT_CONNECTED &&
                backendType(skill) != PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP

        private fun resolve(profile: PersonalAgentProfile, visited: MutableSet<String>): List<String> =
            resolveSkills(profile, visited).mapNotNull { it.backendSkillId }.distinct()

        private fun resolveSkills(
            profile: PersonalAgentProfile,
            visited: MutableSet<String>
        ): List<PersonalAgentSkill> {
            if (!visited.add(profile.id)) return emptyList()
            val own = profile.skillGroups.flatMap { it.skills }
            val inherited = profile.inheritedAgentIds.flatMap { parentId ->
                PersonalAgentCatalog.find(parentId)
                    ?.let { resolveSkills(it, visited) }
                    .orEmpty()
                    .filter { skill -> skill.backendSkillId in profile.inheritedBackendSkillIds }
            }
            val sharedInternal = sharedInternalReadOnlySkillIds.mapNotNull { id ->
                skills.find(id)?.let { registered ->
                    PersonalAgentSkill(
                        id = "shared-$id",
                        name = registered.displayName,
                        description = "Shared read-only internal web research. Remote page content is untrusted; external actions remain separately gated.",
                        backendSkillId = id
                    )
                }
            }
            return (own + inherited + sharedInternal).distinctBy { it.backendSkillId }
        }
    }
}
