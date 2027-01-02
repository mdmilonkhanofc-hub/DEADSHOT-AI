#!/usr/bin/env bash
# Run from the repository root inside the booted API-30 emulator environment.
# This script is a separate file so shell variables, traps and PIPESTATUS share
# one process instead of being split across emulator-runner command invocations.
set -uo pipefail

DIAG_DIR="build/emulator-diagnostics"
mkdir -p "$DIAG_DIR"

adb logcat -c || true
adb logcat -v threadtime > "$DIAG_DIR/logcat.txt" &
LOGCAT_PID=$!
RUN_STATUS=0

capture_diagnostics() {
  local exit_status=$?
  set +e
  adb shell dumpsys activity activities > "$DIAG_DIR/activity.txt" 2>&1
  adb shell dumpsys gfxinfo com.deadshot.ai > "$DIAG_DIR/gfxinfo.txt" 2>&1
  if [ "${RUN_STATUS:-$exit_status}" -ne 0 ]; then
    APP_PID="$(adb shell pidof com.deadshot.ai 2>/dev/null | tr -d '\r')"
    if [ -n "$APP_PID" ]; then
      adb shell kill -3 "$APP_PID" 2>/dev/null || true
      # SIGQUIT thread dumps are asynchronous; keep logcat alive until ART writes it.
      sleep 3
      adb shell dumpsys meminfo "$APP_PID" > "$DIAG_DIR/meminfo.txt" 2>&1
      adb shell ps -T -p "$APP_PID" > "$DIAG_DIR/threads.txt" 2>&1
    fi
  fi
  kill "$LOGCAT_PID" >/dev/null 2>&1 || true
  wait "$LOGCAT_PID" >/dev/null 2>&1 || true
}

trap capture_diagnostics EXIT

set +e
timeout --signal=TERM --kill-after=20s 7m \
  ./gradlew --stacktrace --console=plain :app:connectedDebugAndroidTest \
  2>&1 | tee "$DIAG_DIR/gradle-connected-android-test.log"
RUN_STATUS=${PIPESTATUS[0]}
set -e
exit "$RUN_STATUS"
