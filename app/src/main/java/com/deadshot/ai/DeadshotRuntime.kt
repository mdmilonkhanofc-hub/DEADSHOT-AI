package com.deadshot.ai

import android.content.Context
import com.deadshot.ai.core.brain.DeadshotBrain
import com.deadshot.ai.core.brain.KnowledgeAugmentingProvider
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.TaskOrchestrator
import com.deadshot.ai.core.models.BundledModelAssets
import com.deadshot.ai.core.audio.BundledTtsAssets
import com.deadshot.ai.core.audio.AndroidPlatformNarrationEngine
import com.deadshot.ai.core.audio.OfflineAsrRuntime
import com.deadshot.ai.core.audio.AudioModelPackInstaller
import com.deadshot.ai.core.audio.AudioIntelligenceServiceBridge
import com.deadshot.ai.core.audio.DeadshotAudioSessionFactory
import com.deadshot.ai.core.brain.ModelRouter
import com.deadshot.ai.core.knowledge.LocalKnowledgeContextProvider
import com.deadshot.ai.core.providers.GeminiConfigurationStore
import com.deadshot.ai.core.providers.GeminiInteractionsProvider
import com.deadshot.ai.core.providers.LocalLlamaProvider
import com.deadshot.ai.core.providers.LocalLlamaRuntime
import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.LocalKnowledgeLookupSkill
import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import com.deadshot.ai.core.skills.SkillReadiness
import com.deadshot.ai.core.skills.ProfessionalSkillRegistrar
import com.deadshot.ai.core.skills.OpenScholarlyResearchSkill
import com.deadshot.ai.core.skills.CreatorVoiceoverSkill
import com.deadshot.ai.core.skills.CreatorTimelineMaterializerSkill
import com.deadshot.ai.core.skills.CreatorVideoEditorSkill
import com.deadshot.ai.core.skills.CreatorSoundDesignerSkill
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorPreviewArtifactStore
import com.deadshot.ai.core.workflow.AndroidKeystoreCreatorProjectDataProtector
import com.deadshot.ai.core.workflow.GoogleYouTubeOAuthSession
import com.deadshot.ai.core.workflow.CreatorYouTubeApiClient
import com.deadshot.ai.core.workflow.CreatorYouTubeChannelManager
import com.deadshot.ai.core.workflow.CreatorYouTubePublishJobStore
import java.io.File
import com.deadshot.ai.core.research.OpenScholarlyResearchRepository

/** Wires local Qwen Master Brain, local memory/knowledge, optional Gemini Cloud and shared audio intelligence. */
class DeadshotRuntime(context: Context) {
    val configuration = GeminiConfigurationStore(context.applicationContext)
    val youtubeOAuthSession = GoogleYouTubeOAuthSession(context.applicationContext)
    val youtubeChannelManager: CreatorYouTubeChannelManager = CreatorYouTubeApiClient(youtubeOAuthSession)
    val youtubePublishJobStore = CreatorYouTubePublishJobStore(
        File(context.filesDir, "creator-projects"),
        AndroidKeystoreCreatorProjectDataProtector()
    )
    val localKnowledge = LocalKnowledgeContextProvider(context.applicationContext)
    val modelAssets = BundledModelAssets(context.applicationContext)
    val ttsAssets = BundledTtsAssets(context.applicationContext)
    val offlineAsr = OfflineAsrRuntime(context.applicationContext)
    val audioModelInstaller = AudioModelPackInstaller(context.applicationContext)

