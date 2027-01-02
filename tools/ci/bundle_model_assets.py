#!/usr/bin/env python3
"""Write pinned local-model metadata only; no GGUF weights are embedded in the APK."""
from __future__ import annotations
import argparse, json, shutil
from pathlib import Path

QWEN_REPO = "Qwen/Qwen2.5-1.5B-Instruct-GGUF"
QWEN_REVISION = "91cad51170dc346986eccefdc2dd33a9da36ead9"
QWEN_FILE = "qwen2.5-1.5b-instruct-q5_k_m.gguf"
QWEN_URL = "https://huggingface.co/" + QWEN_REPO + "/resolve/" + QWEN_REVISION + "/" + QWEN_FILE
QWEN_SHA256 = "b46661073c18e5b56a41fa320975f866a00def1ff08feef4718e013258896f8c"

def build_manifest() -> dict:
    return {
        "schema_version": 4,
        "assets_are_bundled": False,
        "total_size_bytes": 0,
        "models": [{
            "id": "qwen25", "name": "Qwen2.5-1.5B-Instruct Q5_K_M", "role": "master_brain",
            "license": "Apache-2.0", "file": QWEN_FILE, "download_url": QWEN_URL,
            "source_repository": QWEN_REPO, "source_revision": QWEN_REVISION,
            "sha256": QWEN_SHA256, "exact_size_bytes": 1_285_494_304,
            "minimum_size_bytes": 1_000 * 1024 * 1024,
            "maximum_size_bytes": 1_500 * 1024 * 1024,
            "native_context_from_model_card": 32768,
            "app_context_profile": "largest_ram_admitted",
            "memory_accounting": "MMAP_RESIDENT_WORKING_SET_PLUS_PAGE_CACHE_HEADROOM",
            "runtime_status": "OWNER_DOWNLOAD_REQUIRED_DEVICE_BENCHMARK_REQUIRED"
        }],
        "notice": "No model weights are bundled. The local Qwen runtime is text-only; image understanding uses separate, explicitly approved lightweight OCR or online providers."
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
    if check["assets_are_bundled"] or check["total_size_bytes"] != 0:
        raise SystemExit("Refusing to bundle Qwen GGUF model weights.")
    print("Wrote on-demand Qwen model metadata only; no GGUF weights were bundled.")

if __name__ == "__main__":
    main()
