#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
pkg=com.mohammedsamir.halaqati
mkdir -p device-checks
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb install -r -t source/app/build/outputs/apk/debug/app-debug.apk
adb install -r -t source/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
classes="$pkg.data.AccountRequestScopeDeviceTest,$pkg.data.PlanOfflineColdReopenDeviceTest,$pkg.ui.MushafMarkRenderingTest"
timeout 600 adb shell am instrument -w -e class "$classes" "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee device-checks/results.txt
for name in word-lens guardian-lens mark-menu LIGHT-Mistake-after DARK-Mistake-after LIGHT-Prompt-after DARK-Prompt-after; do
  adb exec-out run-as "$pkg" cat "cache/mushaf-mark-regression/$name.png" > "device-checks/$name.png"
  file "device-checks/$name.png" | grep -F 'PNG image data'
done
grep -F 'OK (7 tests)' device-checks/results.txt
