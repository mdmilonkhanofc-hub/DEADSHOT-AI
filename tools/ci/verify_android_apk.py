#!/usr/bin/env python3
"""Validate that a delivered DEADSHOT Android APK contains only its intended ABI."""

from __future__ import annotations

import argparse
import sys
import zipfile
from pathlib import Path
from typing import Iterable

DESKTOP_RUNTIME_SUFFIXES = {
    ".dll", ".dylib", ".exe", ".msi", ".bat", ".cmd", ".ps1", ".app", ".framework", ".desktop"
}
SUPPORTED_ABIS = {"arm64-v8a", "x86_64"}


class ApkValidationError(ValueError):
    """Raised when an APK violates the Android packaging contract."""


def validate_apk_entries(entries: Iterable[str], expected_abi: str) -> None:
    if expected_abi not in SUPPORTED_ABIS:
        raise ApkValidationError(f"Unsupported expected ABI: {expected_abi}")

    raw_names = [name for name in entries if name]
    counts: dict[str, int] = {}
    for name in raw_names:
        counts[name] = counts.get(name, 0) + 1
    duplicates = sorted(name for name, count in counts.items() if count > 1)
    if duplicates:
        sample = ", ".join(duplicates[:8])
        raise ApkValidationError(f"APK contains duplicate ZIP entry names: {sample}")

    names = [name for name in raw_names if not name.endswith("/")]
    for name in names:
        if (
            name.startswith("/")
            or "\\" in name
            or "\x00" in name
            or any(part in {".", ".."} for part in name.split("/"))
        ):
            raise ApkValidationError(f"APK contains an unsafe archive path: {name}")

    name_set = set(names)
    if "AndroidManifest.xml" not in name_set:
        raise ApkValidationError("APK is missing AndroidManifest.xml.")
    if not any(Path(name).name.startswith("classes") and name.endswith(".dex") for name in names):
        raise ApkValidationError("APK is missing DEX bytecode.")

    native_entries = [name for name in names if name.lower().endswith(".so")]
    if not native_entries:
        raise ApkValidationError("APK contains no packaged Android native libraries.")

    # Every packaged native library must live at exactly lib/<abi>/<name>.so.
    # Looking only at lib/ entries misses payloads placed in assets/ or nested directories.
    for name in native_entries:
        parts = name.split("/")
        if len(parts) != 3 or parts[0] != "lib" or not parts[2]:
            raise ApkValidationError(f"Native library is outside Android lib/<abi>/: {name}")

    # Inspect the entire lib/ tree, not only .so entries. A stray resource or
    # auxiliary payload under another ABI must not bypass the phone-APK contract.
    library_tree_entries = [name for name in names if name.startswith("lib/")]
    abi_paths: set[str] = set()
    for name in library_tree_entries:
        parts = name.split("/")
        if len(parts) != 3 or parts[0] != "lib" or not parts[2]:
            raise ApkValidationError(f"Library payload is outside the Android lib/<abi>/ path: {name}")
        abi_paths.add(parts[1])
        if not name.lower().endswith(".so"):
            raise ApkValidationError(f"Unexpected non-library payload under Android lib/: {name}")

    if abi_paths != {expected_abi}:
        raise ApkValidationError(
            f"Expected only ABI {expected_abi}; APK contains ABI directories: {sorted(abi_paths)}"
        )

    desktop_payloads = [
        name for name in names
        if Path(name).suffix.lower() in DESKTOP_RUNTIME_SUFFIXES
        or any(part.lower().endswith((".app", ".framework")) for part in name.split("/"))
    ]
    desktop_path_markers = {
        "darwin", "macos", "macosx", "osx", "windows", "win32", "win64",
        "linux", "linux-x86", "linux-x86_64", "linux-aarch64", "linux-arm64",
        "linux-amd64", "linux-x64"
    }
    desktop_resource_paths = [
        name for name in names
        if desktop_path_markers.intersection(part.lower() for part in name.split("/"))
    ]
    non_android_architecture_markers = {"x86", "x86_64", "armeabi-v7a", "mips", "mips64"}
    non_android_architecture_paths = [
        name for name in names
        if non_android_architecture_markers.intersection(part.lower() for part in name.split("/"))
        and not name.startswith("lib/")
    ]
    if desktop_payloads or desktop_resource_paths or non_android_architecture_paths:
        sample = ", ".join((desktop_payloads + desktop_resource_paths + non_android_architecture_paths)[:8])
        raise ApkValidationError(f"Desktop-only runtime/resource payload(s) found in APK: {sample}")
    non_android_abis = {"x86", "x86_64", "armeabi-v7a", "mips", "mips64"}
    for name in names:
        parts = name.split("/")
        if expected_abi == "arm64-v8a" and parts[0] == "lib" and len(parts) > 1:
            if parts[1] in non_android_abis:
                raise ApkValidationError(f"Non-phone ABI payload found in ARM64 APK: {name}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--expected-abi", required=True, choices=sorted(SUPPORTED_ABIS))
    args = parser.parse_args()

    if not args.apk.is_file():
        parser.error(f"APK does not exist: {args.apk}")

    try:
        with zipfile.ZipFile(args.apk) as archive:
            validate_apk_entries(archive.namelist(), args.expected_abi)
    except (OSError, zipfile.BadZipFile, ApkValidationError) as error:
        print(f"APK validation failed: {error}", file=sys.stderr)
        return 1

    print(f"APK validation passed: only {args.expected_abi} native libraries; no desktop runtime payloads.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
