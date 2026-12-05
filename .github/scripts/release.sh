#!/usr/bin/env bash
# Release helper for .github/workflows/release.yml. Run from the repository root.
#
#   release.sh check <tag>             the tag must equal mod_version
#   release.sh collect <tag> <folder>  copy the four release jars to <folder>/jars and write <folder>/notes.md
#
# collect expects `./gradlew build` to have run.
set -euo pipefail

fail() {
    echo "::error::$1" >&2
    exit 1
}

property() {
    sed -n "s/^$1=//p" gradle.properties | tr -d '\r'
}

check() {
    local version
    version=$(property mod_version)
    [ "$1" = "$version" ] ||
        fail "Tag '$1' does not match mod_version '$version' in gradle.properties. Tag the commit that sets that version."
}

# The changelog section whose heading names this version, without the heading itself.
changelog() {
    awk -v name="\`$1\`" '
        /^## / { inside = index($0, name) > 0; next }
        inside
    ' changelog.md > "$2"
    if ! grep -q '[^[:space:]]' "$2"; then
        echo "::warning::changelog.md has no section for $1."
        echo "No changelog entry for $1." > "$2"
    fi
}

collect() {
    local tag=$1 out=$2 base addon jar
    check "$tag"
    base=$(property archives_base_name)
    addon=$(property kotlin_addon_version)

    mkdir -p "$out/jars"
    for jar in \
        "$base-fabric-$tag.jar" \
        "$base-neoforge-$tag.jar" \
        "$base-Kotlin-fabric-$addon.jar" \
        "$base-Kotlin-neoforge-$addon.jar"; do
        [ -f "build/libs/$jar" ] || fail "build/libs/$jar was not built."
        cp "build/libs/$jar" "$out/jars/"
    done

    changelog "$tag" "$out/notes.md"

    cat >> "$out/notes.md" <<EOF

## Downloads
    - \`$base-fabric-…\` or \`$base-neoforge-…\`: the mod. Pick your loader. Fabric also needs
  Fabric API; no config library is needed.
- \`$base-Kotlin-…\`: optional, only for Kotlin (\`.kts\`) scripts. Pick the same loader. Version $addon.
EOF
}

case "${1:-}" in
    check) check "${2:?tag}" ;;
    collect) collect "${2:?tag}" "${3:?output folder}" ;;
    changelog) changelog "${2:?tag}" "${3:?output file}" ;;
    *) fail "Usage: release.sh check <tag> | collect <tag> <folder> | changelog <tag> <file>" ;;
esac
