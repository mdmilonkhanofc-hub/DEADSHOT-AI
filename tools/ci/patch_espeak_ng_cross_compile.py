#!/usr/bin/env python3
"""Patch the pinned eSpeak NG CMake data generator to use a host-native CLI."""

from __future__ import annotations

import argparse
import subprocess
from pathlib import Path

PINNED_COMMIT = "4870adfa25b1a32b4361592f1be8a40337c58d6c"
OLD_RUN_COMMAND = (
    'set(ESPEAK_RUN_CMD ${ESPEAK_RUN_ENV} $ENV{VALGRIND} '
    '"$<TARGET_FILE:espeak-ng-bin>")'
)
NEW_RUN_COMMAND = """if(CMAKE_CROSSCOMPILING)
  if(NOT DEFINED NATIVEBUILD OR NOT EXISTS "${NATIVEBUILD}")
    message(FATAL_ERROR "A host-native eSpeak NG compiler is required for Android cross compilation.")
  endif()
  set(ESPEAK_RUN_CMD ${ESPEAK_RUN_ENV} "${NATIVEBUILD}")
  set(ESPEAK_BIN_DEP "${NATIVEBUILD}")
else()
  set(ESPEAK_RUN_CMD ${ESPEAK_RUN_ENV} $ENV{VALGRIND} "$<TARGET_FILE:espeak-ng-bin>")
  set(ESPEAK_BIN_DEP "$<TARGET_FILE:espeak-ng-bin>")
endif()"""


def patch_data_cmake(data_file: Path) -> None:
    source = data_file.read_text(encoding="utf-8")
    if NEW_RUN_COMMAND in source:
        return
    if source.count(OLD_RUN_COMMAND) != 1:
        raise RuntimeError(
            "Pinned eSpeak NG cmake/data.cmake changed unexpectedly; refusing an unsafe patch."
        )

    source = source.replace(OLD_RUN_COMMAND, NEW_RUN_COMMAND, 1)
    run_block_end = source.index(NEW_RUN_COMMAND) + len(NEW_RUN_COMMAND)
    before, after = source[:run_block_end], source[run_block_end:]
    target_dependency = '"$<TARGET_FILE:espeak-ng-bin>"'
    dependency_count = after.count(target_dependency)
    if dependency_count < 2:
        raise RuntimeError(
            "Expected phoneme and dictionary build dependencies; refusing an unsafe patch."
        )
    # All generated data (intonations, phonemes, dictionaries and optional MBROLA
    # tables) must depend on the host executable, never on the Android ELF binary.
    after = after.replace(target_dependency, '"${ESPEAK_BIN_DEP}"')
    source = before + after
    data_file.write_text(source, encoding="utf-8")


def verify_commit(source_dir: Path) -> None:
    result = subprocess.run(
        ["git", "-C", str(source_dir), "rev-parse", "HEAD"],
        check=True,
        capture_output=True,
        text=True,
    )
    actual = result.stdout.strip()
    if actual != PINNED_COMMIT:
        raise RuntimeError(
            f"Refusing to patch eSpeak NG revision {actual}; expected {PINNED_COMMIT}."
        )


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-dir", required=True, type=Path)
    args = parser.parse_args()
    source_dir = args.source_dir.resolve()
    verify_commit(source_dir)
    data_file = source_dir / "cmake" / "data.cmake"
    patch_data_cmake(data_file)
    print(
        "Patched pinned eSpeak NG intonation generation to use the "
        "host-native espeak-ng-bin during Android cross compilation."
    )


if __name__ == "__main__":
    main()
