#!/usr/bin/env bash
set -euo pipefail
out=out/cutover/device-result
mkdir -p "$out"

# The emulator already validated the PDF with PdfRenderer. A successful adb exec-out
# can still yield a partial host file under CI load; independently verify each transfer.
copy_device_file() {
  local remote="$1" dest="$2" expected meta actual attempt
  local package=com.mohammedsamir.halaqati
  for attempt in 1 2 3; do
    if meta=$(timeout 60s adb shell -T run-as "$package" sha256sum "$remote"); then
      read -r expected _ <<< "$meta"
      if [[ "$expected" =~ ^[a-f0-9]{64}$ ]]; then
        # Shell v2 without a PTY preserves bytes and provides remote exit status.
        if timeout 60s adb shell -T run-as "$package" cat "$remote" > "$dest.part"; then
          actual=$(sha256sum "$dest.part")
          if [[ "${actual%% *}" == "$expected" ]]; then
            mv "$dest.part" "$dest"
            printf 'Verified transfer: %s (%s)\n' "$remote" "$expected"
            return 0
          fi
        fi
      fi
    fi
    rm -f "$dest.part"
    printf 'Transfer incomplete or SHA-256 mismatch: %s (attempt %s/3)\n' "$remote" "$attempt" >&2
    sleep 2
  done
  return 1
}

