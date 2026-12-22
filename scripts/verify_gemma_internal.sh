#!/usr/bin/env bash
# Runs only after the existing signed-upgrade verification, on the CI emulator.
set -euo pipefail
package=com.pearparinya.automovie
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
model="$RUNNER_TEMP/gemma4-e2b.litertlm"
evidence="$RUNNER_TEMP/gemma-internal-evidence"
mkdir -p "$evidence"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
echo "$GEMMA_SHA256  $model" | sha256sum --check
cleanup() {
    adb logcat -d -s DirectorXGemmaInternal:I '*:S' > "$evidence/native.txt" || true
    adb logcat -d -t 4000 > "$evidence/logcat.txt" || true
    adb shell rm -f /data/local/tmp/director-x-gemma.litertlm || true
    adb shell cmd connectivity airplane-mode disable || true
    adb shell svc wifi enable || true
    adb shell svc data enable || true
}
trap cleanup EXIT
# Keep the upgraded target package and its data. Replace only the CI test APK.
adb shell am force-stop "$package"
adb uninstall "$package.test"
adb install -t "$RUNNER_TEMP/internal-test.apk"
adb push "$model" /data/local/tmp/director-x-gemma.litertlm
adb shell chmod 644 /data/local/tmp/director-x-gemma.litertlm
adb logcat -c
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
sleep 5
test "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 1
timeout 420s adb shell am instrument -w -r \
    -e class "$package.localai.GemmaSignedInternalTest" -e expectedBuild "$CANDIDATE_BUILD" -e expectedVersion "$INTERNAL_VERSION" "$runner" | tee "$evidence/instrumentation.txt"
# Both the runtime rejection regression and native production test must pass.
grep -Eq '^OK \(2 tests\)[[:space:]]*
adb logcat -d -s DirectorXGemmaInternal:I '*:S' | tee "$evidence/native.txt"
for case in 1 2; do
    grep -E "case=$case verdict=MATCH .*fixtureWriterCalls=1 shadowCalls=1 checkpointUnchanged=true" "$evidence/native.txt"
done
grep -F "PASS nonDebuggable=true sha256=$GEMMA_SHA256" "$evidence/native.txt"
grep -F 'offline=true cases=2 externalApiCalls=0 productionApproved=false' "$evidence/native.txt"

grep -F 'TRANSFER PASS measuredBytes=2481831936 sizeMismatch=true priorModelPreserved=true reopenStatus=true' "$evidence/native.txt"
# Real production acceptance, independent of shadow fixture output.
grep -E 'PRODUCTION OFFLINE applied=true .*writerCalls=0 externalApiCalls=0 checkpointUnchanged=true' "$evidence/native.txt"
grep -E 'PRODUCTION HYBRID accepted=true .*baselineCalls=([0-9]+) writerCalls=\1 hintCalls=1 externalApiCalls=0 checkpointUnchanged=true transport=replay' "$evidence/native.txt"
 "$evidence/instrumentation.txt"
adb logcat -d -s DirectorXGemmaInternal:I '*:S' | tee "$evidence/native.txt"
for case in 1 2; do
    grep -E "case=$case verdict=MATCH .*fixtureWriterCalls=1 shadowCalls=1 checkpointUnchanged=true" "$evidence/native.txt"
done
grep -F "PASS nonDebuggable=true sha256=$GEMMA_SHA256" "$evidence/native.txt"
grep -F 'offline=true cases=2 externalApiCalls=0 productionApproved=false' "$evidence/native.txt"

grep -F 'TRANSFER PASS measuredBytes=2481831936 sizeMismatch=true priorModelPreserved=true reopenStatus=true' "$evidence/native.txt"
# Real production acceptance, independent of shadow fixture output.
grep -E 'PRODUCTION OFFLINE applied=true .*writerCalls=0 externalApiCalls=0 checkpointUnchanged=true' "$evidence/native.txt"
grep -E 'PRODUCTION HYBRID accepted=true .*baselineCalls=([0-9]+) writerCalls=\1 hintCalls=1 externalApiCalls=0 checkpointUnchanged=true transport=replay' "$evidence/native.txt"
