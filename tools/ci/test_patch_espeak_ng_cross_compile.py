from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, Mock

import patch_espeak_ng_cross_compile as patcher


ORIGINAL = """set(ESPEAK_RUN_ENV ${CMAKE_COMMAND} -E env "ESPEAK_DATA_PATH=${DATA_DIST_ROOT}")
set(ESPEAK_RUN_CMD ${ESPEAK_RUN_ENV} $ENV{VALGRIND} "$<TARGET_FILE:espeak-ng-bin>")

add_custom_command(
  OUTPUT "${DATA_DIST_DIR}/intonations"
  COMMAND ${ESPEAK_RUN_CMD} --compile-intonations
  WORKING_DIRECTORY "${PHONEME_SRC_DIR}"
  COMMENT "Compile intonations"
  DEPENDS
    "$<TARGET_FILE:espeak-ng-bin>"
    "${PHONEME_SRC_DIR}/intonation"
)

add_custom_command(
  OUTPUT "${DATA_DIST_DIR}/phondata"
  COMMAND ${ESPEAK_RUN_CMD} --compile-phonemes
  DEPENDS
    "$<TARGET_FILE:espeak-ng-bin>"
    "${PHONEME_SRC_DIR}/phonemes"
)

add_custom_command(
  OUTPUT "${DATA_DIST_DIR}/en_dict"
  COMMAND ${ESPEAK_RUN_CMD} --compile=en
  DEPENDS "$<TARGET_FILE:espeak-ng-bin>"
)
"""


class EspeakCrossCompilePatchTests(unittest.TestCase):
    def test_uses_host_tool_for_android_and_keeps_native_build_behavior(self):
        with tempfile.TemporaryDirectory() as directory:
            data_file = Path(directory) / "data.cmake"
            data_file.write_text(ORIGINAL, encoding="utf-8")

            patcher.patch_data_cmake(data_file)
            result = data_file.read_text(encoding="utf-8")

            self.assertIn("if(CMAKE_CROSSCOMPILING)", result)
            self.assertIn('"${NATIVEBUILD}"', result)
            self.assertIn("set(ESPEAK_BIN_DEP", result)
            self.assertIn("set(ESPEAK_RUN_CMD ${ESPEAK_RUN_ENV} $ENV{VALGRIND}", result)
            self.assertIn('"${ESPEAK_BIN_DEP}"', result)
            self.assertEqual(2, result.count('"$<TARGET_FILE:espeak-ng-bin>"'))
            self.assertEqual(3, result.count('" ${ESPEAK_BIN_DEP}"'.strip()))

    def test_patch_is_idempotent(self):
        with tempfile.TemporaryDirectory() as directory:
            data_file = Path(directory) / "data.cmake"
            data_file.write_text(ORIGINAL, encoding="utf-8")

            patcher.patch_data_cmake(data_file)
            first = data_file.read_text(encoding="utf-8")
            patcher.patch_data_cmake(data_file)
            self.assertEqual(first, data_file.read_text(encoding="utf-8"))

    def test_refuses_unrecognised_upstream_source(self):
        with tempfile.TemporaryDirectory() as directory:
            data_file = Path(directory) / "data.cmake"
            data_file.write_text("set(UNEXPECTED true)\n", encoding="utf-8")
            with self.assertRaisesRegex(RuntimeError, "changed unexpectedly"):
                patcher.patch_data_cmake(data_file)

    def test_requires_exact_pinned_source_commit(self):
        completed = Mock(stdout="not-the-pinned-commit\n")
        with patch.object(patcher.subprocess, "run", return_value=completed):
            with self.assertRaisesRegex(RuntimeError, "expected"):
                patcher.verify_commit(Path("/tmp/espeak-ng"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