copy_device_catalog() {
  local remote="$1" dest="$2" count="$3" listing name
  local -a names
  listing=$(timeout 60s adb shell -T run-as com.mohammedsamir.halaqati ls -1 "$remote")
  mapfile -t names <<< "$listing"
  [[ ${#names[@]} -eq "$count" ]] || return 1
  mkdir -p "$dest"
  for name in "${names[@]}"; do
    [[ "$name" =~ ^[a-z_]+\.pdf$ ]] || return 1
    copy_device_file "$remote/$name" "$dest/$name" || return 1
  done
}
mapfile -t app < <(find out/cutover/device-apks -name app-debug.apk -type f)
mapfile -t test < <(find out/cutover/device-apks -name '*-androidTest.apk' -type f)
[[ ${#app[@]} -eq 1 && ${#test[@]} -eq 1 ]]
# API 37 reported boot completed while system services were restarting.
wait_for_package_service() {
  local attempt stable=0
  for attempt in {1..30}; do
    if [[ $(timeout 8s adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]] &&
      timeout 8s adb shell cmd package path android 2>/dev/null | grep -q '^package:' &&
      timeout 8s adb shell cmd activity get-current-user 2>/dev/null | grep -q '^[0-9]'; then
      stable=$((stable + 1))
      if (( stable >= 4 )); then return 0; fi
    else
      stable=0
    fi
    sleep 5
  done
  echo "Android package/activity services did not stabilize" >&2
  return 1
}

install_test_apk() {
  local apk="$1" attempt output
  if [[ "${EXPECTED_ANDROID_API:-}" != 37 ]]; then
    adb install -r -t "$apk"
    return
  fi
  for attempt in 1 2 3; do
    if output=$(timeout 120s adb install -r -t "$apk" 2>&1); then
      printf '%s\n' "$output"
      return 0
    fi
    printf '%s\n' "$output" >&2
    if (( attempt == 3 )) || [[ "$output" != *"Broken pipe"* && "$output" != *"device offline"* ]]; then
      return 1
    fi
    wait_for_package_service || return 1
  done
}

if [[ "${EXPECTED_ANDROID_API:-}" == 37 ]]; then
  trap 'timeout 20s adb logcat -b system -b crash -d -t 1500 > "$out/emulator-system-log.txt" || true' ERR
  wait_for_package_service
fi
install_test_apk "${app[0]}"
install_test_apk "${test[0]}"
trap - ERR
adb shell am instrument -w -r -e class com.mohammedsamir.halaqati.reportstudio.LivePremiumPdfDeviceTest com.mohammedsamir.halaqati.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
python3 source/scripts/verify_report_studio_instrumentation.py "$out/instrumentation.txt" 8
adb logcat -d -s HalaqatiReportPerf:I '*:S' > "$out/performance.txt"
grep -E "PDF_STAGE trials=|PDF_REUSE_BENCHMARK trials=" "$out/performance.txt"
grep -q 'rows=200 modelMs=' "$out/performance.txt"
grep -q 'emeraldRows=' "$out/performance.txt"
copy_device_file cache/emerald-comprehensive.pdf "$out/emerald-comprehensive.pdf"
pdftotext -layout "$out/emerald-comprehensive.pdf" "$out/emerald-comprehensive.txt"
test "$(grep -oE 'STUDENT[0-9]{3}' "$out/emerald-comprehensive.txt" | sort -u | wc -l)" -eq 44
! grep -q RAWREC "$out/emerald-comprehensive.txt"
pages=$(pdfinfo "$out/emerald-comprehensive.pdf" | awk '/^Pages:/ {print $2}')
test "$pages" -ge 5 && test "$pages" -le 8
pdftoppm -f 1 -l 6 -r 100 -png "$out/emerald-comprehensive.pdf" "$out/emerald-comprehensive"
# The synthetic branding test must contain real image objects, not just labels.
pdfimages -list "$out/emerald-comprehensive.pdf" > "$out/emerald-comprehensive-images.txt"
awk '$1 ~ /^[0-9]+$/ && $3=="image" {n++} END {exit(n>=1?0:1)}' "$out/emerald-comprehensive-images.txt"
grep -q TEST-HALAQA "$out/emerald-comprehensive.txt"
mkdir -p "$out/scoped-catalog"
copy_device_catalog cache/emerald-scoped-catalog "$out/scoped-catalog" 6
test "$(find "$out/scoped-catalog" -name '*.pdf' | wc -l)" -eq 6
for pdf in "$out"/scoped-catalog/*.pdf; do
  pdftotext -layout "$pdf" "${pdf%.pdf}.txt"
  grep -q TEST-HALAQA "${pdf%.pdf}.txt"
  grep -q SCOPED001 "${pdf%.pdf}.txt"
  pdfimages -list "$pdf" | awk '$1 ~ /^[0-9]+$/ && $3=="image" {n++} END {exit(n>=1?0:1)}'
done
grep -q NOTE-FIXTURE "$out/scoped-catalog/individual.txt"
grep -q PLAN-FIXTURE "$out/scoped-catalog/plans.txt"
grep -q EDU-FIXTURE "$out/scoped-catalog/behavior_group.txt"
grep -q BADGE-FIXTURE "$out/scoped-catalog/awards.txt"


if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  echo '### Android PDF extraction timings (synthetic)' >> "$GITHUB_STEP_SUMMARY"
  cat "$out/performance.txt" >> "$GITHUB_STEP_SUMMARY"
fi
for ext in pdf xlsx docx; do
  copy_device_file "cache/monthly-customized.$ext" "$out/monthly-customized.$ext"
  test -s "$out/monthly-customized.$ext"
done
pdftotext -layout "$out/monthly-customized.pdf" "$out/monthly-customized.txt"
grep -q MONTHLY001 "$out/monthly-customized.txt"
copy_device_file cache/premium-v2-device.pdf "$out/premium-v2-device.pdf"
test -s "$out/premium-v2-device.pdf"
copy_device_file cache/premium-v2-first-page.png "$out/premium-v2-first-page.png"
test -s "$out/premium-v2-first-page.png"
python3 source/scripts/verify_live_premium_pdf.py "$out"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then cat "$out/verified.txt" >> "$GITHUB_STEP_SUMMARY"; fi
mkdir -p "$out/catalog"
copy_device_catalog cache/premium-catalog "$out/catalog" 19
test "$(find "$out/catalog" -name '*.pdf' | wc -l)" -eq 19
for pdf in "$out"/catalog/*.pdf; do
  test "$(pdftotext -layout "$pdf" - | grep -o CHECK1234 | wc -l)" -eq 1
done

# Exercise actual Android Keystore archive bindings using the same test APK.
adb shell am instrument -w -r -e class com.mohammedsamir.halaqati.documents.reports.v2.archive.AndroidDraftArchiveV2Test com.mohammedsamir.halaqati.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/archive-instrumentation.txt"
python3 source/scripts/verify_report_studio_instrumentation.py "$out/archive-instrumentation.txt" 2