    // Specialist roles use bounded text/planning adapters unless a real media/research adapter is registered below.
    // Real external engines remain separately gated and are never implied by this registration.
    /**
     * All specialist roles are always available to the Master Brain as backend
     * text/planning adapters. A text adapter is not a substitute for its named
     * production engine: live research, media rendering, licence verification,
     * analytics, persistent project operations and device control remain blocked
     * until their real integrations are installed and independently validated. The sound designer currently produces a verified narration-only PCM master; full licensed music/ambience/SFX sourcing and mastering remain in progress.
     */
    val professionalSkillProfiles = ProfessionalSkillCatalog.runtimeProfiles()
    private val modelAssistedTextSkillIds = professionalSkillProfiles
        .filter { it.readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY }
        .map { it.id }
        .toSet()
    val skillRegistry = SkillRegistry().apply {
        register(LocalKnowledgeLookupSkill(localKnowledge))
    }
    val taskOrchestrator = TaskOrchestrator(skillRegistry)
    /** Qwen3.5-2B is the only selected on-device Master Brain. */
    val localModel = LocalLlamaRuntime.getInstance(context.applicationContext)

    private val localModelProvider = KnowledgeAugmentingProvider(
        LocalLlamaProvider(localModel), localKnowledge
    )
    private val geminiApiProvider = GeminiInteractionsProvider(
        apiKey = configuration::readActiveApiKey,
        allowPersonalData = configuration::allowPersonalData,
        modelId = configuration::modelId
    )
    private val geminiProvider = KnowledgeAugmentingProvider(
        geminiApiProvider,
        localKnowledge
    )

    val brain = DeadshotBrain(
        skillRegistry = skillRegistry,
        modelRouter = ModelRouter(initialProviders()),
        professionalSkillProfiles = professionalSkillProfiles
    )

    init {
        AudioIntelligenceServiceBridge.factory = DeadshotAudioSessionFactory(
            installer = audioModelInstaller,
            asr = offlineAsr,
            brain = brain,
        )
        ProfessionalSkillRegistrar.registerModelAssistedTextAdapters(
            registry = skillRegistry,
            profiles = professionalSkillProfiles,
            generate = { request -> brain.generate(request) },
            excludedSkillIds = setOf("research_verification", "professional_video_editor")
        )
        val voiceProfile = professionalSkillProfiles.first { it.id == "voice_director" }
        skillRegistry.register(
            CreatorVoiceoverSkill(
                profile = voiceProfile,
                engine = AndroidPlatformNarrationEngine(context.applicationContext)
            )
        )
        val soundProfile = professionalSkillProfiles.first { it.id == "sound_designer" }
        skillRegistry.register(
            CreatorSoundDesignerSkill(
                profile = soundProfile,
                projectsRootDirectory = File(context.filesDir, "creator-projects")
            )
        )
        val timelineProfile = professionalSkillProfiles.first { it.id == "creator_timeline_materializer" }
        val timelineStore = CreatorTimelineProjectStore(
            File(context.filesDir, "creator-media"),
            AndroidKeystoreCreatorProjectDataProtector()
        )
        skillRegistry.register(
            CreatorTimelineMaterializerSkill(
                profile = timelineProfile,
                projectsRootDirectory = File(context.filesDir, "creator-projects"),
                projectStore = timelineStore,
                generate = { request -> brain.generate(request) }
            )
        )
        val editorProfile = professionalSkillProfiles.first { it.id == "professional_video_editor" }
        val previewArtifactStore = CreatorPreviewArtifactStore(
            File(context.filesDir, "creator-projects"),
            AndroidKeystoreCreatorProjectDataProtector()
        )
        skillRegistry.register(
            CreatorVideoEditorSkill(
                profile = editorProfile,
                projectsRootDirectory = File(context.filesDir, "creator-projects"),
                timelineStore = timelineStore,
                previewArtifactStore = previewArtifactStore
            )
        )
        val researchProfile = professionalSkillProfiles.first { it.id == "research_verification" }
        skillRegistry.register(
            OpenScholarlyResearchSkill(
                profile = researchProfile,
                repository = OpenScholarlyResearchRepository(),
                projectsRootDirectory = File(context.filesDir, "creator-projects"),
                generate = { request -> brain.generate(request) }
            )
        )
    }

    fun saveGeminiKey(slotIndex: Int, apiKeyInput: String, projectLabel: String) {
        configuration.saveSlot(slotIndex, apiKeyInput, projectLabel)
        refreshProviders()
    }

