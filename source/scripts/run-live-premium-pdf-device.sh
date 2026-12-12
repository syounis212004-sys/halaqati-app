#!/usr/bin/env bash
set -euo pipefail
out=out/cutover/device-result
mkdir -p "$out"
mapfile -t app < <(find out/cutover/device-apks -name app-debug.apk -type f)
mapfile -t test < <(find out/cutover/device-apks -name '*-androidTest.apk' -type f)
[[ ${#app[@]} -eq 1 && ${#test[@]} -eq 1 ]]
adb install -r -t "${app[0]}"
adb install -r -t "${test[0]}"
adb shell am instrument -w -r -e class com.mohammedsamir.halaqati.reportstudio.LivePremiumPdfDeviceTest com.mohammedsamir.halaqati.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
python3 source/scripts/verify_report_studio_instrumentation.py "$out/instrumentation.txt" 1
adb exec-out run-as com.mohammedsamir.halaqati cat cache/premium-v2-device.pdf > "$out/premium-v2-device.pdf"
test -s "$out/premium-v2-device.pdf"
if command -v pdfinfo >/dev/null; then pdfinfo "$out/premium-v2-device.pdf" > "$out/pdfinfo.txt"; fi
if command -v pdffonts >/dev/null; then pdffonts "$out/premium-v2-device.pdf" > "$out/pdffonts.txt"; fi
