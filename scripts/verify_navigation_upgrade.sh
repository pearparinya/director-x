#!/usr/bin/env bash
set -euo pipefail
package=com.pearparinya.automovie
runner="$package.test/androidx.test.runner.AndroidJUnitRunner"
fixture="$(cat /proc/sys/kernel/random/uuid)"
previous="$(find "$RUNNER_TEMP/previous" -name '*.apk')"
# The release checksum is published alongside the baseline APK.
baseline_name="$(basename "$previous")"
baseline_tag="${baseline_name#DIRECTOR-X-}"
baseline_tag="${baseline_tag%.apk}"
[[ "$baseline_tag" =~ ^v[0-9.]+-build[0-9]+$ ]]
reference="$(curl --fail --silent --show-error --location --retry 3 "https://github.com/$GITHUB_REPOSITORY/releases/download/$baseline_tag/$baseline_name.sha256")"
expected="$(awk '{print $1}' <<< "$reference")"
[[ "$expected" =~ ^[0-9a-f]{64}$ ]]
printf '%s  %s\n' "$expected" "$previous" | sha256sum --check
sha256sum "$previous" "$RUNNER_TEMP/candidate.apk"
(cd "$RUNNER_TEMP" && sha256sum --check candidate.apk.sha256)
adb install "$previous"
adb install -t "$RUNNER_TEMP/upgrade-test.apk"
verify() {
    local build="$1" phase="$2" output
    adb shell am start -W -n "$package/.StudioActivity" | grep -F 'Status: ok'
    output="$(adb shell am instrument -w -e class "$package.NavigationUpgradeTest#retainsProjectAndMasterBytes" -e fixture "$fixture" -e build "$build" -e phase "$phase" "$runner")"
    echo "$output"
    grep -Fq 'OK (1 test)' <<< "$output"
}
social_verify() {
    local phase="$1" output
    output="$(adb shell am instrument -w -e class "$package.SocialSeoUiTest#persistentDraftAcrossProcessAndReinstall" -e fixture "$fixture-social" -e social_phase "$phase" "$runner")"
    echo "$output"
    grep -Fq 'OK (1 test)' <<< "$output"
}
mkdir -p "$RUNNER_TEMP/historical-menu-evidence"
menu_manifest() {
    local output
    output="$(adb shell am instrument -w -e class "$package.HistoricalMenuUpgradeFixture#preserveProductionRows" -e historical_menu_phase "$1" "$runner")"
    printf '%s\n' "$output" | tee "$RUNNER_TEMP/historical-menu-evidence/instrumentation-$1.txt"
    grep -Fq 'OK (1 test)' <<< "$output"
}
social_history_verify() {
    local phase="$1" build="$2" output
    output="$(adb shell am instrument -w -e class "$package.NavigationUpgradeTest#retainsSocialPostHistoryAcrossSignedUpgrade" -e fixture "$fixture" -e build "$build" -e social_history_phase "$phase" "$runner")"
    echo "$output"
    grep -Fq 'OK (1 test)' <<< "$output"
    adb logcat -d -s SocialHistoryUpgrade:I '*:S' | grep -F "PASS phase=$phase id=$fixture build=$build"
}
verify "${PREVIOUS_BUILD:-1245}" seed
social_verify seed
social_history_verify seed "${PREVIOUS_BUILD:-1245}"
historical_verify() {
    local phase="$1" output marker
    adb logcat -c
    output="$(adb shell am instrument -w -e class "$package.ShortCatalogIdsTest#signedHistorical44PersistentFixture" -e historical_phase "$phase" "$runner")"
    echo "$output" >&2
    grep -Fq 'OK (1 test)' <<< "$output"
    marker="$(adb logcat -d -s Historical44Upgrade:I '*:S' | sed -nE "s/.*PASS phase=$phase count=44 manifest=([a-f0-9]{64}) isolated fixture.*/\1/p")"
    [[ "$marker" =~ ^[a-f0-9]{64}$ ]]
    printf '%s\n' "$marker"
}
historical_before="$(historical_verify seed)"
menu_manifest before
snapshot() {
    local output fingerprint
    output="$(adb shell am instrument -w -r -e class "$package.NavigationUpgradeTest#fingerprintPersistentData" "$runner")"
    grep -Fq 'OK (1 test)' <<< "$output" || return 1
    fingerprint="$(sed -nE 's/^INSTRUMENTATION_STATUS: upgrade_snapshot=([1-9][0-9]*:[a-f0-9]{64})[[:space:]]*$/\1/p' <<< "$output")"
    [[ "$fingerprint" =~ ^[1-9][0-9]*:[a-f0-9]{64}$ ]] || return 1
    printf '%s\n' "$fingerprint"
}
adb shell am force-stop "$package"
before="$(snapshot)"
adb shell am force-stop "$package"
adb install -r "$RUNNER_TEMP/candidate.apk"
after="$(snapshot)"
menu_manifest after
historical_after="$(historical_verify verify)"
test "$historical_before" = "$historical_after"
printf 'Historical44 fixture before=%s after=%s\n' "$historical_before" "$historical_after"
printf 'Persistent files (count:SHA-256) before=%s after=%s\n' "$before" "$after"
test "$before" = "$after"
verify "${CANDIDATE_BUILD:-1246}" verify
social_history_verify verify "${CANDIDATE_BUILD:-1246}"
social_verify restart
adb shell am force-stop "$package"
adb install -r "$RUNNER_TEMP/candidate.apk"
social_verify verify

