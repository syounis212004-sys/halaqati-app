#!/usr/bin/env bash
# Retry only two observed hosted-runner dependency failures; retain all logs.
set -euo pipefail
log=$1; shift
attempt=1
while :; do
  attempt_log="${log}-attempt-${attempt}.log"
  if "$@" 2>&1 | tee "$attempt_log"; then
    exit 0
  else
    rc=$?
  fi
  if ((attempt >= 3)); then
    exit "$rc"
  fi
  if grep -qE "(^|[[:space:]])e: file:|tests? (completed, .*failed|failed)|There were failing tests" "$attempt_log"; then
    exit "$rc"
  fi
  if grep -Fq "could not resolve plugin artifact 'com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.2.21-2.0.5'" "$attempt_log"; then
    case "${HALAQATI_CI_KSP_REPO:-}" in
      mirror) export HALAQATI_CI_KSP_REPO=repo1 ;;
      repo1) unset HALAQATI_CI_KSP_REPO ;;
      *) export HALAQATI_CI_KSP_REPO=mirror ;;
    esac
  elif grep -Fq "Could not download nativeruntime-dist-compat-1.0.16.jar" "$attempt_log" &&
       grep -Fq "Received status code 429 from server" "$attempt_log"; then
    if [[ "${HALAQATI_CI_ROBOLECTRIC_REPO:-}" == mirror ]]; then
      export HALAQATI_CI_ROBOLECTRIC_REPO=repo1
    else
      export HALAQATI_CI_ROBOLECTRIC_REPO=mirror
    fi
  else
    exit "$rc"
  fi
  printf 'Retrying known dependency download failure (attempt %s/3)\n' "$((attempt+1))" >&2
  sleep "$((20*attempt))"
  ((attempt+=1))
done
