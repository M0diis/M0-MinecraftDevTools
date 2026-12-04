#!/usr/bin/env bash
# Usage: tools/version-probe/probe.sh <minecraft version> [--raw]
# Compiles the current sources against that Minecraft version and summarises what breaks.
# --raw skips renames.sed. Output: tools/version-probe/build/<version>.log and a summary on stdout.
set -euo pipefail
mc="${1:?minecraft version, e.g. 1.21.11}"
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
src="$here/build/probe-src"
rm -rf "$src"; mkdir -p "$src" "$here/build"
for layer in core platform common; do cp -r "$root/$layer/src/main/java" "$src/$layer"; done
if [ "${2:-}" != "--raw" ]; then
  find "$src" -name '*.java' -print0 | xargs -0 sed -i -E -f "$here/renames.sed"
fi
log="$here/build/$mc.log"
"$root/gradlew" -p "$here" compileJava "-Pmc=$mc" --console=plain > "$log" 2>&1 || true
(python "$here/errs.py" "$log" 40 2>/dev/null || python3 "$here/errs.py" "$log" 40)
