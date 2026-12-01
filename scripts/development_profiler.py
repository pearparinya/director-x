"""Profile a completed CI command without changing its exit status."""
import argparse
import json
import resource
import subprocess
import time
from pathlib import Path

def profile(command, output):
    start = time.perf_counter()
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace") as process:
        for line in process.stdout:
            print(line, end="", flush=True)
        code = process.wait()
    usage = resource.getrusage(resource.RUSAGE_CHILDREN)
    report = {"elapsed_ms": round((time.perf_counter()-start)*1000, 3),
              "child_peak_rss_kib_linux": usage.ru_maxrss,
              "exit_code": code, "scope": "CI command; not Android runtime latency"}
    output.write_text(json.dumps(report, indent=2))
    return code

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("output", type=Path)
    parser.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    raise SystemExit(profile(args.command, args.output))
