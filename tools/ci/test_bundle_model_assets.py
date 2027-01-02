import unittest
from bundle_model_assets import build_manifest

class ModelManifestTest(unittest.TestCase):
    def test_no_model_assets_are_bundled(self):
        manifest = build_manifest()
        self.assertFalse(manifest["assets_are_bundled"])
        self.assertEqual(0, manifest["total_size_bytes"])
        self.assertNotIn("vision_projector", manifest)

    def test_model_revisions_hashes_and_limits_are_pinned(self):
        manifest = build_manifest()
        model = manifest["models"][0]
        self.assertEqual(64, len(model["sha256"]))
        self.assertEqual(40, len(model["source_revision"]))
        self.assertLessEqual(model["minimum_size_bytes"], model["maximum_size_bytes"])
        self.assertEqual("qwen25", model["id"])
        self.assertEqual("Qwen/Qwen2.5-1.5B-Instruct-GGUF", model["source_repository"])
        self.assertEqual("qwen2.5-1.5b-instruct-q5_k_m.gguf", model["file"])
        self.assertEqual(1_285_494_304, model["exact_size_bytes"])
        self.assertEqual(32768, model["native_context_from_model_card"])
        self.assertNotIn("app_context_profiles", model)
        self.assertEqual("largest_ram_admitted", model["app_context_profile"])
        self.assertEqual("MMAP_RESIDENT_WORKING_SET_PLUS_PAGE_CACHE_HEADROOM", model["memory_accounting"])
        self.assertEqual("b46661073c18e5b56a41fa320975f866a00def1ff08feef4718e013258896f8c", model["sha256"])

if __name__ == "__main__":
    unittest.main()
