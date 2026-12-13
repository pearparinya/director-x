#!/usr/bin/env bash
set -euo pipefail
package=com.pearparinya.automovie
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
fixture="$(cat /proc/sys/kernel/random/uuid)"
run_test() {
    local output
    output="$(adb shell am instrument -w -e fixture "$fixture" "$@" "$runner")"
    echo "$output"
    grep -Fq 'OK (1 test)' <<< "$output"
}
adb install "$RUNNER_TEMP/v739/candidate.apk"
adb install -t "$RUNNER_TEMP/upgrade-test.apk"
run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1355 -e phase seed
adb shell am force-stop "$package"
adb install -r "$RUNNER_TEMP/candidate.apk"
run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1356 -e phase verify
run_test -e class "$package.ShortRecoveryDeviceTest" -e phase seed
adb shell am force-stop "$package"
run_test -e class "$package.ShortRecoveryDeviceTest" -e phase verify
