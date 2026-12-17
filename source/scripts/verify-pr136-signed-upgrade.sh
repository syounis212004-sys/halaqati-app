#!/usr/bin/env bash
# Run in a private runner with a disposable, rooted, data-free Google APIs emulator.
# No production login. Neither APK nor signing material leaves this machine.
set -euo pipefail
[[ $# == 4 ]] || { echo "Usage: $0 BASELINE_APK CANDIDATE_APK EXPECTED_VERSION EXPECTED_CODE" >&2; exit 2; }
base="$1" candidate="$2" version="$3" code="$4"
package=com.mohammedsamir.halaqati
[[ "${ANDROID_SERIAL:-}" =~ ^emulator-[0-9]+$ ]] || { echo 'Explicit disposable emulator serial required' >&2; exit 2; }
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$code" =~ ^[0-9]+$ && "$code" -gt 29155 ]]
build_tools="${ANDROID_HOME:?}/build-tools/36.0.0"
certs() {
    "$build_tools/apksigner" verify --print-certs "$1" |
        awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print $NF}' | sort
}
badging() {
    local apk="$1" v="$2" vc="$3" info
    info=$("$build_tools/aapt" dump badging "$apk")
    grep -F "package: name='$package' versionCode='$vc' versionName='$v'" <<<"$info"
    if grep -q '^application-debuggable' <<<"$info"; then return 1; fi
}
base_cert=$(certs "$base")
candidate_cert=$(certs "$candidate")
[[ -n "$base_cert" && "$base_cert" == "$candidate_cert" ]]
badging "$base" 2.91.53 29155
badging "$candidate" "$version" "$code"
adb wait-for-device
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
[[ -z "$(adb shell pm path "$package")" ]] || {
    echo 'Use a fresh emulator: existing Halaqati install will not be touched.' >&2; exit 2;
}
adb root >/dev/null
adb wait-for-device
[[ "$(adb shell id -u | tr -d '\r')" == 0 ]]
adb shell cmd connectivity airplane-mode enable >/dev/null
adb shell svc wifi disable
adb shell svc data disable
adb shell cmd connectivity airplane-mode | grep -x enabled
adb install "$base"
uid_before=$(adb shell stat -c %u "/data/user/0/$package" | tr -d '\r')
[[ "$uid_before" =~ ^[0-9]+$ && "$uid_before" -gt 10000 ]]
marker_path="/data/user/0/$package/qa-pr136-offline-upgrade"
adb shell "printf 'halaqati-pr136-fixture' > '$marker_path' && chown '$uid_before:$uid_before' '$marker_path'"
adb install -r "$candidate"
uid_after=$(adb shell stat -c %u "/data/user/0/$package" | tr -d '\r')
[[ "$uid_before" == "$uid_after" ]]
[[ "$(adb shell cat "$marker_path" | tr -d '\r')" == halaqati-pr136-fixture ]]
adb shell dumpsys package "$package" | grep -E "versionCode=$code( |$)|versionName=$version( |$)" | tee /dev/stderr |
    awk -v n="$code" -v v="$version" '
        {for (i=1; i<=NF; i++) {if ($i == "versionCode=" n) code=1; if ($i == "versionName=" v) version=1}}
        END {exit !(code && version)}
    '
echo 'Verified signature match, signed APK app-data retention and candidate version during an offline in-place install.'