# Run reopen regression separately on the signed upgraded candidate.
output="$(adb shell am instrument -w -e class "$package.NavigationUpgradeTest#completedProjectReopensWithoutChangingStoryOrCastingMode" "$runner")"
echo "$output"
grep -Fq 'OK (1 test)' <<< "$output"

# Run the actual social editor on the signed candidate after upgrade.
output="$(adb shell am instrument -w -e class "$package.SocialSeoUiTest#editorCopyNavigationAndDraftIsolation" "$runner")"
echo "$output"
grep -Fq 'OK (1 test)' <<< "$output"


# Require the casting regression suite on the signed upgraded candidate.
output="$(adb shell am instrument -w -e class "$package.CastingContinuityRegressionTest" "$runner")"
echo "$output"
grep -Fq 'OK (7 tests)' <<< "$output"

# Require actual MASTER matching and recovery regression execution.
for suite in CharacterAliasRegistryTest AutomaticStoryRouterTest; do
    output="$(adb shell am instrument -w -e class "$package.$suite" "$runner")"
    echo "$output"
    grep -Eq 'OK \([1-9][0-9]* tests?\)' <<< "$output"
    if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' <<< "$output"; then exit 1; fi
done

mkdir -p "$RUNNER_TEMP/historical-menu-evidence"
adb logcat -c
output="$(adb shell am instrument -w -e class "$package.StoryWorkflowRecoveryInstrumentedTest#signedReleaseMasterSharesheetWithoutDebugFixture" -e historical_menu_phase export "$runner")"
dest="$RUNNER_TEMP/historical-menu-evidence"
printf '%s\n' "$output" | tee "$dest/instrumentation-export.txt"
adb logcat -d -s HistoricalMenuE2E:I TestRunner:E '*:S' > "$dest/sharesheet.log"
adb pull "/sdcard/Android/data/$package/files/historical-menu-evidence/." "$dest/"
grep -Fq 'OK (1 test)' <<< "$output"
for channel in PIA_STAND UNIVERSE_STAND; do
    for width in 320 411; do
        for scale in 1.0 1.3; do
            grep -F "$channel width=$width font=$scale CHOOSER_VISIBLE returnedToStudio=true" "$dest/sharesheet.log"
        done
    done
done
cp "$RUNNER_TEMP/candidate.apk.cert" "$dest/signing-cert.sha256"
cp "$RUNNER_TEMP/candidate.apk.sha256" "$dest/"
cmp "$dest/before.json" "$dest/after.json"
cmp "$dest/before-registry.json" "$dest/after-registry.json"
# Require actual PNG evidence for every channel/display combination, not just XML.
python3 - "$dest" <<'PY'
import pathlib, struct, sys
root = pathlib.Path(sys.argv[1])
for channel in ("PIA_STAND", "UNIVERSE_STAND"):
    for width in (320, 411):
        for scale in ("1.0", "1.3"):
            for stage in ("menu", "chooser"):
                path = root / f"{channel}-{width}dp-{scale}-{stage}.png"
                with path.open("rb") as stream:
                    header = stream.read(24)
                assert len(header) == 24 and header[:8] == b"\x89PNG\r\n\x1a\n" and header[12:16] == b"IHDR", path
                w, h = struct.unpack(">II", header[16:24])
                assert w > 0 and h > 0 and path.stat().st_size > 24, path
print("PASS: 16 real screenshot files with PNG headers and dimensions")
PY
(cd "$dest" && sha256sum *.json *.zip *.xml *.png > SHA256SUMS && sha256sum --check SHA256SUMS)

# Exercise the category controls on the installed release-signed upgraded app.
output="$(adb shell am instrument -w -e class "$package.HumanMasterMenuTest#everyCategoryArchivesAndRestoresThroughRealControls" "$runner")"
echo "$output"
grep -Fq 'OK (1 test)' <<< "$output"

# Strict UI acceptance on the signed candidate, without debug share targets.
adb logcat -c
output="$(adb shell am instrument -w -e class "$package.StoryWorkflowRecoveryInstrumentedTest#signedReleaseMasterSharesheetWithoutDebugFixture" "$runner")"
echo "$output"
grep -Fq 'OK (1 test)' <<< "$output"
adb logcat -d -s ReleaseSharesheetE2E:I '*:S' | tee "$RUNNER_TEMP/release-sharesheet.log"
for channel in PIA_STAND UNIVERSE_STAND; do
    for width in 320 411; do
        for scale in 1.0 1.3; do
            grep -F "$channel width=$width font=$scale CHOOSER_VISIBLE returnedToStudio=true" "$RUNNER_TEMP/release-sharesheet.log"
        done
    done
done
