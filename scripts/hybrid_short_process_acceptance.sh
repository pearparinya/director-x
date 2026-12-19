#!/usr/bin/env bash
# The emulator runner launches each YAML script line in a separate shell.
# Keep the same UUID and enforce pipeline failure within one Bash process.
set -euo pipefail

results=app/build/outputs/androidTest-results/process
mkdir -p "$results"
fixture="$(cat /proc/sys/kernel/random/uuid)"
[[ "$fixture" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]
package=com.pearparinya.automovie
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
test_class="$package.HybridShortProcessAcceptanceTest"

adb shell am instrument -w --user 0 -e class "$test_class#reservationSurvivesProcessDeath" -e hybrid_fixture "$fixture" -e hybrid_phase write "$runner" | tee "$results/hybrid-write.txt"
grep -F 'OK (1 test)' "$results/hybrid-write.txt"
adb shell am force-stop --user 0 "$package"
if adb shell pidof "$package"; then
    echo "HYBRID target process still running after force-stop" >&2
    exit 1
fi
adb shell am instrument -w --user 0 -e class "$test_class#reservationSurvivesProcessDeath" -e hybrid_fixture "$fixture" -e hybrid_phase read "$runner" | tee "$results/hybrid-read.txt"
grep -F 'OK (1 test)' "$results/hybrid-read.txt"
adb shell am instrument -w --user 0 -e class "$test_class#localDialogueEditPreservesOtherScenesAndSource" "$runner" | tee "$results/hybrid-manual.txt"
grep -F 'OK (1 test)' "$results/hybrid-manual.txt"
