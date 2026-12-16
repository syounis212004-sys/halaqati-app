#!/usr/bin/env bash
set -euo pipefail
script=$(realpath "$(dirname "$0")/native-report-gradle-retry.sh")
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
cd "$temp"
mkdir bin
printf '#!/usr/bin/env bash\nexit 0\n' > bin/sleep
cat > bin/mockgradle <<'SH'
#!/usr/bin/env bash
set -eu
n=$(cat count 2>/dev/null || echo 0)
echo $((n+1)) > count
if [[ "$1" == alternate && $n == 2 ]]; then
  [[ "${HALAQATI_CI_ROBOLECTRIC_REPO:-}" == repo1 ]]; exit
fi
if ((n >= 1)) && [[ "$1" != permanent && "$1" != alternate ]]; then
  if [[ "$1" == ksp_mirror ]]; then [[ "${HALAQATI_CI_KSP_REPO:-}" == repo1 ]]; fi
  if [[ "$1" == ksp ]]; then [[ "${HALAQATI_CI_KSP_REPO:-}" == mirror && -z "${HALAQATI_CI_ROBOLECTRIC_REPO:-}" ]]; fi
  if [[ "$1" == rate ]]; then [[ -z "${HALAQATI_CI_KSP_REPO:-}" && "${HALAQATI_CI_ROBOLECTRIC_REPO:-}" == mirror ]]; fi
  exit 0
fi
case "$1" in
  ksp|ksp_mirror|permanent)
    echo "could not resolve plugin artifact 'com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.2.21-2.0.5'"
    ;;
  rate|alternate)
    echo 'Could not download nativeruntime-dist-compat-1.0.16.jar'
    echo 'Received status code 429 from server: Too Many Requests'
    ;;
  kotlin)
    echo "could not resolve plugin artifact 'com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.2.21-2.0.5'"
    echo 'e: file:///path/File.kt:1 compilation error'
    ;;
  *) echo 'Unrelated compile failure';;
esac
exit 17
SH
chmod +x bin/*
export PATH="$temp/bin:$PATH"
for mode in ksp ksp_mirror rate alternate permanent kotlin other; do
  rm -f count
  status=0
  initial_ksp=
  [[ "$mode" != ksp_mirror ]] || initial_ksp=mirror
  HALAQATI_CI_KSP_REPO="$initial_ksp" bash "$script" "mock-$mode" mockgradle "$mode" || status=$?
  case "$mode" in
    ksp|ksp_mirror|rate) [[ $status == 0 && $(cat count) == 2 && -f mock-$mode-attempt-2.log ]];;
    alternate) [[ $status == 0 && $(cat count) == 3 && -f mock-$mode-attempt-3.log ]];;
    permanent) [[ $status == 17 && $(cat count) == 3 && -f mock-$mode-attempt-3.log ]];;
    *) [[ $status == 17 && $(cat count) == 1 ]];;
  esac
done
