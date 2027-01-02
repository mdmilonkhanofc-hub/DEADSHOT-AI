from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/java/com/deadshot/ai/ui/DeadshotApp.kt"
PROVIDER_CONFIG = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/UnifiedProviderConfiguration.kt"
GEMINI_CATALOG = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GeminiModelCatalog.kt"
GROQ_POLICY = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GroqFreeTierModelPolicy.kt"
GEMINI_PROVIDER = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GeminiModelProvider.kt"
GROQ_PROVIDER = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GroqModelProvider.kt"
OFFICE_IMPORT = ROOT / "app/src/main/java/com/deadshot/ai/core/documents/OfficeArtifactImportEngine.kt"
COMMAND_WORKFLOW = ROOT / "app/src/main/java/com/deadshot/ai/core/workflow/CommandDrivenWorkflowExecutor.kt"
OFFICE_TESTS = ROOT / "app/src/test/java/com/deadshot/ai/core/documents/OfficeArtifactImportEngineTest.kt"
BRAIN_COMMAND_TESTS = ROOT / "app/src/test/java/com/deadshot/ai/core/workflow/ExplicitBrainAnalysisCommandParserTest.kt"
DEVICE_EXECUTOR = ROOT / "app/src/main/java/com/deadshot/ai/core/device/DeviceOwnerCommandExecutor.kt"
DEVICE_SKILL = ROOT / "app/src/main/java/com/deadshot/ai/core/skills/AndroidDeviceOperatorSkill.kt"
DEVICE_UI_PARSER = ROOT / "app/src/main/java/com/deadshot/ai/core/device/DeviceUiCommandParser.kt"
DEVICE_UI_TESTS = ROOT / "app/src/test/java/com/deadshot/ai/core/device/DeviceUiCommandParserTest.kt"
BROWSER_CONTROLLER = ROOT / "app/src/main/java/com/deadshot/ai/core/browser/BrowserSessionController.kt"
BROWSER_AUTOMATION_SKILL = ROOT / "app/src/main/java/com/deadshot/ai/core/skills/BrowserAutomationSkill.kt"
BROWSER_RESEARCH_EXTRACTOR = ROOT / "app/src/main/java/com/deadshot/ai/core/browser/BrowserResearchSourceExtractor.kt"
MASTER_BRAIN = ROOT / "app/src/main/java/com/deadshot/ai/core/brain/MasterBrain.kt"
LOCAL_MEMORY_CONTEXT_COMPILER = ROOT / "app/src/main/java/com/deadshot/ai/core/memory/LocalMemoryContextCompiler.kt"
RAG_IMPORT_VIEW_MODEL = ROOT / "app/src/main/java/com/deadshot/ai/ui/RagDocumentLibraryViewModel.kt"
PLUGIN_MARKETPLACE_SOURCE = ROOT / "app/src/main/java/com/deadshot/ai/core/plugins/PluginMarketplace.kt"
MCP_GATEWAY_SKILL = ROOT / "app/src/main/java/com/deadshot/ai/core/skills/McpToolGatewaySkill.kt"
APP_CONTAINER = ROOT / "app/src/main/java/com/deadshot/ai/di/AppContainer.kt"
NATIVE_GITHUB_PLUGIN = ROOT / "app/src/main/java/com/deadshot/ai/core/plugins/GitHubNativePluginAdapter.kt"
NATIVE_GITHUB_TEST = ROOT / "app/src/test/java/com/deadshot/ai/core/plugins/GitHubNativePluginAdapterTest.kt"
NATIVE_GITHUB_MARKETPLACE_TEST = ROOT / "app/src/test/java/com/deadshot/ai/core/plugins/GitHubNativePluginMarketplaceTest.kt"
NATIVE_YOUTUBE_PLUGIN = ROOT / "app/src/main/java/com/deadshot/ai/core/plugins/NativeYouTubePluginAdapter.kt"
NATIVE_YOUTUBE_TEST = ROOT / "app/src/test/java/com/deadshot/ai/core/plugins/NativeYouTubePluginAdapterTest.kt"
NATIVE_GOOGLE_DRIVE_PLUGIN = ROOT / "app/src/main/java/com/deadshot/ai/core/plugins/NativeGoogleDrivePluginAdapter.kt"
NATIVE_GOOGLE_DRIVE_TEST = ROOT / "app/src/test/java/com/deadshot/ai/core/plugins/NativeGoogleDrivePluginAdapterTest.kt"
PLUGIN_MARKETPLACE_CARD = ROOT / "app/src/main/java/com/deadshot/ai/ui/PluginMarketplaceCard.kt"
SCHEDULE_WORK_POLICY = ROOT / "app/src/main/java/com/deadshot/ai/core/scheduling/OwnerScheduleWorkPolicy.kt"
APPLICATION_BOOTSTRAP = ROOT / "app/src/main/java/com/deadshot/ai/DeadshotApplication.kt"
RAG_INDEX = ROOT / "app/src/main/java/com/deadshot/ai/core/memory/EncryptedRagDocumentIndex.kt"
RAG_INSTRUMENTED_TEST = ROOT / "app/src/androidTest/java/com/deadshot/ai/RagDocumentIndexInstrumentedTest.kt"
RAG_METADATA_FILTER_TEST = ROOT / "app/src/test/java/com/deadshot/ai/core/memory/RagDocumentMetadataFilterTest.kt"
RAG_LIBRARY_CARD = ROOT / "app/src/main/java/com/deadshot/ai/ui/RagDocumentLibraryCard.kt"
BROWSER_PINNED_LOADER = ROOT / "app/src/main/java/com/deadshot/ai/core/browser/PinnedHttpsBrowserResourceLoader.kt"
BROWSER_POLICY_TESTS = ROOT / "app/src/test/java/com/deadshot/ai/core/browser/PinnedBrowserRequestPolicyTest.kt"


class FrontendArchitectureContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = APP.read_text(encoding="utf-8")
        cls.provider_config = PROVIDER_CONFIG.read_text(encoding="utf-8")
        cls.gemini_catalog = GEMINI_CATALOG.read_text(encoding="utf-8")
        cls.groq_policy = GROQ_POLICY.read_text(encoding="utf-8")
        cls.gemini_provider = GEMINI_PROVIDER.read_text(encoding="utf-8")
        cls.groq_provider = GROQ_PROVIDER.read_text(encoding="utf-8")
        cls.office_import = OFFICE_IMPORT.read_text(encoding="utf-8")
        cls.command_workflow = COMMAND_WORKFLOW.read_text(encoding="utf-8")
        cls.office_tests = OFFICE_TESTS.read_text(encoding="utf-8")
        cls.brain_command_tests = BRAIN_COMMAND_TESTS.read_text(encoding="utf-8")
        cls.device_executor = DEVICE_EXECUTOR.read_text(encoding="utf-8")
        cls.device_skill = DEVICE_SKILL.read_text(encoding="utf-8")
        cls.device_ui_parser = DEVICE_UI_PARSER.read_text(encoding="utf-8")
        cls.device_ui_tests = DEVICE_UI_TESTS.read_text(encoding="utf-8")
        cls.browser_controller = BROWSER_CONTROLLER.read_text(encoding="utf-8")
        cls.browser_automation_skill = BROWSER_AUTOMATION_SKILL.read_text(encoding="utf-8")
        cls.browser_research_extractor = BROWSER_RESEARCH_EXTRACTOR.read_text(encoding="utf-8")
        cls.master_brain = MASTER_BRAIN.read_text(encoding="utf-8")
        cls.local_memory_context_compiler = LOCAL_MEMORY_CONTEXT_COMPILER.read_text(encoding="utf-8")
        cls.rag_import_view_model = RAG_IMPORT_VIEW_MODEL.read_text(encoding="utf-8")
        cls.plugin_marketplace_source = PLUGIN_MARKETPLACE_SOURCE.read_text(encoding="utf-8")
        cls.mcp_gateway_skill = MCP_GATEWAY_SKILL.read_text(encoding="utf-8")
        cls.app_container = APP_CONTAINER.read_text(encoding="utf-8")
        cls.native_github_plugin = NATIVE_GITHUB_PLUGIN.read_text(encoding="utf-8")
        cls.native_github_test = NATIVE_GITHUB_TEST.read_text(encoding="utf-8")
        cls.native_github_marketplace_test = NATIVE_GITHUB_MARKETPLACE_TEST.read_text(encoding="utf-8")
        cls.native_youtube_plugin = NATIVE_YOUTUBE_PLUGIN.read_text(encoding="utf-8")
        cls.native_youtube_test = NATIVE_YOUTUBE_TEST.read_text(encoding="utf-8")
        cls.native_google_drive_plugin = NATIVE_GOOGLE_DRIVE_PLUGIN.read_text(encoding="utf-8")
        cls.native_google_drive_test = NATIVE_GOOGLE_DRIVE_TEST.read_text(encoding="utf-8")
        cls.plugin_marketplace_card = PLUGIN_MARKETPLACE_CARD.read_text(encoding="utf-8")
        cls.schedule_work_policy = SCHEDULE_WORK_POLICY.read_text(encoding="utf-8")
        cls.application_bootstrap = APPLICATION_BOOTSTRAP.read_text(encoding="utf-8")
        cls.scheduler_source = (ROOT / "app/src/main/java/com/deadshot/ai/core/scheduling/OwnerTaskScheduler.kt").read_text(encoding="utf-8")
        cls.rag_index = RAG_INDEX.read_text(encoding="utf-8")
        cls.rag_instrumented_test = RAG_INSTRUMENTED_TEST.read_text(encoding="utf-8")
        cls.rag_metadata_filter_test = RAG_METADATA_FILTER_TEST.read_text(encoding="utf-8")
        cls.rag_library_card = RAG_LIBRARY_CARD.read_text(encoding="utf-8")
        cls.browser_pinned_loader = BROWSER_PINNED_LOADER.read_text(encoding="utf-8")
        cls.browser_policy_tests = BROWSER_POLICY_TESTS.read_text(encoding="utf-8")

    def test_main_chat_does_not_embed_internal_dashboard_or_boardroom(self):
        start = self.app.index("private fun ChatScreen(")
        end = self.app.index("private fun MotionStatusCard(", start)
        chat = self.app[start:end]
        for forbidden in (
            "SystemDashboardCard(",
            "BoardRoomPanel(",
            "ScreenIntelligenceCard(",
            "DebateSessionCard(",
            "Open browser",
            "Open Document Studio",
            "Creator Studio",
            "Personal Agent Center",
        ):
            with self.subTest(forbidden=forbidden):
                self.assertNotIn(forbidden, chat)

    def test_backend_owner_command_router_remains_connected(self):
        self.assertIn("ownerAssistantCommandRouter?.handle(", self.app)
        self.assertIn("fun send(text: String)", self.app)

    def test_provider_catalog_has_five_gemini_slots_and_one_groq_slot(self):
        self.assertIn("GEMINI_SLOTS.map { slot ->", self.app)
        self.assertIn("UnifiedProviderConfiguration.GROQ_ID", self.app)
        catalog_start = self.app.index("val catalog = UnifiedProviderConfiguration.GEMINI_SLOTS.map")
        catalog_end = self.app.index("private val mutableState", catalog_start)
        catalog = self.app[catalog_start:catalog_end]
        self.assertEqual(catalog.count("ProviderEntry("), 2)
        self.assertNotIn('ProviderEntry("openrouter"', catalog)

    def test_provider_ui_does_not_request_project_or_owner_attestation_inputs(self):
        controls_start = self.app.index("private fun UnifiedProviderControls(")
        controls_end = self.app.index("@Composable\nprivate fun ProviderCard(", controls_start)
        controls = self.app[controls_start:controls_end]
        self.assertNotIn("Google Cloud project label", controls)
        self.assertNotIn("account label", controls.lower())
        self.assertNotIn("attestation", controls.lower())
        self.assertIn("Test key & find models", controls)

    def test_gemini_model_catalog_uses_each_slot_key_and_free_allowlist(self):
        self.assertIn("GET", self.gemini_catalog)
        self.assertIn('x-goog-api-key', self.gemini_catalog)
        self.assertIn("GeminiFreeTierModelPolicy.isAllowed", self.gemini_catalog)
        self.assertIn("gemini-3.5-flash-lite", self.gemini_catalog)
        self.assertIn("gemini-3.1-flash-lite", self.gemini_catalog)

    def test_provider_runtime_requires_model_discovery(self):
        self.assertIn("configuration.hasDiscoveredModel(id)", self.gemini_provider)
        self.assertIn("configuration.hasDiscoveredModel(id)", self.groq_provider)

    def test_groq_runtime_is_restricted_to_reviewed_free_plan_models(self):
        self.assertIn("GroqFreeTierModelPolicy.isAllowed", self.groq_provider)
        self.assertIn("openai/gpt-oss-120b", self.groq_policy)
        self.assertIn("openai/gpt-oss-20b", self.groq_policy)

    def test_gemini_slots_allow_duplicate_key_and_duplicate_model_usage(self):
        self.assertIn("val GEMINI_SLOTS = listOf(", self.provider_config)
        self.assertIn("GeminiFreeTierModelPolicy.requireAllowedModel(normalized)", self.provider_config)
        self.assertNotIn("distinct non-empty labels", self.provider_config)
        self.assertNotIn("duplicateSlot", self.app)

    def test_document_import_uses_streaming_content_resolver_without_upload_byte_cap(self):
        picker_start = self.app.index("val officeImportPicker")
        picker_end = self.app.index("val pdfLauncher", picker_start)
        picker = self.app[picker_start:picker_end]
        self.assertIn("contentResolver.openInputStream(uri)", picker)
        self.assertIn("OfficeArtifactImportEngine.importStream(", picker)
        self.assertNotIn("ByteArrayOutputStream", picker)
        self.assertNotIn("MAX_INPUT_BYTES", self.office_import)
        self.assertNotIn("readBytes()", self.office_import)

    def test_office_parser_is_streaming_secure_cancellable_and_cleans_staging(self):
        self.assertIn("ZipInputStream", self.office_import)
        self.assertIn("SAXParserFactory.newInstance()", self.office_import)
        self.assertIn("disallow-doctype-decl", self.office_import)
        self.assertIn("external-general-entities", self.office_import)
        self.assertIn("EntityResolver", self.office_import)
        self.assertIn("deleteRecursively()", self.office_import)
        self.assertIn("checkNotInterrupted(isCancelled)", self.office_import)
        self.assertIn("streamsOfficeArchiveLargerThanLegacyTwelveMiBLimit", self.office_tests)
        self.assertIn("importsXlsxFormulaAsLiteralTextWithoutEvaluatingIt", self.office_tests)
        self.assertIn("cancellationStopsStreamingAndRemovesStagedXml", self.office_tests)

    def test_explicit_brain_parallel_and_review_calls_are_wired_into_owner_command_gateway(self):
        self.assertIn("ExplicitBrainAnalysisCommandParser.parse(command, allowedSkillIds)", self.command_workflow)
        self.assertIn("brain.generateParallel(", self.command_workflow)
        self.assertIn("brain.generateWithIndependentReview(", self.command_workflow)
        self.assertIn("allowedSkillIds != null", self.command_workflow)
        self.assertIn("ordinaryChatDoesNotTriggerParallelProviderFanout", self.brain_command_tests)
        self.assertIn("scopedPersonalAgentRunCannotTriggerGlobalParallelProviderFanout", self.brain_command_tests)


    def test_android_communication_opens_system_composers_not_direct_call_or_sms(self):
        self.assertIn("Intent.ACTION_DIAL", self.device_executor)
        self.assertIn("Intent.ACTION_SENDTO", self.device_executor)
        self.assertIn('Uri.fromParts("tel"', self.device_executor)
        self.assertIn('Uri.fromParts("smsto"', self.device_executor)
        self.assertNotIn("Intent.ACTION_CALL", self.device_executor)
        self.assertNotIn("sendTextMessage(", self.device_executor)
        self.assertIn("ownerApproved", self.device_executor)
        self.assertIn("DeviceUiActionRiskPolicy.requiresOwnerApproval(ownerCommand)", self.device_skill)
        self.assertIn("executor.execute(ownerCommand, ownerApproved = task.ownerApproved)", self.device_skill)
        self.assertIn("DeviceUiActionType.DIAL_NUMBER", self.device_executor)
        self.assertIn("DeviceUiActionType.COMPOSE_SMS", self.device_executor)
        self.assertIn("requiresOwnerApproval", self.device_skill)
        self.assertIn("parsesSmsComposerCommandAndPreservesMessageCase", self.device_ui_tests)

    def test_browser_webview_and_service_worker_use_dns_pinned_transport(self):
        self.assertIn("pinnedResourceLoader.intercept(request)", self.browser_controller)
        self.assertIn("setServiceWorkerClient(object : ServiceWorkerClient()", self.browser_controller)
        self.assertIn("serviceWorkerWebSettings.allowContentAccess = false", self.browser_controller)
        self.assertIn("serviceWorkerWebSettings.allowFileAccess = false", self.browser_controller)
        self.assertLess(
            self.browser_controller.index("setServiceWorkerClient"),
            self.browser_controller.index("fun attach(")
        )
        self.assertNotIn("return if (allowed) null", self.browser_controller)
        self.assertIn("PinnedDnsSslSocketFactory(", self.browser_pinned_loader)
        self.assertIn("resolveAddresses(host)", self.browser_pinned_loader)
        self.assertIn("instanceFollowRedirects = false", self.browser_pinned_loader)
        self.assertIn("resolveRedirect(current, location)", self.browser_pinned_loader)
        self.assertIn("worker-src 'none'", self.browser_pinned_loader)

    def test_browser_transport_is_read_only_and_does_not_forward_credentials(self):
        self.assertIn('READ_ONLY_METHODS = setOf("GET", "HEAD")', self.browser_pinned_loader)
        self.assertNotIn('"authorization"', self.browser_pinned_loader.lower())
        self.assertNotIn('"cookie"', self.browser_pinned_loader.lower())
        self.assertNotIn('"referer"', self.browser_pinned_loader.lower())
        self.assertNotIn("ACTION_DIAL", self.browser_pinned_loader)
        self.assertIn("blocksHttpsDowngradeLocalRedirectAndCredentialRedirect", self.browser_policy_tests)
        self.assertIn("allowsOnlyReadOnlyHttpMethods", self.browser_policy_tests)

    def test_offline_voice_is_owner_installed_direct_start_is_optional_kws_and_preserves_local_brain(self):
        audio_vm = (ROOT / "app/src/main/java/com/deadshot/ai/ui/DeadshotApp.kt").read_text()
        self.assertIn("asr.downloadModel()", audio_vm)
        self.assertNotIn("asr.installBundledModel()", audio_vm)
        app_container = (ROOT / "app/src/main/java/com/deadshot/ai/di/AppContainer.kt").read_text()
        self.assertNotIn("releaseLocalModelForAudio", app_container)
        voice_factory = (ROOT / "app/src/main/java/com/deadshot/ai/core/audio/DeadshotAudioSessionFactory.kt").read_text()
        wake_model_lookup = voice_factory.index("val wake = installer.installedWakeWordModelOrNull()")
        optional_wake_diagnostic = voice_factory.index(
            "Wake-word pack is not installed; direct Start Listening remains available."
        )
        self.assertLess(wake_model_lookup, optional_wake_diagnostic)
        self.assertNotIn("releaseLocalModelForAudio()", voice_factory)
        self.assertIn("if (wakeProcessor != null)", voice_factory)
        self.assertIn("if (wake == null)", voice_factory)
        self.assertIn("DirectAudioProcessorSession", voice_factory)
        self.assertIn("AudioFrameBus.register", voice_factory)
        self.assertIn("AudioPipelineStage.WAKE_WORD_ENGINE", voice_factory)
        self.assertIn("AudioPipelineStatus.UNAVAILABLE", voice_factory)
        self.assertIn("asr.verifyInstalled()", voice_factory)
        self.assertIn("asr.requireInferenceHeadroom()", voice_factory)

    def test_online_provider_surface_is_exactly_five_gemini_plus_groq(self):
        provider_vm = (ROOT / "app/src/main/java/com/deadshot/ai/ui/DeadshotApp.kt").read_text()
        app_container = (ROOT / "app/src/main/java/com/deadshot/ai/di/AppContainer.kt").read_text()
        self.assertNotIn("openRouter", provider_vm)
        self.assertNotIn("openRouterProvider", app_container)
        self.assertNotIn("OpenRouterModelProvider(", app_container)
        self.assertIn("geminiProviders + listOf(groqProvider, localLlamaProvider)", app_container)

    def test_imported_document_rag_is_local_provider_only_by_default(self):
        self.assertIn(
            "includeDocumentEvidence: Boolean = false",
            self.local_memory_context_compiler,
        )
        self.assertIn(
            "if (includeDocumentEvidence)",
            self.local_memory_context_compiler,
        )
        self.assertEqual(
            4,
            self.master_brain.count(
                "includeLocalContext = provider.isLocal"
            ),
            "Every provider generation lane must pass the actual provider locality.",
        )
        self.assertIn("ProviderMemoryContextPolicy.shouldAttachLocalContext(includeLocalContext)", self.master_brain)
        self.assertIn("if (!ProviderMemoryContextPolicy.shouldAttachLocalContext(includeLocalContext)) return request", self.master_brain)
        self.assertIn("EncryptedRegistryDocumentStore", self.rag_index)
        self.assertIn("LocalBm25Retriever.rank", self.rag_index)
        self.assertIn("contentSha256", self.rag_index)
        self.assertIn("UNTRUSTED OWNER-IMPORTED DOCUMENT EVIDENCE", self.rag_index)

    def test_rag_search_is_partitioned_by_owner_project_and_agent_metadata(self):
        self.assertIn("enum class RagDocumentScope { OWNER, PROJECT, AGENT }", self.rag_index)
        self.assertIn("data class RagDocumentSearchFilter", self.rag_index)
        self.assertIn("val documents = readAll().filter { matchesFilter(it, filter) }", self.rag_index)
        self.assertIn("scopeId == filter.scopeId", self.rag_index)
        self.assertIn("filter.mimeTypes", self.rag_index)
        self.assertIn("filter.sourceNames", self.rag_index)
        self.assertIn("filter.tags", self.rag_index)
        self.assertIn("importer.importDocument(uri, scope, scopeId, tags)", self.rag_import_view_model)
        self.assertIn("RagDocumentScope.PROJECT", self.rag_instrumented_test)
        self.assertIn("RagDocumentScope.AGENT", self.rag_instrumented_test)
        self.assertIn("RagDocumentScope.PROJECT", self.rag_library_card)
        self.assertIn("Project ID", self.rag_library_card)
        self.assertIn("Agent ID", self.rag_library_card)
        self.assertIn("pendingRagScope", self.app)
        self.assertIn("RagDocumentScope.valueOf(pendingRagScope)", self.app)
        self.assertIn("ownerScopeDoesNotAcceptAProjectOrAgentId", self.rag_metadata_filter_test)
        self.assertIn("Default retrieval is owner-private", self.rag_instrumented_test)

    def test_rag_import_uses_the_service_api_and_startup_recovers_scheduler_state(self):
        self.assertIn("importer.importDocument(uri, scope, scopeId, tags)", self.rag_import_view_model)
        self.assertNotIn("importer.import(uri)", self.rag_import_view_model)
        self.assertIn("reconcileMissingScheduledWork()", self.application_bootstrap)
        self.assertIn("reconcileInterruptedRunningExecutions()", self.application_bootstrap)
        self.assertIn("reconcileInterruptedApprovalExecutions()", self.application_bootstrap)
        self.assertIn("syncNetworkStatus(", self.application_bootstrap)
        self.assertIn("connectivityMonitor.state.collect", self.application_bootstrap)
        self.assertIn("suspend fun reconcileMissingScheduledWork()", self.scheduler_source)

    def test_internal_browser_research_inspects_multiple_distinct_https_sources(self):
        self.assertIn("BrowserResearchSourceExtractor.extract(", self.browser_automation_skill)
        self.assertIn("MAX_RESEARCH_SOURCES = 3", self.browser_automation_skill)
        self.assertIn("browser.openAndInspect(source.url)", self.browser_automation_skill)
        self.assertIn("distinct public HTTPS hosts", self.browser_automation_skill)
        self.assertIn("publication/update date separately", self.browser_automation_skill)
        self.assertIn("BrowserUrlPolicy.isAllowedHttpsUrl(normalized)", self.browser_research_extractor)
        self.assertIn("seenHosts.add(source.host)", self.browser_research_extractor)

    def test_scheduler_recovery_preserves_active_work_and_ignores_terminal_history(self):
        self.assertIn("OwnerScheduleWorkPolicy.hasActiveWork", self.scheduler_source)
        self.assertIn("enqueue(current, keepExisting = true)", self.scheduler_source)
        self.assertIn("ExistingWorkPolicy.KEEP", self.scheduler_source)
        self.assertIn("ExistingPeriodicWorkPolicy.KEEP", self.scheduler_source)
        self.assertIn("WorkInfo.State.ENQUEUED", self.schedule_work_policy)
        self.assertIn("WorkInfo.State.RUNNING", self.schedule_work_policy)
        self.assertIn("WorkInfo.State.BLOCKED", self.schedule_work_policy)

    def test_agent_mcp_execution_cannot_bypass_marketplace_lifecycle(self):
        self.assertIn("pluginMarketplaceManager: PluginMarketplaceManager? = null", self.mcp_gateway_skill)
        self.assertIn("installedPluginForTool(serverId, toolName)", self.mcp_gateway_skill)
        self.assertIn("marketplace.requiresOwnerApproval(plugin.manifest.id, toolName)", self.mcp_gateway_skill)
        self.assertIn("marketplace.invoke(", self.mcp_gateway_skill)
        self.assertIn("pluginMarketplaceManager = pluginMarketplaceManager", self.app_container)
        self.assertIn("fun installedPluginForTool(serverId: String, toolId: String)", self.plugin_marketplace_source)
        self.assertIn("current.state == PluginLifecycleState.ENABLED", self.plugin_marketplace_source)
        self.assertIn("runtime.requiresOwnerApproval(current.manifest, toolId)", self.plugin_marketplace_source)

    def test_native_github_plugin_uses_vault_backed_rest_client_and_marketplace_approval_gates(self):
        self.assertIn("enum class PluginTransport { REMOTE_MCP, NATIVE_GITHUB, NATIVE_YOUTUBE, NATIVE_GOOGLE_DRIVE, NATIVE_OPENAPI }", self.plugin_marketplace_source)
        self.assertIn("CompositePluginCatalogSource(", self.plugin_marketplace_source)
        self.assertIn("CompositePluginRuntimeAdapter(", self.plugin_marketplace_source)
        self.assertIn("GitHubNativePluginCatalogSource()", self.app_container)
        self.assertIn("GitHubNativePluginRuntimeAdapter(githubRestClient)", self.app_container)
        self.assertIn("NativeYouTubePluginCatalogSource()", self.app_container)
        self.assertIn("NativeYouTubePluginRuntimeAdapter(", self.app_container)
        self.assertIn("PluginTransport.NATIVE_YOUTUBE to NativeYouTubePluginRuntimeAdapter(", self.app_container)
        self.assertIn("NativeGoogleDrivePluginCatalogSource()", self.app_container)
        self.assertIn("PluginTransport.NATIVE_GOOGLE_DRIVE to NativeGoogleDrivePluginRuntimeAdapter(", self.app_container)
        self.assertIn("class NativeGoogleDrivePluginRuntimeAdapter", self.native_google_drive_plugin)
        self.assertIn("NativeGoogleDrivePluginDefinition.READ_PERMISSION", self.native_google_drive_plugin)
        self.assertIn("GoogleDriveApiClient.READ_SCOPE_PERMISSION", self.native_google_drive_plugin)
        self.assertIn("drive.search_files", self.native_google_drive_plugin)
        self.assertIn("drive.read_text_file", self.native_google_drive_plugin)
        self.assertIn("manifestRejectsPermissionWideningHostSpoofAndUnknownTools", self.native_google_drive_test)
        self.assertIn("class NativeYouTubePluginRuntimeAdapter", self.native_youtube_plugin)
        self.assertIn("youtube.account.read", self.native_youtube_plugin)
        self.assertIn("youtube.analytics.read", self.native_youtube_plugin)
        self.assertIn("NativeYouTubePluginDefinition.mutationTools", self.native_youtube_plugin)
        self.assertIn("marketplaceSeparatesBasicReadAndAnalyticsConsentScopes", self.native_youtube_test)
        self.assertIn("CompositePluginCatalogSource(", self.app_container)
        self.assertIn("PluginTransport.NATIVE_GITHUB to GitHubNativePluginRuntimeAdapter", self.app_container)
        self.assertIn('const val API_HOST = "api.github.com"', self.native_github_plugin)
        self.assertIn('const val PLUGIN_ID = "native.github"', self.native_github_plugin)
        self.assertIn("private val client: GitHubRestClient", self.native_github_plugin)
        self.assertIn("val identity = client.verifyIdentity()", self.native_github_plugin)
        self.assertIn("GitHubNativePluginDefinition.writeTools", self.native_github_plugin)
        self.assertIn("github.private_repositories", self.native_github_plugin)
        self.assertIn("PluginTransport", self.mcp_gateway_skill)
        self.assertIn("acceptsNativeMarketplaceTransport", self.mcp_gateway_skill)
        self.assertIn("transport == PluginTransport.NATIVE_GITHUB", self.mcp_gateway_skill)
        self.assertIn("transport == PluginTransport.NATIVE_YOUTUBE", self.mcp_gateway_skill)
        self.assertIn("transport == PluginTransport.NATIVE_GOOGLE_DRIVE", self.mcp_gateway_skill)
        self.assertNotIn("transport != PluginTransport.REMOTE_MCP", self.mcp_gateway_skill)
        self.assertIn("installedPluginForTool(serverId, toolName)", self.mcp_gateway_skill)
        self.assertIn("pluginMarketplaceManager?.availableTools()", self.mcp_gateway_skill)
        self.assertIn("github.write", self.plugin_marketplace_card)
        self.assertIn("Connect GitHub", self.app)
        self.assertIn("BuildConfig.GITHUB_OAUTH_CLIENT_ID", self.app)
        self.assertNotIn("GitHub fine-grained personal access token", self.app)
        self.assertNotIn("MCP HTTPS endpoint", self.app)
        self.assertIn("writeToolsCannotBeDeclaredWithoutAnExplicitWritePermission", self.native_github_test)
        self.assertIn("ownerApproved = false", self.native_github_marketplace_test)
        self.assertIn("PluginTransport.NATIVE_GITHUB to runtime", self.native_github_marketplace_test)

    def test_plugin_tool_execution_is_gated_by_enabled_manifest_and_owner_scopes(self):
        self.assertIn("suspend fun invoke(", self.plugin_marketplace_source)
        self.assertIn("current.state == PluginLifecycleState.ENABLED", self.plugin_marketplace_source)
        self.assertIn("toolId in current.manifest.toolIds", self.plugin_marketplace_source)
        self.assertIn("current.approvedPermissionIds.containsAll(current.manifest.requiredPermissionIds)", self.plugin_marketplace_source)
        self.assertIn("val personalDataPermission = when (current.manifest.transport)", self.plugin_marketplace_source)
        self.assertIn('PluginTransport.REMOTE_MCP -> "mcp.personal_data"', self.plugin_marketplace_source)
        self.assertIn('PluginTransport.NATIVE_GITHUB -> "github.private_repositories"', self.plugin_marketplace_source)
        self.assertIn('PluginTransport.NATIVE_YOUTUBE -> "youtube.account.read"', self.plugin_marketplace_source)
        self.assertIn('PluginTransport.NATIVE_GOOGLE_DRIVE -> "google.drive.read"', self.plugin_marketplace_source)
        self.assertIn("DataSensitivity.CONFIDENTIAL", self.plugin_marketplace_source)
        self.assertIn("manager.callTool(", self.plugin_marketplace_source)
        self.assertIn("McpRuntimeMemoryBudget.requireCharacters", self.plugin_marketplace_source)

    def test_boardroom_and_agent_set_are_backend_only_not_contextual_screens(self):
        enum_start = self.app.index("private enum class ContextualSurface")
        enum_end = self.app.index("/**", enum_start)
        surfaces = self.app[enum_start:enum_end]
        self.assertNotIn("BOARD_ROOM", surfaces)
        self.assertNotIn("PERSONAL_AGENTS", surfaces)
        self.assertNotIn("BROWSER", surfaces)
        self.assertNotIn("ContextualSurface.BOARD_ROOM", self.app)
        self.assertNotIn("ContextualSurface.PERSONAL_AGENTS", self.app)
        self.assertNotIn("ContextualSurface.BROWSER", self.app)
        self.assertIn("class BrowserAutomationSkill", self.browser_automation_skill)
        self.assertIn("SEARCH_AND_INSPECT", self.browser_automation_skill)
        self.assertIn("UNTRUSTED DATA", self.browser_automation_skill)
        ui_dir = ROOT / "app/src/main/java/com/deadshot/ai/ui"
        for forbidden_screen in (
            "BoardRoomPanel.kt",
            "PersonalAgentCenterScreen.kt",
            "PersonalAgentScreens.kt",
            "BrowserScreen.kt",
            "BrowserPanel.kt",
            "BrowserWorkspace.kt",
        ):
            self.assertFalse(
                (ui_dir / forbidden_screen).exists(),
                "Backend-only Boardroom/Agent functionality must not ship dedicated UI source: "
                + forbidden_screen,
            )
        self.assertIn("ownerAssistantCommandRouter?.handle(", self.app)

if __name__ == "__main__":
    unittest.main()
