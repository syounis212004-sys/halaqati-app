#!/usr/bin/env bash
# Explicitly invoked only on an isolated, authorized debug QA device. Never signs a release.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# -ne 1 ]]; then
  echo "usage: bash scripts/native-report-preflight.sh NEW_ARTIFACT_DIRECTORY" >&2
  exit 2
fi
for tool in adb python3 pdftotext pdfinfo tar; do
  command -v "$tool" >/dev/null || { echo "Missing tool: $tool" >&2; exit 2; }
done
[[ -f gradlew ]] || { echo "Gradle wrapper is missing" >&2; exit 2; }
[[ ! -e "$1" ]] || { echo "Refusing to overwrite existing artifact directory" >&2; exit 2; }
mkdir -p "$1"
out="$(cd "$1" && pwd)"
serial="$(adb devices | awk '$2=="device" {print $1}')"
[[ -n "$serial" && "$serial" != *$'\n'* ]] || { echo "Connect exactly one authorized debug QA device" >&2; exit 2; }
export ANDROID_SERIAL="$serial"
adb shell getprop ro.build.version.sdk > "$out/device-api.txt"
adb shell getprop ro.product.model > "$out/device-model.txt"
git rev-parse HEAD > "$out/commit.txt"
python3 scripts/test-native-report-performance-audit.py 2>&1 | tee "$out/host-audit-tests.log"
# Tests are synthetic; do not use a device containing production student records.
pkg=com.mohammedsamir.halaqati
family_test=com.mohammedsamir.halaqati.reports.experiment.NativeReportFamilyParityTest
timing_test=com.mohammedsamir.halaqati.reports.experiment.NativeReportComparisonTest
./gradlew :app:testDebugUnitTest --tests '*NativeReportPlanV2Test' --tests '*LivePremiumStyleTest' --tests '*ReportStudioLiveReaderTest' 2>&1 | tee "$out/jvm.log"
family_status=0
./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=$family_test" 2>&1 | tee "$out/families.log" || family_status=$?
mkdir "$out/pdf"
adb exec-out run-as "$pkg" tar -C files/native-report-synthetic-qa -cf - . | tar -xf - -C "$out/pdf"
audit_status=0
python3 scripts/native-report-qa-audit.py "$out/pdf" | tee "$out/geometry-audit.log" || audit_status=$?
text_status=0
python3 scripts/native-report-pdf-text-audit.py "$out/pdf" --out "$out/text-audit.json" || text_status=$?
run_id="$(python3 -c 'import uuid; print(uuid.uuid4().hex)')"
printf '%s\n' "$run_id" > "$out/run-id.txt"
timing_status=0
./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=$timing_test" -Pandroid.testInstrumentationRunnerArguments.nativeReportRepeats=20 "-Pandroid.testInstrumentationRunnerArguments.nativeReportRunId=$run_id" 2>&1 | tee "$out/timing.log" || timing_status=$?
adb logcat -d -s NativeReportComparison:I '*:S' > "$out/device-timing.log"
performance_status=0
python3 scripts/native-report-performance-audit.py "$out/device-timing.log" "$run_id" --out "$out/performance-audit.json" || performance_status=$?
printf 'families=%s\ngeometry=%s\ntext=%s\ntiming=%s\nperformance=%s\nvisual_review=pending\n' "$family_status" "$audit_status" "$text_status" "$timing_status" "$performance_status" > "$out/status.txt"
echo "Artifacts: $out. Manual visual comparison, target-device timing review and security acceptance remain required."
(( family_status == 0 && audit_status == 0 && text_status == 0 && timing_status == 0 && performance_status == 0 ))
