#!/usr/bin/env bash
# Same-run Android instrumentation captures, synthetic UI only.
set -euo pipefail
package=com.mohammedsamir.halaqati
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
out=out/cutover/device-result/report-ui
mkdir -p "$out"
trap 'adb shell wm size reset; adb shell wm density reset' EXIT
adb shell wm density 480
adb shell wm size 1080x2400
adb shell am instrument -w -r -e class "$package.reportstudio.ReportStudioCaptureTest" "$runner" | tee "$out/instrumentation.txt"
grep -Eq '^OK \(1 test\)' "$out/instrumentation.txt"
for name in 01-report-customization.png 02-report-print-large-text.png 03-report-export.png; do
  remote="files/report-ui-captures/$name"
  adb exec-out run-as "$package" cat "$remote" > "$out/$name"
  digest="$(adb shell -T run-as "$package" sha256sum "$remote" | awk '{print $1}')"
  printf '%s  %s\n' "$digest" "$out/$name" | sha256sum -c -
done
