#!/usr/bin/env bash
set -euo pipefail
apk_dir="$1"
out="$2"
mkdir -p "$out"
adb wait-for-device
adb devices -l | tee "$out/adb-before.txt"
adb logcat -v threadtime > "$out/logcat.txt" 2>&1 &
logger=$!
finish() {
  status=$?
  trap - EXIT
  kill "$logger" 2>/dev/null || true
  wait "$logger" 2>/dev/null || true
  adb devices -l > "$out/adb-after.txt" 2>&1 || true
  exit "$status"
}
trap finish EXIT
mapfile -t app_apks < <(find "$apk_dir" -name app-debug.apk -type f)
mapfile -t test_apks < <(find "$apk_dir" -name '*-androidTest.apk' -type f)
[[ ${#app_apks[@]} -eq 1 && ${#test_apks[@]} -eq 1 ]]
adb install -r -t "${app_apks[0]}"
adb install -r -t "${test_apks[0]}"
run_class() {
  local class="$1" expected="$2" short="${1##*.}"
  adb shell am instrument -w -r -e class "com.mohammedsamir.halaqati.$class" \
    com.mohammedsamir.halaqati.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "$out/$short.txt"
  python3 source/scripts/verify_report_studio_instrumentation.py "$out/$short.txt" "$expected"
}
run_class reportstudio.ReportStudioDeviceTest 2
run_class ui.screens.ReportStudioScrollTest 1
run_class documents.reports.v2.archive.AndroidDraftArchiveV2Test 1
