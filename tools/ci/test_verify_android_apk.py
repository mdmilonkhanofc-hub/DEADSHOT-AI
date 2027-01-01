import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from verify_android_apk import ApkValidationError, validate_apk_entries


class VerifyAndroidApkTest(unittest.TestCase):
    def valid_entries(self):
        return [
            "AndroidManifest.xml",
            "classes.dex",
            "lib/arm64-v8a/libdeadshot.so",
        ]

    def test_accepts_arm64_only_android_apk(self):
        validate_apk_entries(self.valid_entries(), "arm64-v8a")

    def test_rejects_x86_64_in_phone_apk(self):
        entries = self.valid_entries() + ["lib/x86_64/libdeadshot.so"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_non_native_payload_under_secondary_abi(self):
        entries = self.valid_entries() + ["lib/x86_64/model.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_non_so_payload_under_expected_abi_directory(self):
        entries = self.valid_entries() + ["lib/arm64-v8a/metadata.json"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_desktop_runtime_binary(self):
        entries = self.valid_entries() + ["assets/native/libhelper.dll"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_desktop_resource_directory(self):
        entries = self.valid_entries() + ["assets/sherpa/windows/x64/model.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_desktop_app_bundle_payload(self):
        entries = self.valid_entries() + ["assets/NativeRunner.app/Contents/Info.plist"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_linux_runtime_resources(self):
        entries = self.valid_entries() + ["assets/sherpa/linux-x64/model.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_non_android_architecture_resource_outside_lib_directory(self):
        entries = self.valid_entries() + ["assets/native/x86_64/runtime.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_native_library_outside_abi_directory(self):
        entries = self.valid_entries() + ["assets/libhelper.so"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_duplicate_zip_entry_names(self):
        entries = self.valid_entries() + ["classes.dex"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_unsafe_archive_paths(self):
        entries = self.valid_entries() + [r"assets\private\key.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_backslash_archive_paths(self):
        entries = self.valid_entries() + ["assets\\private\\key.dat"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_rejects_nested_native_library_paths(self):
        entries = self.valid_entries() + ["lib/arm64-v8a/nested/libunexpected.so"]
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(entries, "arm64-v8a")

    def test_requires_android_manifest_and_dex(self):
        with self.assertRaises(ApkValidationError):
            validate_apk_entries(["lib/arm64-v8a/libdeadshot.so"], "arm64-v8a")


if __name__ == "__main__":
    unittest.main()
