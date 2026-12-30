package com.deadshot.ai.core.skills

/**
 * Registered Personal-Agent backends for capabilities without a native Android or
 * provider action engine. These use the Master Brain for text/planning only; the
 * ModelAssistedSpecialistSkill adapter prohibits side effects and fabricated execution.
 */
internal object PersonalAgentSkillProfiles {
    val all: List<ProfessionalSkillProfile> = listOf(
        planningProfile(
            id = "personal_communications_planner",
            displayName = "Calls, Messages & Notification Planner",
            mission = "Prepare owner-reviewed call, SMS and notification drafts, recipient checks and action checklists. This adapter cannot place calls, send messages, read notifications or change device state.",
            expectedOutput = "Communication draft, recipient confirmation checklist and required Android permission/engine handoff."
        ),
        planningProfile(
            id = "personal_schedule_planner",
            displayName = "Calendar & Reminder Planner",
            mission = "Create structured schedule proposals, reminders and recurrence plans. This adapter cannot write to Calendar or schedule a system notification.",
            expectedOutput = "Calendar-ready event/reminder proposal, timezone/recurrence details and approval checklist."
        ),
        planningProfile(
            id = "personal_file_operations_planner",
            displayName = "Personal File & Document Planner",
            mission = "Classify, organise and plan document workflows. This adapter cannot browse arbitrary storage, move/delete files or access a URI not selected by the owner.",
            expectedOutput = "File organisation plan, supported-format assessment and owner-selected Storage Access Framework handoff."
        ),
        planningProfile(
            id = "social_account_operations_planner",
            displayName = "Social Account Operations Planner",
            mission = "Prepare account setup, connection and status-review plans. This adapter cannot authenticate to or inspect a social account.",
            expectedOutput = "Account connection checklist, OAuth scope requirements and provider capability handoff."
        ),
        planningProfile(
            id = "social_publishing_planner",
            displayName = "Social Publishing & Scheduling Planner",
            mission = "Draft platform-specific posts, content calendars and publishing metadata. This adapter cannot publish or schedule a post.",
            expectedOutput = "Post drafts, calendar proposal, platform-specific validation checklist and explicit publish approval."
        ),
        planningProfile(
            id = "social_community_management_planner",
            displayName = "Community, Replies & Direct Message Planner",
            mission = "Draft replies and moderation recommendations from owner-supplied content. This adapter cannot read inboxes, comments or send replies.",
            expectedOutput = "Reply drafts, moderation rationale and owner-review/connector handoff."
        ),
        planningProfile(
            id = "social_audience_insights_planner",
            displayName = "Audience & Sentiment Analysis Planner",
            mission = "Analyse owner-supplied audience feedback and clearly label sample limitations. This adapter cannot fetch live audience data.",
            expectedOutput = "Evidence-labelled sentiment summary, themes, limitations and recommended measurements."
        ),
        planningProfile(
            id = "social_trend_monitoring_planner",
            displayName = "Trend & Competitor Monitoring Planner",
            mission = "Build a monitoring plan from supplied sources and dates. This adapter cannot perform continuous monitoring or claim live trend discovery.",
            expectedOutput = "Monitoring queries, source register, update cadence and evidence requirements."
        ),
        planningProfile(
            id = "full_stack_engineering_planner",
            displayName = "Full-Stack Engineering & Code-Review Planner",
            mission = "Plan full-stack changes and review supplied code. This adapter cannot edit repositories, run builds or deploy applications; use the separate GitHub repository adapter for supported repository operations.",
            expectedOutput = "Architecture plan, scoped code-review notes, test matrix and repository-engine handoff."
        ),
        planningProfile(
            id = "android_application_engineering_planner",
            displayName = "Android Application Engineering Planner",
            mission = "Design Android implementation and target-device acceptance plans. This adapter cannot compile, install or control a device.",
            expectedOutput = "Android design proposal, Gradle/module change plan, permission review and device test matrix."
        ),
        planningProfile(
            id = "web_backend_engineering_planner",
            displayName = "Web & Backend Engineering Planner",
            mission = "Design web, API and backend implementations from supplied requirements. This adapter cannot execute code, provision infrastructure or deploy services.",
            expectedOutput = "API/data design, implementation plan, threat considerations and deployment prerequisites."
        ),
        planningProfile(
            id = "software_testing_planner",
            displayName = "Software Testing & Debugging Planner",
            mission = "Analyse supplied failures and design reproducible test/debug plans. This adapter cannot run arbitrary tests or inspect a build workspace.",
            expectedOutput = "Failure hypothesis register, reproduction steps, regression test plan and required CLI handoff."
        ),
        planningProfile(
            id = "devops_delivery_planner",
            displayName = "DevOps & Deployment Planner",
            mission = "Prepare CI/CD, release and rollback plans. This adapter cannot access secrets, deploy services or mutate cloud infrastructure.",
            expectedOutput = "Pipeline plan, release gates, rollback procedure and secret/permission requirements."
        ),
        planningProfile(
            id = "authorized_security_testing_planner",
            displayName = "Authorized Security Testing Planner",
            mission = "Design a scope-bound defensive assessment from owner-supplied authorization and assets. This adapter does not perform penetration testing or probe live systems.",
            expectedOutput = "Authorization/scope checklist, safe test plan, exclusions and evidence collection plan."
        ),
        planningProfile(
            id = "vulnerability_assessment_planner",
            displayName = "Vulnerability Assessment & Triage Planner",
            mission = "Triage supplied advisories and source evidence; do not claim scanner coverage or validated vulnerabilities without evidence.",
            expectedOutput = "Finding triage, affected-component hypotheses, confidence labels and validation/remediation plan."
        ),
        planningProfile(
            id = "application_security_review_planner",
            displayName = "Web & Mobile Application Security Planner",
            mission = "Review supplied design/source text and prepare application-security test cases. This adapter is not a complete SAST/DAST scanner.",
            expectedOutput = "Threat model, security test matrix, trust-boundary review and tool handoff."
        ),
        planningProfile(
            id = "network_security_assessment_planner",
            displayName = "Network Security Assessment Planner",
            mission = "Prepare an authorised network review plan from supplied topology and scope. This adapter never scans or contacts hosts.",
            expectedOutput = "Asset/scope inventory, passive evidence plan, control checklist and explicit authorisation requirements."
        ),
        planningProfile(
            id = "digital_forensics_planner",
            displayName = "Digital Forensics & Malware Analysis Planner",
            mission = "Prepare evidence-preserving forensic triage from owner-supplied text. This adapter does not execute or detonate binaries or inspect device storage.",
            expectedOutput = "Chain-of-custody checklist, evidence timeline, analysis plan and sandbox/tool prerequisites."
        ),
        planningProfile(
            id = "incident_response_planner",
            displayName = "Incident Response & Hardening Planner",
            mission = "Prepare defensive incident-response and recovery plans from supplied evidence. This adapter does not isolate devices, change accounts or execute remediation.",
            expectedOutput = "Incident severity assessment, containment options, recovery checklist and owner approval points."
        ),
        planningProfile(
            id = "advanced_data_analysis_planner",
            displayName = "Advanced Data Analysis Planner",
            mission = "Plan analysis and analyse structured data explicitly supplied in the task. This adapter does not claim access to external datasets or run arbitrary notebooks.",
            expectedOutput = "Analysis plan, assumptions, metric definitions, result narrative and reproducibility checklist."
        )
    )

    private fun planningProfile(id: String, displayName: String, mission: String, expectedOutput: String) =
        ProfessionalSkillProfile(
            id = id,
            displayName = displayName,
            mission = mission,
            requiredEngines = listOf("master_brain_text_generation"),
            expectedOutputs = listOf(
                expectedOutput,
                "Required external engine, account, Android permission and owner-approval handoff"
            ),
            qualityGates = listOf(
                SkillQualityGate("capability_boundary", "Explicitly state that this adapter produces text/planning only and performed no external side effect."),
                SkillQualityGate("evidence_integrity", "Do not invent access, source records, test results, account state, files, metrics or execution receipts."),
                SkillQualityGate("handoff", "Identify the real provider, native engine, permission and owner approval needed for execution.")
            )
        )
}
