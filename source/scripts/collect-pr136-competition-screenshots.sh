#!/usr/bin/env bash
set -euo pipefail
out="${RUNNER_TEMP:?}/phase4-device/scoped-delta/competition-ui"
mkdir -p "$out"
apk=com.mohammedsamir.halaqati
adb install -r -t source/app/build/outputs/apk/debug/app-debug.apk
adb install -r -t source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class "$apk.ui.screens.PrayerCompetitionRegisterUiTest" "$apk.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/instrumentation.txt"
grep -Eq '^OK \(2 tests\)' "$out/instrumentation.txt"
for name in prayer-register-light.png prayer-register-dark.png; do
  path="files/prayer-competition-ui-captures/$name"
  adb exec-out run-as "$apk" cat "$path" > "$out/$name"
  expected=$(adb shell -T run-as "$apk" sha256sum "$path" | awk '{print $1}')
  [[ "$expected" =~ ^[0-9a-f]{64}$ ]]
  printf '%s  %s\n' "$expected" "$out/$name" | sha256sum -c -
done
