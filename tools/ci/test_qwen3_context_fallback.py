#!/usr/bin/env python3
"""Guard the active Qwen2.5 mobile runtime's RAM-adaptive context contract.

The main application no longer uses the older Qwen3 runtime or its fixed 4K/3K/2K
retry loop. LocalLlamaRuntime selects a context from live Android RAM pressure,
reserves memory for skills/audio/UI, and passes the selected value into JNI.
"""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app" / "src" / "main"


class LocalModelContextAdmissionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.budget = (APP / "java/com/deadshot/ai/core/providers/LocalModelMemoryBudget.kt").read_text(encoding="utf-8")
        cls.runtime = (APP / "java/com/deadshot/ai/core/providers/LocalLlamaRuntime.kt").read_text(encoding="utf-8")
        cls.native = (APP / "cpp/ai_chat.cpp").read_text(encoding="utf-8")

    def test_context_profiles_are_ordered_from_largest_to_safe_fallback(self):
        self.assertIn("intArrayOf(32_768, 16_384, 8_192, 4_096, 2_048)", self.budget)
        self.assertIn("fun largestAdmissibleContextTokens(", self.budget)
        self.assertIn("availableRamBytes >= requiredRamBytesWithRuntimePressure(", self.budget)
        self.assertIn("SKILL_RUNTIME_RESERVE_BYTES = 384L * MIB", self.budget)
        self.assertIn("AUDIO_WORKER_RESERVE_BYTES = 24L * MIB", self.budget)

    def test_runtime_selects_and_passes_the_admitted_context_to_native(self):
        self.assertIn("LocalModelMemoryBudget.largestAdmissibleContextTokens(", self.runtime)
        self.assertIn("selectedContextTokens == 0", self.runtime)
        self.assertIn("contextLengthOverride = if (isPinnedQwen) selectedContextTokens else 0", self.runtime)
        self.assertIn("engine.loadModel(", self.runtime)

    def test_native_model_metadata_override_is_checked_before_context_use(self):
        self.assertIn("context_length_override != 2048", self.native)
        self.assertIn("context_length_override != 32768", self.native)
        self.assertIn("trained_context_size != context_length_override", self.native)
        self.assertIn("g_context_size = context_length_override > 0", self.native)
        self.assertIn("llama_init_from_model(g_model, ctx_params)", self.native)

    def test_all_decode_and_generation_limits_use_the_active_context(self):
        self.assertGreaterEqual(self.native.count("g_context_size - OVERFLOW_HEADROOM"), 5)
        stale = [
            line.strip() for line in self.native.splitlines()
            if "DEFAULT_CONTEXT_SIZE - OVERFLOW_HEADROOM" in line
        ]
        self.assertEqual([], stale)

    def test_unload_clears_context_state_and_native_resources(self):
        unload_start = self.native.index("Java_com_arm_aichat_internal_InferenceEngineImpl_unload")
        shutdown_start = self.native.index("Java_com_arm_aichat_internal_InferenceEngineImpl_shutdown", unload_start)
        unload = self.native[unload_start:shutdown_start]
        self.assertIn("llama_free(g_context)", unload)
        self.assertIn("llama_model_free(g_model)", unload)
        self.assertIn("g_context_size = 0", unload)


if __name__ == "__main__":
    unittest.main(verbosity=2)
