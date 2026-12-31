from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/java/com/deadshot/ai/ui/DeadshotApp.kt"
PROVIDER_CONFIG = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/UnifiedProviderConfiguration.kt"
GEMINI_CATALOG = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GeminiModelCatalog.kt"
GROQ_POLICY = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GroqFreeTierModelPolicy.kt"
GEMINI_PROVIDER = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GeminiModelProvider.kt"
GROQ_PROVIDER = ROOT / "app/src/main/java/com/deadshot/ai/core/providers/GroqModelProvider.kt"


class FrontendArchitectureContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = APP.read_text(encoding="utf-8")
        cls.provider_config = PROVIDER_CONFIG.read_text(encoding="utf-8")
        cls.gemini_catalog = GEMINI_CATALOG.read_text(encoding="utf-8")
        cls.groq_policy = GROQ_POLICY.read_text(encoding="utf-8")
        cls.gemini_provider = GEMINI_PROVIDER.read_text(encoding="utf-8")
        cls.groq_provider = GROQ_PROVIDER.read_text(encoding="utf-8")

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

    def test_only_chat_history_settings_are_permanent_primary_destinations(self):
        self.assertIn("Destination.CHAT to Icons.Default.Chat", self.app)
        self.assertIn("Destination.HISTORY to Icons.Default.History", self.app)
        self.assertIn("Destination.SETTINGS to Icons.Default.Settings", self.app)
        self.assertNotIn('"WORKSPACES"', self.app)

    def test_contextual_surface_opens_are_owner_requested_from_chat(self):
        self.assertIn("ContextualSurfaceCommandParser.parse(input)", self.app)
        self.assertIn("contextualSurfaceChannel.trySend(requestedSurface.name)", self.app)
        self.assertIn("contextualSurfaceRequests.collect", self.app)

    def test_system_dashboard_reads_real_device_resources_without_identity_ids(self):
        self.assertIn("DeviceProfileReader.read(context)", self.app)
        self.assertIn('testTag("device-diagnostics-card")', self.app)
        self.assertIn('"Available RAM"', self.app)
        self.assertIn('"Available internal storage"', self.app)
        self.assertNotIn("getImei(", self.app)
        self.assertNotIn("ANDROID_ID", self.app)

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


if __name__ == "__main__":
    unittest.main()
