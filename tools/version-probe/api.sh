#!/usr/bin/env bash
# Usage: tools/version-probe/api.sh <fully.qualified.Class> [grep pattern]
# Lists the public API of a class in the 1.21.11 (Mojang mapped) jar the version project built against.
here="$(cd "$(dirname "$0")" && pwd)"
jar="$(ls -t "$here"/../../.gradle/loom-cache/minecraftMaven/net/minecraft/*/1.21.11-loom*/*.jar | head -1)"
javap -cp "$jar" -public "$1" | { if [ -n "$2" ]; then grep -iE "$2"; else cat; fi; }
