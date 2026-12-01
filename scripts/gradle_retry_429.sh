#!/usr/bin/env bash
set -euo pipefail
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3 4; do
    if gradle "$@" 2>&1 | tee "$log"; then
        exit 0
    else
        status=${PIPESTATUS[0]}
    fi
    if ! grep -Eq 'Received status code 429|HTTP (status )?429|429 Too Many Requests|Could not find org\.jetbrains\.kotlin:kotlin-stdlib-common:1\.9\.20\.' "$log" || [ "$attempt" -eq 4 ]; then
        exit "$status"
    fi
    delay=$((30 * 2 ** (attempt - 1)))
    echo "Maven dependency resolution: retry $((attempt + 1))/4 after ${delay}s"
    sleep "$delay"
done
