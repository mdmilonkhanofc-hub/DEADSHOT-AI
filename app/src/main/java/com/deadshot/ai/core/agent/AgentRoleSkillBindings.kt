package com.deadshot.ai.core.agent

/**
 * Canonical host-side mapping from executable specialist roles to concrete
 * registered skill IDs. UI labels and role definitions are not registrations.
 */
data class AgentRoleSkillBinding(
    val roleId: String,
    val skillId: String
) {
    val requiredEngineId: String
        get() = requireNotNull(AgentRoleCatalog.find(roleId)?.requiredEngines?.firstOrNull()) {
            "Specialist role has no executable engine mapping: " + roleId
        }
}

/**
 * The composition root and contract tests consume the same mapping so a new
 * role cannot silently exist in the catalogue without an explicit skill route.
 */
object AgentRoleSkillBindings {
    private val coreBindings: List<AgentRoleSkillBinding> = listOf(
        AgentRoleSkillBinding("research_evidence", "research_verification"),
        AgentRoleSkillBinding("documentary_architect", "documentary_story_architect"),
        AgentRoleSkillBinding("documentary_scriptwriter", "documentary_scriptwriter"),
        AgentRoleSkillBinding("visual_director", "cinematic_storyboard_director"),
        AgentRoleSkillBinding("motion_graphics", "motion_graphics_typography"),
        AgentRoleSkillBinding("voice_director", "voice_director"),
        AgentRoleSkillBinding("sound_designer", "sound_designer"),
        AgentRoleSkillBinding("video_editor", "professional_video_editor"),
        AgentRoleSkillBinding("timeline_editor", "creator_timeline_editor"),
        AgentRoleSkillBinding("thumbnail_metadata", "thumbnail_metadata_strategist"),
        AgentRoleSkillBinding("copyright_auditor", "copyright_licensing_auditor"),
        AgentRoleSkillBinding("independent_qa", "documentary_quality_controller"),
        AgentRoleSkillBinding("youtube_strategist", "youtube_channel_analyst"),
        AgentRoleSkillBinding("project_archivist", "project_memory_archivist"),
        AgentRoleSkillBinding("workflow_orchestrator", "workflow_orchestrator"),
        AgentRoleSkillBinding("android_device_operator", "android_device_operator"),
        AgentRoleSkillBinding("timeline_materializer", "creator_timeline_materializer"),
        AgentRoleSkillBinding("dark_code_engineer", "dark_advanced_coding"),
        AgentRoleSkillBinding("cyber_intelligence", "defensive_threat_intelligence"),
        AgentRoleSkillBinding("security_engineering", "defensive_static_security_review"),
        AgentRoleSkillBinding("security_module_analyst", "dark_security_modules"),
        AgentRoleSkillBinding("forensics_defense", "defensive_incident_evidence_triage")
    )

    private val dynamicBindings = LinkedHashMap<String, AgentRoleSkillBinding>()

    val all: List<AgentRoleSkillBinding>
        @Synchronized get() = coreBindings + dynamicBindings.values

    init {
        require(coreBindings.map { it.roleId }.distinct().size == coreBindings.size) {
            "Core specialist role-to-skill bindings must be unique."
        }
        require(coreBindings.map { it.roleId }.toSet() == AgentRoleCatalog.core.map { it.id }.toSet()) {
            "Every core specialist role must have exactly one explicit skill binding."
        }
        require(coreBindings.all { it.skillId.isNotBlank() }) { "Specialist skill IDs cannot be blank." }
    }

    @Synchronized
    fun registerDynamic(binding: AgentRoleSkillBinding) {
        require(AgentRoleCatalog.isDynamicRole(binding.roleId)) {
            "Only an already registered dynamic role can receive a dynamic Skill binding."
        }
        require(binding.skillId.matches(Regex("[a-z][a-z0-9._-]{1,79}"))) {
            "Dynamic Skill ID is invalid."
        }
        require(coreBindings.none { it.roleId == binding.roleId } && !dynamicBindings.containsKey(binding.roleId)) {
            "A role-to-skill binding already exists."
        }
        require(AgentRoleCatalog.find(binding.roleId)?.requiredEngines?.isNotEmpty() == true) {
            "The dynamic role has no concrete required execution engine."
        }
        dynamicBindings[binding.roleId] = binding
    }

    @Synchronized
    fun unregisterDynamic(roleId: String) {
        require(dynamicBindings.remove(roleId) != null) { "Dynamic role binding is not registered." }
    }

    @Synchronized
    fun find(roleId: String): AgentRoleSkillBinding? =
        dynamicBindings[roleId] ?: coreBindings.firstOrNull { it.roleId == roleId }
}