    fun saveGeminiProjectLabel(slotIndex: Int, projectLabel: String) {
        configuration.saveProjectLabel(slotIndex, projectLabel)
        refreshProviders()
    }

    fun setGeminiFreeTierAttestation(slotIndex: Int, confirmed: Boolean) {
        configuration.setFreeTierAttested(slotIndex, confirmed)
        refreshProviders()
    }

    fun selectGeminiModel(modelId: String) {
        configuration.setModelId(modelId)
        refreshProviders()
    }

    suspend fun testGeminiSlot(slotIndex: Int): com.deadshot.ai.core.providers.GeminiConnectionTestResult {
        val slot = configuration.slotStatus(slotIndex)
        check(slot.hasKey) { "Save a Gemini API key in this slot first." }
        check(slot.freeTierAttested) {
            "Confirm that this Google AI Studio project is using the Free Tier before testing."
        }
        val selectedModel = configuration.modelId()
        configuration.markTestStarted(slotIndex, selectedModel)
        refreshProviders()

        val secret = configuration.readSlotApiKey(slotIndex)
            ?: throw IllegalStateException("The encrypted Gemini key could not be read. Replace this slot's key.")
        val result = geminiApiProvider.testConnection(secret, selectedModel)
        return result.fold(
            onSuccess = { test ->
                configuration.markTestSucceeded(slotIndex, test.modelId, System.currentTimeMillis())
                refreshProviders()
                test
            },
            onFailure = { error ->
                val code = when {
                    error.message?.contains("(401)") == true -> "HTTP_401"
                    error.message?.contains("(402)") == true -> "HTTP_402"
                    error.message?.contains("(403)") == true -> "HTTP_403"
                    error.message?.contains("(429)") == true -> "HTTP_429"
                    error.message?.contains("HTTP 5") == true -> "HTTP_5XX"
                    error is java.net.UnknownHostException || error is java.net.SocketTimeoutException ||
                        error is java.io.IOException ||
                        error.message?.contains("resolve the Gemini API host", ignoreCase = true) == true ||
                        error.message?.contains("timed out", ignoreCase = true) == true ||
                        error.message?.contains("network request failed", ignoreCase = true) == true -> "NETWORK"
                    else -> "TEST_FAILED"
                }
                configuration.markTestFailed(slotIndex, selectedModel, code)
                refreshProviders()
                throw error
            }
        )
    }

    fun activateGeminiSlot(slotIndex: Int) {
        configuration.activateSlot(slotIndex)
        refreshProviders()
    }

    fun removeGeminiSlot(slotIndex: Int) {
        configuration.removeSlot(slotIndex)
        refreshProviders()
    }

    /** Compatibility for older call sites. A stored key is not activated without Free Tier confirmation and a live test. */
    @Deprecated("Use the five-slot Gemini setup methods.")
    fun configure(apiKeyInput: String, modelId: String, allowPersonalData: Boolean) {
        if (apiKeyInput.isNotBlank()) {
            val existingLabel = configuration.slotStatus(0).projectLabel
            configuration.saveSlot(0, apiKeyInput, existingLabel)
        }
        configuration.setModelId(modelId)
        configuration.setAllowPersonalData(allowPersonalData)
        refreshProviders()
    }

    fun clearProvider() {
        configuration.clearApiKey()
        configuration.setAllowPersonalData(false)
        refreshProviders()
    }

    fun refreshProviders() {
        brain.modelRouter.replaceProviders(initialProviders())
    }

    private fun initialProviders(): List<ModelProvider> = buildList {
        // Qwen3.5-2B via the app's pinned llama.cpp build is the primary local provider.
        add(localModelProvider)
        // Only an owner-activated, attested and recently tested Free Tier slot
        // is exposed to the Master Brain. Slots are never rotated on 401/403/429.
        if (configuration.isActiveSlotReady()) add(geminiProvider)
    }
}
