"""Read-only CI diagnostics and exact-head gate validation; Python standard library."""
import argparse
import json
import re
from pathlib import Path

GATES = {
    "DIRECTOR X Gate Regression", "Director X Release Dry Run",
    "Pia category contract", "DIRECTOR X Automatic Signed Candidate",
    "Studio validation", "On-demand Android verification",
    "Episode video export validation",
    "Smart Workflow Functional Acceptance", "DIRECTOR X Development Control Center",
}

def diagnose(log):
    rules = [
        ("dependency_throttle", r"Received status code 429|HTTP 429.*Too Many Requests", "Inspect dependency URL; bounded retry only."),
        ("activity_lifecycle", r"Activity never becomes requested state", "Inspect scenario lifecycle and configuration changes."),
        ("assertion_failure", r"AssertionError|Wrong destination|Cannot open dashboard", "Inspect failing assertion and production path; do not weaken tests."),
        ("compiler_error", r"(?m)^.*\be: .*\.kt:", "Inspect Kotlin compiler location."),
    ]
    return [{"category": name, "action": action} for name, pattern, action in rules if re.search(pattern, log, re.I)] or [{"category": "unclassified", "action": "Inspect complete log; no automatic retry decision."}]

def gates(head, runs):
    if not re.fullmatch(r"[0-9a-f]{40}", head):
        raise ValueError("Expected full commit SHA")
    latest = {}
    for run in runs:
        if run.get("head_sha") != head or run.get("name") not in GATES or run.get("event") != "pull_request":
            continue
        name = run["name"]
        key = (int(run.get("run_number", 0)), int(run.get("run_attempt", 1)), int(run.get("id", 0)))
        if name not in latest or key > latest[name][0]:
            latest[name] = (key, run)
    result = {}
    for name in sorted(GATES):
        run = latest.get(name, (None, {}))[1]
        result[name] = "pass" if run.get("status") == "completed" and run.get("conclusion") == "success" else (run.get("status") if run.get("status") != "completed" else run.get("conclusion")) or "missing"
    return {"head": head, "ci_pass": all(v == "pass" for v in result.values()), "gates": result, "note": "CI alone does not authorize merge or establish official APK integrity."}

def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    d = sub.add_parser("diagnose")
    d.add_argument("log", type=Path)
    g = sub.add_parser("gates")
    g.add_argument("head")
    g.add_argument("runs", type=Path)
    args = parser.parse_args()
    if args.command == "diagnose":
        print(json.dumps(diagnose(args.log.read_text(errors="replace")), indent=2))
        return 0
    data = json.loads(args.runs.read_text())
    report = gates(args.head, data["workflow_runs"] if isinstance(data, dict) else data)
    print(json.dumps(report, indent=2))
    return 0 if report["ci_pass"] else 1

if __name__ == "__main__":
    raise SystemExit(main())
