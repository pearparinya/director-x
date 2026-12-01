"""Read-only development evidence; never grants merge or release approval."""
import json
import os
import subprocess
from pathlib import Path

repo = os.environ["REPO"]
def api(path):
    return json.loads(subprocess.check_output(["gh", "api", path], text=True))

expected = ["On-demand Android verification", "DIRECTOR X Gate Regression",
            "Studio validation", "Episode video export validation", "Pia category contract",
            "Director X Release Dry Run", "DIRECTOR X Automatic Signed Candidate",
            "Smart Workflow Functional Acceptance"]
pulls = api(f"repos/{repo}/pulls?state=open&per_page=100")
main = api(f"repos/{repo}/branches/main")["commit"]["sha"]
releases = api(f"repos/{repo}/releases?per_page=10")
queue = json.loads(Path("development/task-queue.json").read_text())
errors = json.loads(Path("development/error-memory.json").read_text())
status = {"main": main, "pull_requests": [], "tasks": queue, "error_memory": errors,
          "latest_official_release": next((r["tag_name"] for r in releases if not r["draft"] and not r["prerelease"]), None)}
lines = ["# DIRECTOR X Development Control Center", "", f"Main: `{main}`",
         f"Latest published release (signer not verified): {status['latest_official_release'] or 'not found'}", ""]
for pr in pulls:
    sha = pr["head"]["sha"]
    runs = api(f"repos/{repo}/actions/runs?head_sha={sha}&per_page=100")["workflow_runs"]
    gates = {}
    for name in expected:
        matching = [r for r in runs if r["name"] == name and r["head_sha"] == sha and r["event"] in ("pull_request", "push", "workflow_dispatch")]
        latest = max(matching, key=lambda r: (r["run_number"], r["run_attempt"]), default=None)
        gates[name] = {"status": latest["status"], "conclusion": latest["conclusion"], "url": latest["html_url"]} if latest else {"status": "not_found"}
    passed = sum(g.get("conclusion") == "success" and g.get("status") == "completed" for g in gates.values())
    status["pull_requests"].append({"number": pr["number"], "head": sha, "draft": pr["draft"], "gates": gates, "passed": passed, "release_authorized": False})
    lines += [f"## PR #{pr['number']} — {sha[:7]}", f"Workflow evidence: {passed}/{len(expected)}; draft: {pr['draft']}", ""]
    lines += [f"- {name}: {gate.get('conclusion') or gate['status']}" for name, gate in gates.items()]
    lines += ["", "Functional acceptance and production release gate require separate evidence.", ""]
lines += ["## Outstanding tasks"] + [f"- {t['id']}: {t['description']}" for t in queue if t["status"] != "done"]
Path("development-status.json").write_text(json.dumps(status, ensure_ascii=False, indent=2))
Path("development-report.md").write_text("\n".join(lines) + "\n")
