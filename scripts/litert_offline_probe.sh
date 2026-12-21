#!/usr/bin/env bash
# Dedicated disposable emulator only, never a user's installed production app.
set -euo pipefail
package=com.pearparinya.automovie
model="${1:?Provide a verified .litertlm model file}"
sha="${2:?Provide its SHA-256}"
[[ -f "$model" && "$sha" =~ ^[a-f0-9]{64}$ ]]
echo "$sha  $model" | sha256sum --check
profile="${3:-smoke}"
[[ "$profile" =~ ^[a-z0-9-]+$ ]]
diagnostics=app/build/litert-probe-evidence
if [[ "$profile" != smoke ]]; then diagnostics="$diagnostics/$profile"; fi
mkdir -p "$diagnostics"
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
cleanup() {
  adb shell -T "run-as $package cat no_backup/litert-probe/quality.json" > "$diagnostics/quality.json.tmp" 2>/dev/null && mv "$diagnostics/quality.json.tmp" "$diagnostics/quality.json" || rm -f "$diagnostics/quality.json.tmp"
  adb logcat -d -s DirectorXLiteRtProbe:I '*:S' > "$diagnostics/answers.txt" || true
  adb logcat -d -t 4000 > "$diagnostics/logcat.txt" || true
  adb shell cmd connectivity airplane-mode disable || true
  adb shell svc wifi enable || true
  adb shell svc data enable || true
  adb shell run-as "$package" rm -f no_backup/litert-probe/model.litertlm no_backup/litert-probe/quality.json no_backup/litert-probe/enable-story-shadow || true
}
trap cleanup EXIT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am force-stop "$package"
adb shell run-as "$package" mkdir -p no_backup/litert-probe
adb shell run-as "$package" rm -f no_backup/litert-probe/quality.json no_backup/litert-probe/enable-story-shadow
adb logcat -c
adb shell -T "run-as $package sh -c 'cat > no_backup/litert-probe/model.litertlm'" < "$model"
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
adb shell -T "run-as $package cat no_backup/litert-probe/quality.json" > "$diagnostics/quality.json"
python3 - "$diagnostics/quality.json" "$sha" "$profile" <<'PY'
import json, sys
with open(sys.argv[1], encoding="utf-8") as f:
    evidence = json.load(f)
assert evidence["modelSha256"] == sys.argv[2]
assert evidence["suite"] == "thai-probe-v1"
expected_context = {"smoke": 512, "gemma4-e2b": 1536}[sys.argv[3]]
assert evidence["contextTokens"] == expected_context
assert len(evidence["cases"]) == 4
assert evidence["productionApproved"] is False
assert evidence["qualification"] in ("REJECTED", "HUMAN_REVIEW_REQUIRED")
# The original four cases and qualification remain unchanged. A separate
# follow-up can demonstrate instruction following but cannot approve production.
contract = evidence["outputContract"]
assert contract["suite"] == "thai-output-contract-v1"
assert contract["productionApproved"] is False
assert [row["id"] for row in contract["cases"]] == [
    "contract_arithmetic", "contract_creative", "contract_grounded",
    "contract_json", "contract_transfer_json",
]
canonical = evidence["canonicalJson"]
assert canonical["suite"] == "thai-canonical-json-v1"
assert canonical["productionApproved"] is False
assert [row["id"] for row in canonical["cases"]] == [
    "canonical_sunny", "canonical_weather_unseen",
    "canonical_scene_unseen", "canonical_scene_transfer",
]
for group in (evidence, contract, canonical):
    assert all(row["response"].strip() and row["verdict"] in ("PASS", "FAIL", "REVIEW_REQUIRED") for row in group["cases"])
    assert group["qualification"] == ("REJECTED" if any(row["verdict"] == "FAIL" for row in group["cases"]) else "HUMAN_REVIEW_REQUIRED")
shadow = evidence["productionShadow"]
assert shadow["suite"] == "gemma-story-shadow-v1"
assert shadow["mode"] == "DEBUG_HYBRID_SHADOW"
assert shadow["externalApiCalls"] == 0
assert shadow["productionApproved"] is False
if sys.argv[3] == "gemma4-e2b":
    assert [row["id"] for row in shadow["cases"]] == ["production_scene_1", "production_scene_2"]
    for row in shadow["cases"]:
        assert row["response"].strip()
        assert row["verdict"] in ("MATCH", "REJECTED")
        assert row["fixtureWriterCalls"] == row["shadowCalls"] == 1
        assert row["checkpointUnchanged"] is True
        assert row["productionApproved"] is False
        if row["verdict"] == "MATCH":
            assert row["finishReason"] == "stop"
            assert json.loads(row["response"]) == {"location": row["expectedLocation"], "action": row["expectedAction"]}
else:
    assert shadow["cases"] == []
print(json.dumps(evidence, ensure_ascii=False, indent=2))
PY
