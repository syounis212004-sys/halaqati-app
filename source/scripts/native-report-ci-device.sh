#!/usr/bin/env bash
# Only synthetic tests in a disposable CI emulator. Never publishes an APK.
set -euo pipefail
out=out/native-results
mkdir -p "$out/pdf"
pkg=com.mohammedsamir.halaqati
runner="$pkg.test/androidx.test.runner.AndroidJUnitRunner"
mapfile -t app < <(find out/native-build -name app-debug.apk -type f)
mapfile -t test < <(find out/native-build -name '*-androidTest.apk' -type f)
[[ ${#app[@]} -eq 1 && ${#test[@]} -eq 1 ]]
adb install -r -t "${app[0]}"
adb install -r -t "${test[0]}"
adb shell getprop ro.build.version.sdk > "$out/device-api.txt"
git rev-parse HEAD > "$out/commit.txt"
suite=com.mohammedsamir.halaqati.reports.experiment
family_status=0
adb shell am instrument -w -r -e class "$suite.NativeReportFamilyParityTest" "$runner" | tee "$out/families.txt" || family_status=$?
grep -q 'OK (1 test)' "$out/families.txt" || family_status=1
remote=files/native-report-synthetic-qa
transfer_status=0
# adb must not consume stdin: the transfer loop reads its filename list there.
# ADB can briefly report offline immediately after instrumentation. Wait
# for the transport to reconnect rather than burning all retries in milliseconds.
recover_device() { timeout 15s adb wait-for-device </dev/null; }
listing=
listed=0
for attempt in 1 2 3; do
  if listing="$(timeout 15s adb shell -n -T run-as "$pkg" ls -1 "$remote")"; then
    listed=1
    break
  fi
  if (( attempt == 3 )) || ! recover_device; then break; fi
done
if (( listed == 0 )) || [[ -z "$listing" ]]; then transfer_status=1; listing=; fi
while IFS= read -r name; do
  [[ -n "$name" ]] || continue
  [[ "$name" =~ ^[a-z_]+-(native|web)\.pdf$ || "$name" =~ ^[a-z_]+-model\.json$ || "$name" == summary.csv || "$name" == failures.txt ]] || { transfer_status=1; continue; }
  copied=0
  for attempt in 1 2 3; do
    if ! meta="$(timeout 60s adb shell -n -T run-as "$pkg" sha256sum "$remote/$name")"; then
      if (( attempt < 3 )) && ! recover_device; then transfer_status=1; break 2; fi
      continue
    fi
    read -r expected _ <<< "$meta"
    [[ "$expected" =~ ^[a-f0-9]{64}$ ]] || continue
    if timeout 60s adb shell -n -T run-as "$pkg" cat "$remote/$name" > "$out/pdf/$name.part"; then
      actual="$(sha256sum "$out/pdf/$name.part")"
      if [[ "${actual%% *}" == "$expected" ]]; then
        mv "$out/pdf/$name.part" "$out/pdf/$name"
        copied=1
        break
      fi
    else
      rm -f "$out/pdf/$name.part"
      if (( attempt < 3 )) && ! recover_device; then transfer_status=1; break 2; fi
    fi
  done
  if (( copied == 0 )); then transfer_status=1; rm -f "$out/pdf/$name.part"; fi
done <<< "$listing"
geometry_status=0
text_status=0
text_smoke_status=0
python3 source/scripts/native-report-qa-audit.py "$out/pdf" | tee "$out/geometry.txt" || geometry_status=$?
# Keep the unadjusted Poppler smoke result in the artifact. The synthetic
# gate requires direct evidence for known extraction/RTL differences;
# missing glyphs, a wrong cell, or missing watermark still fail.
rm -f "$out/text-audit.json" "$out/text-evidence.json"
python3 source/scripts/native-report-pdf-text-audit.py "$out/pdf" --out "$out/text-audit.json" \
  --mupdf-diagnostics --web-actualtext-diagnostics || text_smoke_status=$?
if (( text_smoke_status > 1 )); then
  text_status=$text_smoke_status
else
  python3 source/scripts/native-report-fixture-evidence.py "$out/pdf" \
    --raw "$out/text-audit.json" --out "$out/text-evidence.json" || text_status=$?
fi
run_id="$(python3 -c 'import uuid; print(uuid.uuid4().hex)')"
timing_status=0
adb shell am instrument -w -r -e class "$suite.NativeReportComparisonTest" -e nativeReportRepeats 20 -e nativeReportRunId "$run_id" "$runner" | tee "$out/timing-tests.txt" || timing_status=$?
# Require the original four checks plus the native preview/save/revocation check.
grep -Eq '^[[:space:]]*OK \(5 tests\)[[:space:]]*$' "$out/timing-tests.txt" || timing_status=1
awk '
  /^INSTRUMENTATION_STATUS: test=/ {
    storage = ($0 ~ /test=nativePreviewAndPrivateDraftSaveReuseVerifiedBytes[[:space:]]*$/)
  }
  /^INSTRUMENTATION_STATUS_CODE:/ {
    if (storage && $NF == 0) passed = 1
    storage = 0
  }
  END { exit !passed }
' "$out/timing-tests.txt" || timing_status=1
adb logcat -d -s NativeReportComparison:I '*:S' > "$out/timing-log.txt"
performance_status=0
python3 source/scripts/native-report-performance-audit.py "$out/timing-log.txt" "$run_id" --out "$out/performance.json" || performance_status=$?
printf 'family=%s\ntransfer=%s\ngeometry=%s\ntext=%s\ntext_smoke=%s\ntiming=%s\nperformance=%s\nvisual_review=pending\n' "$family_status" "$transfer_status" "$geometry_status" "$text_status" "$text_smoke_status" "$timing_status" "$performance_status" > "$out/status.txt"
# Emulator timings are diagnostics only; target hardware and human review remain mandatory.
(( family_status == 0 && transfer_status == 0 && geometry_status == 0 && text_status == 0 && timing_status == 0 && performance_status == 0 ))
