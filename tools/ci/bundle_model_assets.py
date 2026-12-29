#!/usr/bin/env python3
"""Write pinned local-model metadata only; no GGUF weights are embedded in the APK."""
from __future__ import annotations
import argparse, json, shutil
from pathlib import Path

QWEN_REPO = "gguf/Qwen3.5-2B-GGUF"
QWEN_REVISION = "19bb3a8fe3d2976d563e3c61e69c75e61806f2bc"
QWEN_FILE = "qwen3.5-2b-Q4_K_M.gguf"
QWEN_URL = "https://huggingface.co/" + QWEN_REPO + "/resolve/" + QWEN_REVISION + "/" + QWEN_FILE
QWEN_SHA256 = "9a3d0aa6c920f096441139b6a254542da855223fdad06855ea00c6c087fd713d"
VISION_REPOSITORY = "wsjwong/Qwen3.5-2B-mmproj-Q8_0-GGUF"
VISION_REVISION = "dc8eebd31d8ca65eacc57fd94f1e9828fa7946b8"
VISION_FILE = "mmproj-Qwen3.5-2B-Q8_0.gguf"
VISION_URL = "https://huggingface.co/" + VISION_REPOSITORY + "/resolve/" + VISION_REVISION + "/" + VISION_FILE
VISION_SHA256 = "3dc9c77a3323342e6a08b85cf715bf8d8d20704fb50723ba2458487703cb9c24"

def build_manifest() -> dict:
    return {
        "schema_version": 4,
        "assets_are_bundled": False,
        "total_size_bytes": 0,
        "models": [{
            "id": "qwen35", "name": "Qwen3.5-2B Q4_K_M", "role": "master_brain",
            "license": "Apache-2.0", "file": QWEN_FILE, "download_url": QWEN_URL,
            "source_repository": QWEN_REPO, "source_revision": QWEN_REVISION,
            "sha256": QWEN_SHA256, "minimum_size_bytes": 1_000 * 1024 * 1024,
            "maximum_size_bytes": 1_500 * 1024 * 1024,
            "native_context_from_model_card": 262144, "app_context_profile": 2048,
            "runtime_status": "OWNER_DOWNLOAD_REQUIRED_DEVICE_BENCHMARK_REQUIRED"
        }],
        "vision_projector": {
            "id": "qwen35_vision_projector", "file": VISION_FILE, "download_url": VISION_URL,
            "source_repository": VISION_REPOSITORY, "source_revision": VISION_REVISION,
            "bundled_in_apk": False, "sha256": VISION_SHA256,
            "minimum_size_bytes": 300 * 1024 * 1024, "maximum_size_bytes": 400 * 1024 * 1024,
            "role": "optional_local_qwen_vision_component",
            "runtime_status": "SEPARATE_OWNER_DOWNLOAD_OPTIONAL"
        },
        "notice": "No model weights or vision projector are bundled. Qwen text and optional Q8_0 projector are separate owner-triggered, range-resumable SHA-256 verified downloads to app-private storage."
    }

def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--app-module", required=True, type=Path)
    args = parser.parse_args()
    app = args.app_module.resolve()
    if not (app / "build.gradle.kts").is_file():
        raise SystemExit("Android app module not found: " + str(app))
    root = app / "src/main/assets/models"
    if root.exists():
        shutil.rmtree(root)
    root.mkdir(parents=True, exist_ok=True)
    target = root / "asset-manifest.json"
    target.write_text(json.dumps(build_manifest(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    check = json.loads(target.read_text(encoding="utf-8"))
    if check["assets_are_bundled"] or check["vision_projector"]["bundled_in_apk"]:
        raise SystemExit("Refusing to bundle Qwen GGUF model weights.")
    print("Wrote on-demand Qwen model metadata only; no GGUF weights were bundled.")

if __name__ == "__main__":
    main()
