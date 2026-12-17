#!/usr/bin/env bash
# Host-only test of the emulator artifact transport, not of report contents.
set -euo pipefail
driver="$(realpath "${1:-source/scripts/native-report-ci-device.sh}")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/bin" "$work/out/native-build"
touch "$work/out/native-build/app-debug.apk" "$work/out/native-build/a-androidTest.apk"
cat > "$work/bin/adb" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  wait-for-device) rm -f offline; exit 0 ;;
  install*|logcat*) exit 0 ;;
  *getprop*) echo 35; exit 0 ;;
  *NativeReportFamilyParityTest*) echo 'OK (1 test)'; exit 0 ;;
  *NativeReportComparisonTest*)
    if [[ "${MISSING_STORAGE:-}" != yes ]]; then
      printf '%s\n' 'INSTRUMENTATION_STATUS: test=nativePreviewAndPrivateDraftSaveReuseVerifiedBytes' \
        'INSTRUMENTATION_STATUS_CODE: 0'
    fi
    echo 'OK (5 tests)'
    exit 0 ;;
esac
[[ "$*" == shell\ -n\ -T\ run-as* ]] || exit 15
op="$6"
if [[ ! -f "seen-$op" && "${TRANSIENT:-}" == yes ]]; then
    touch "seen-$op" offline
fi
if [[ -f offline ]]; then
    echo 'adb: device offline' >&2
    exit 1
fi
case "$op" in
  ls) printf '%s\n' attendance-native.pdf failures.txt ;;
  sha256sum) printf 'fixture %s' "${7##*/}" | sha256sum ;;
  cat)
    if [[ "${CORRUPT:-}" == yes && "${7##*/}" == attendance-native.pdf ]]; then echo incorrect
    else printf 'fixture %s' "${7##*/}"
    fi ;;
  *) exit 19 ;;
esac
MOCK
printf '#!/usr/bin/env bash\necho synthetic-sha\n' > "$work/bin/git"
printf '#!/usr/bin/env bash\necho synthetic-run\n' > "$work/bin/python3"
chmod +x "$work/bin/"*
cd "$work"
export PATH="$work/bin:$PATH"
TRANSIENT=yes bash "$driver" > transfer.log 2>&1 || { cat transfer.log; exit 1; }
grep -qx 'transfer=0' out/native-results/status.txt
cmp <(printf 'fixture attendance-native.pdf') out/native-results/pdf/attendance-native.pdf
cmp <(printf 'fixture failures.txt') out/native-results/pdf/failures.txt
rm -rf out/native-results
if CORRUPT=yes bash "$driver" > corrupt.log 2>&1; then
    printf 'Invalid checksum was accepted\n' >&2
    exit 1
fi
grep -qx 'transfer=1' out/native-results/status.txt
test ! -e out/native-results/pdf/attendance-native.pdf
test ! -e out/native-results/pdf/attendance-native.pdf.part

# A green count alone cannot substitute for the named storage regression.
rm -rf out/native-results
if MISSING_STORAGE=yes bash "$driver" > missing-storage.log 2>&1; then
    printf 'Missing storage regression was accepted\n' >&2
    exit 1
fi
grep -qx 'transfer=0' out/native-results/status.txt
grep -qx 'timing=1' out/native-results/status.txt
