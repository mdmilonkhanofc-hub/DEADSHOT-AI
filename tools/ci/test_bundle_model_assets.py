import unittest
from bundle_model_assets import build_manifest

class ModelManifestTest(unittest.TestCase):
    def test_no_model_assets_are_bundled(self):
        manifest = build_manifest()
        self.assertFalse(manifest["assets_are_bundled"])
        self.assertEqual(0, manifest["total_size_bytes"])
        self.assertFalse(manifest["vision_projector"]["bundled_in_apk"])

    def test_model_revisions_hashes_and_limits_are_pinned(self):
        manifest = build_manifest()
        model = manifest["models"][0]
        vision = manifest["vision_projector"]
        self.assertEqual(64, len(model["sha256"]))
        self.assertEqual(64, len(vision["sha256"]))
        self.assertEqual(40, len(model["source_revision"]))
        self.assertEqual(40, len(vision["source_revision"]))
        self.assertLessEqual(model["minimum_size_bytes"], model["maximum_size_bytes"])
        self.assertLessEqual(vision["minimum_size_bytes"], vision["maximum_size_bytes"])

if __name__ == "__main__":
    unittest.main()
