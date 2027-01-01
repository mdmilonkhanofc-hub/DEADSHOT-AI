#!/usr/bin/env python3
"""Validate that a delivered DEADSHOT Android APK contains only its intended ABI."""

from __future__ import annotations

import argparse
import sys
import zipfile
from pathlib import Path
from typing import Iterable

DESKTOP_RUNTIME_SUFFIXES = {
    ".dll", ".dylib", ".exe", ".msi", ".bat", ".cmd", ".ps1"
}
SUPPORTED_ABIS = {"arm64-v8a", "x86_64"}


class ApkValidationError(ValueError):
    """Raised when an APK violates the Android packaging contract."""


def validate_apk_entries(entries: Iterable[str], expected_abi: str) -> None:
    if expected_abi not in SUPPORTED_ABIS:
        raise ApkValidationError(f"Unsupported expected ABI: {expected_abi}")

    names = [name for name in entries if name and not name.endswith("/")]
    name_set = set(names)
    if "AndroidManifest.xml" not in name_set:
        raise ApkValidationError("APK is missing AndroidManifest.xml.")
    if not any(Path(name).name.startswith("classes") and name.endswith(".dex") for name in names):
        raise ApkValidationError("APK is missing DEX bytecode.")

    native_entries = [name for name in names if name.lower().endswith(".so")]
    if not native_entries:
        raise ApkValidationError("APK contains no packaged Android native libraries.")

    abi_paths: set[str] = set()
    for name in native_entries:
        parts = name.split("/")
        if len(parts) < 3 or parts[0] != "lib":
            raise ApkValidationError(f"Native library is outside the Android lib/<abi>/ path: {name}")
        abi_paths.add(parts[1])

    if abi_paths != {expected_abi}:
        raise ApkValidationError(
            f"Expected only ABI {expected_abi}; APK contains ABI directories: {sorted(abi_paths)}"
        )

    desktop_payloads = [
        name for name in names
        if Path(name).suffix.lower() in DESKTOP_RUNTIME_SUFFIXES
    ]
    if desktop_payloads:
        sample = ", ".join(desktop_payloads[:8])
        raise ApkValidationError(f"Desktop-only runtime payload(s) found in APK: {sample}")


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
