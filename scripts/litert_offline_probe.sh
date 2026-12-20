#!/usr/bin/env bash
# Dedicated disposable emulator only, never a user's installed production app.
set -euo pipefail
package=com.pearparinya.automovie
model="${1:?Provide a verified .litertlm model file}"
sha="${2:?Provide its SHA-256}"
[[ -f "$model" && "$sha" =~ ^[a-f0-9]{64}$ ]]
echo "$sha  $model" | sha256sum --check
diagnostics=app/build/litert-probe-evidence
mkdir -p "$diagnostics"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
cleanup() {
  adb logcat -d -s DirectorXLiteRtProbe:I '*:S' > "$diagnostics/answers.txt" || true
  adb logcat -d -t 4000 > "$diagnostics/logcat.txt" || true
  adb shell cmd connectivity airplane-mode disable || true
  adb shell svc wifi enable || true
  adb shell svc data enable || true
  adb shell run-as "$package" rm -f files/litert-probe/model.litertlm || true
}
trap cleanup EXIT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell run-as "$package" mkdir -p files/litert-probe
adb shell -T "run-as $package sh -c 'cat > files/litert-probe/model.litertlm'" < "$model"
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
sleep 5
test "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 1
timeout 300s adb shell am instrument -w -r \
  -e class com.pearparinya.automovie.localai.LiteRtOfflineProbeTest \
  -e modelSha256 "$sha" "$package.test/androidx.test.runner.AndroidJUnitRunner" \
  | tee "$diagnostics/instrumentation.txt"
# adb may return success even if AndroidJUnitRunner reports failed tests.
grep -Eq '^OK \(1 test\)' "$diagnostics/instrumentation.txt"
