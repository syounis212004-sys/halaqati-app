#!/usr/bin/env bash
set -euo pipefail
suite="$1"
classes="$2"
out="$RUNNER_TEMP/phase4-device/$suite"
mkdir -p "$out"
cd source
# Capture the live log stream so loss of ADB does not also erase the evidence.
adb wait-for-device
adb shell getprop sys.boot_completed | tee "$out/boot.txt"
adb devices -l | tee "$out/adb-before.txt"
adb logcat -v threadtime > "$out/logcat.txt" 2>&1 &
logger=$!
finish() {
  status=$?
  trap - EXIT
  kill "$logger" 2>/dev/null || true
  wait "$logger" 2>/dev/null || true
  adb devices -l > "$out/adb-after.txt" 2>&1 || true
  if [ -d app/build/outputs/androidTest-results ]; then cp -R app/build/outputs/androidTest-results "$out/results"; fi
  if [ -d app/build/reports/androidTests ]; then cp -R app/build/reports/androidTests "$out/reports"; fi
  exit "$status"
}
trap finish EXIT
# No retry or ignore-failure: every assertion and missing test remains a hard gate.
gradle --no-daemon --max-workers=1 --init-script "$RUNNER_TEMP/central-mirror.gradle" :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=$classes" --stacktrace 2>&1 | tee "$out/gradle.txt"
