#!/usr/bin/env bash
# Usage: tools/version-probe/run-selftest.sh <project> [log]   e.g. fabric-1.21.11
# Runs the in-game self test of a version project and prints the summary and the mixin problems.
set -uo pipefail
proj="${1:?project, e.g. fabric-1.21.11}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
log="${2:-$root/tools/version-probe/build/selftest-$proj.log}"
mkdir -p "$(dirname "$log")"
"$root/gradlew" -p "$root" ":$proj:runSelfTest" --console=plain > "$log" 2>&1
echo "exit $?"
grep -aE "SUMMARY|FAIL |Self test failed" "$log" | cut -c1-200 | head -30
grep -aE "Mixin apply for mod|Critical injection|InvalidInjection|Invalid descriptor" "$log" | sed -E 's/\x1b\[[0-9;]*m//g' | cut -c1-330 | head -20
