import hashlib
import io
import json
import tarfile
import tempfile
import types
import unittest
from pathlib import Path
from unittest.mock import patch

import generate_deadshot_keywords as generator

from generate_deadshot_keywords import build_keyword_line, validate_keyword_file


class DeadshotKeywordGenerationTests(unittest.TestCase):
    def setUp(self):
        self.vocabulary = {"▁", "▁DE", "AD", "SH", "OT", "FORE", "VER"}

    def test_builds_bpe_phrase_without_non_bpe_suffix(self):
        value = build_keyword_line(["▁DE", "AD", "SH", "OT"], self.vocabulary)
        self.assertEqual("▁DE AD SH OT\n", value)
        self.assertTrue(validate_keyword_file(value, self.vocabulary))

    def test_rejects_piece_not_in_model_vocabulary(self):
        with self.assertRaisesRegex(ValueError, "absent from tokens.txt"):
            build_keyword_line(["▁DE", "AD", "MISSING"], self.vocabulary)

    def test_rejects_phrase_without_word_boundary(self):
        with self.assertRaisesRegex(ValueError, "word-boundary"):
            build_keyword_line(["DE", "AD"], self.vocabulary)

    def test_validator_rejects_multiple_keyword_entries(self):
        self.assertFalse(
            validate_keyword_file(
                "▁DE AD SH OT\nFORE VER\n",
                self.vocabulary,
            )
        )

    def _create_pinned_test_archive(self, archive_path):
        contents = {
            "sherpa/bpe.model": b"fake sentencepiece model",
            "sherpa/tokens.txt": "▁DE 0\\nAD 1\\nSH 2\\nOT 3\\n".encode("utf-8"),
        }
        for index, name in enumerate(generator.KWS_RUNTIME_FILES):
            if name == "tokens.txt":
                continue
            contents["sherpa/" + name] = (f"fake onnx payload {index}").encode("utf-8")
        with tarfile.open(archive_path, mode="w:bz2") as archive:
            for name, payload in contents.items():
                entry = tarfile.TarInfo(name)
                entry.size = len(payload)
                archive.addfile(entry, io.BytesIO(payload))

    def test_extracts_only_pinned_runtime_files_and_records_hashes(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            archive_path = root / "kws.tar.bz2"
            destination = root / "runtime"
            self._create_pinned_test_archive(archive_path)

            manifest = generator.extract_kws_runtime_files(archive_path, destination)

            self.assertEqual(generator.KWS_RUNTIME_FILES, [item["file"] for item in manifest])
            for item in manifest:
                payload = (destination / item["file"]).read_bytes()
                self.assertEqual(item["size_bytes"], len(payload))
                self.assertEqual(item["sha256"], hashlib.sha256(payload).hexdigest())

    def test_generate_publishes_keyword_and_complete_wake_word_bundle(self):
        class FakeSentencePieceProcessor:
            def __init__(self, model_file):
                self.model_file = model_file

            def encode(self, phrase, out_type=str):
                self.assertions = (phrase, out_type)
                return ["▁DE", "AD", "SH", "OT"]

        fake_sentencepiece = types.SimpleNamespace(
            SentencePieceProcessor=FakeSentencePieceProcessor,
            __version__="test",
        )

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            app_module = root / "app"
            app_module.mkdir()
            (app_module / "build.gradle.kts").write_text("plugins {}\\n", encoding="utf-8")

            def fake_download(destination):
                self._create_pinned_test_archive(destination)

            with patch.dict("sys.modules", {"sentencepiece": fake_sentencepiece}), \\
                 patch.object(generator, "download_pinned_archive", side_effect=fake_download):
                result = generator.generate(app_module)

            audio_assets = app_module / "src/main/assets/audio"
            wake_dir = audio_assets / "models/wake-word/deadshot-en"
            wake_manifest_path = wake_dir / "model-manifest.json"
            wake_manifest = json.loads(wake_manifest_path.read_text(encoding="utf-8"))

            self.assertEqual("▁DE AD SH OT\\n", (audio_assets / "deadshot-keywords.txt").read_text(encoding="utf-8"))
            self.assertEqual("deadshot-en-zipformer2", wake_manifest["model_id"])
            self.assertEqual(generator.ARCHIVE_SHA256, wake_manifest["archive_sha256"])
            self.assertEqual(set(generator.KWS_RUNTIME_FILES), {item["file"] for item in wake_manifest["files"]})
            self.assertEqual(str(wake_manifest_path), result["wake_word_manifest_file"])
            self.assertEqual(len(generator.KWS_RUNTIME_FILES), result["wake_word_files"])
            for item in wake_manifest["files"]:
                target = wake_dir / item["file"]
                self.assertTrue(target.is_file())
                payload = target.read_bytes()
                self.assertEqual(item["size_bytes"], len(payload))
                self.assertEqual(item["sha256"], hashlib.sha256(payload).hexdigest())

    def test_download_retries_only_transient_network_errors(self):
        destination = Path("deadshot-test-archive.tar.bz2")
        outcomes = [
            RuntimeError("Could not download pinned KWS archive: connection refused"),
            RuntimeError("Could not download pinned KWS archive: timed out"),
            None,
        ]
        calls = []

        def fake_download(path):
            calls.append(path)
            outcome = outcomes.pop(0)
            if outcome is not None:
                raise outcome

        with patch.object(generator, "_download_pinned_archive_once", side_effect=fake_download), \
             patch.object(generator.time, "sleep") as sleep:
            generator.download_pinned_archive(destination)

        self.assertEqual(3, len(calls))
        self.assertEqual([5, 10], [call.args[0] for call in sleep.call_args_list])

    def test_download_does_not_retry_integrity_mismatch(self):
        destination = Path("deadshot-test-archive.tar.bz2")
        with patch.object(
            generator,
            "_download_pinned_archive_once",
            side_effect=RuntimeError("KWS archive integrity check failed: sha256 mismatch"),
        ) as download, patch.object(generator.time, "sleep") as sleep:
            with self.assertRaisesRegex(RuntimeError, "integrity check failed"):
                generator.download_pinned_archive(destination)
        download.assert_called_once()
        sleep.assert_not_called()

    def test_validator_rejects_plain_text_and_at_suffix(self):
        self.assertFalse(validate_keyword_file("DEADSHOT\n", self.vocabulary))
        self.assertFalse(
            validate_keyword_file("▁DE AD SH OT @DEADSHOT\n", self.vocabulary)
        )


if __name__ == "__main__":
    unittest.main()
