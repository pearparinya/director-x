#!/usr/bin/env bash
# Stream tagged instrumentation evidence before the finite emulator log buffer rotates.
# Fail closed if the test or capture fails; never manufacture or skip a measurement.
set -euo pipefail
raw=android-verification-stream.txt
: > "$raw"
adb logcat -v threadtime -s UI727:I DirectorPromptMetrics:I SocialTransportMatrix:I SocialProductionE2E:I DXVerifyCapture:I '*:S' > "$raw" &
capture_pid=$!
cleanup() {
  kill "$capture_pid" 2>/dev/null || true
  wait "$capture_pid" 2>/dev/null || true
}
trap cleanup EXIT
# Ensure the stream is receiving logs before launching any tests.
await_marker() {
  local marker="$1"
  adb shell log -p i -t DXVerifyCapture "$marker"
  for ((i=0; i<100; i++)); do
    kill -0 "$capture_pid"
    if grep -Fq "$marker" "$raw"; then return 0; fi
    sleep 0.1
  done
  echo "Instrumentation evidence stream did not receive $marker" >&2
  return 1
}
nonce="dx-verify-$$-$(date +%s)"
await_marker "$nonce-start"
"$@"
await_marker "$nonce-finished"
cleanup
trap - EXIT
# Only actual device log records are propagated; the original assertions remain in CI.
awk '/ I UI727[[:space:]]*:/' "$raw" > measured-home.txt
awk '/ I DirectorPromptMetrics[[:space:]]*:/' "$raw" > director-prompt-metrics.txt
awk '/ I SocialTransportMatrix[[:space:]]*:/' "$raw" > social-transport-matrix.txt
awk '/ I SocialProductionE2E[[:space:]]*:/' "$raw" > social-production-e2e.txt
