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
adb install "$RUNNER_TEMP/v747/candidate.apk"
adb install -t "$RUNNER_TEMP/upgrade-test.apk"
run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1363 -e phase seed
run_test -e class "$package.ShortRecoveryDeviceTest" -e phase seed
adb shell am force-stop "$package"
adb install -r "$RUNNER_TEMP/candidate.apk"
run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1365 -e phase verify
output="$(adb shell am instrument -w -e fixture "$fixture" -e phase upgrade741 -e class "$package.Hybrid741UpgradeTest" "$runner")"
echo "$output"
grep -Fq 'OK (10 tests)' <<< "$output"
fixture="$(cat /proc/sys/kernel/random/uuid)"
run_test -e class "$package.ShortRecoveryDeviceTest" -e phase seed
adb shell am force-stop "$package"
run_test -e class "$package.ShortRecoveryDeviceTest" -e phase verify

# Verify replacement of all three signed 7.48 candidates already used on devices.
for baseline in first1364 second1364 third1364; do
    # Start each isolated emulator fixture at its own older build.
    adb uninstall "$package"
    adb install -r "$RUNNER_TEMP/$baseline/candidate.apk"
    fixture="$(cat /proc/sys/kernel/random/uuid)"
    run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1364 -e phase seed
    run_test -e class "$package.ShortRecoveryDeviceTest" -e phase seed
    adb shell am force-stop "$package"
    adb install -r "$RUNNER_TEMP/candidate.apk"
    run_test -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e build 1365 -e phase verify
    run_test -e class "$package.ShortRecoveryDeviceTest" -e phase verify
done

fixture="$(cat /proc/sys/kernel/random/uuid)"
run_test -e class "$package.CreativeRecoveryDeviceTest" -e phase creativeSeed
adb shell am force-stop "$package"
run_test -e class "$package.CreativeRecoveryDeviceTest" -e phase creativeVerify
