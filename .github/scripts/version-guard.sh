#!/usr/bin/env bash
# ============================================================================
# Version / metadata guard.
#
# Runs on every push and PR alongside the variant builds, so a release can never
# be blocked at the very last step by metadata that has drifted:
#   - gradle.properties mod.version has a matching "## [<version>]" changelog
#     section (the release notes are cut from that section)
#   - AuthCoreServer.MOD_VERSION (logged, shown in the panel, sent by the proxy
#     plugin annotation) equals mod.version
#   - no resource descriptor hardcodes a version that could go stale
#   - a version group without a CI matrix entry fails here, not silently later
# ============================================================================
set -euo pipefail

FAIL=0
fail() {
  echo "::error::$*"
  FAIL=1
}

VERSION=$(grep -E '^mod\.version=' gradle.properties | cut -d= -f2 | tr -d '[:space:]')
if [ -z "$VERSION" ]; then
  fail "mod.version is not set in gradle.properties"
  exit 1
fi
echo "mod.version           = $VERSION"

if ! printf '%s' "$VERSION" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+([.-][0-9A-Za-z.-]+)?$'; then
  fail "mod.version '$VERSION' is not a semver-like version (expected X.Y.Z[-suffix])"
fi

# --- changelog section (source of the release notes) -------------------------
if ! grep -qE "^## \[${VERSION//./\\.}\]" changelogs/changelog.md; then
  fail "changelogs/changelog.md has no '## [$VERSION]' section - the release would publish empty notes"
fi

# --- the version the mod reports at runtime ---------------------------------
MOD_CONST=$(grep -oE 'MOD_VERSION = "[^"]+"' src/main/java/in/potenfyr/authcore/AuthCoreServer.java |
  head -1 | sed -E 's/.*"([^"]+)"/\1/')
echo "AuthCoreServer        = ${MOD_CONST:-<missing>}"
if [ "$MOD_CONST" != "$VERSION" ]; then
  fail "AuthCoreServer.MOD_VERSION ($MOD_CONST) does not match mod.version ($VERSION)"
fi

# --- descriptors must not carry a hardcoded version -------------------------
# These are expanded from mod.version (Stonecraft metadata / processResources).
for FILE in src/main/resources/bungee.yml src/main/resources/velocity-plugin.json; do
  if [ -f "$FILE" ] && ! grep -q '@version@\|\${version}' "$FILE"; then
    # Not fatal for exotic loaders, but in this repo the descriptors are templated.
    fail "$FILE does not use a \${version} placeholder - it will drift from mod.version"
  fi
done

# Keep the job name in each row so an opt-in build cannot count as a release jar.
# Read the project's one-line mc(...) declarations, ignoring comments and the helper definition.
DECLARED=$(awk -F '"' '
  /^[[:space:]]*if \(providers.gradleProperty\("include2641"\).isPresent\) \{/ { opt = 1; next }
  /^[[:space:]]*}/ { opt = 0 }
  /^[[:space:]]*mc\("/ {
    sub(/\/\/.*/, "")
    for (i = 4; i < NF; i += 2)
      print (opt ? "experimental" : "build"), $2 "-" $i
  }
' settings.gradle.kts | sort)

WORKFLOW=.github/workflows/ci.yml
MATRIX=$(awk '
  /^  [a-zA-Z0-9_-]+:/ { job = $1; sub(/:$/, "", job); matrix = 0 }
  /^      matrix:/ { matrix = 1 }
  /^    steps:/ { matrix = 0 }
  matrix && $1 == "-" && $2 == "variant:" { print job, $3 }
' "$WORKFLOW" | sort)

EXPERIMENTAL=$(awk '/^  [a-zA-Z0-9_-]+:/ { active = ($1 == "experimental:") } active' "$WORKFLOW")
if ! grep -Fqx "    if: github.event_name == 'pull_request'" <<< "$EXPERIMENTAL" ||
   ! grep -Fq -- '-Pinclude2641' <<< "$EXPERIMENTAL" ||
   grep -Fq 'upload-artifact' <<< "$EXPERIMENTAL"; then
  fail "Experimental builds must be PR-only, opt in and never upload artifacts"
fi

# The Docker harness also distinguishes opt-in groups. Compare full lists, including duplicates.
TARGETS=$(jq -r '.groups[] | (if .experimental then "experimental" else "build" end)
  + " " + .build + "-" + .loaders[]' test/docker/versions.json | tr -d '\r' | sort)
if ! diff -u <(echo "$DECLARED") <(echo "$MATRIX"); then
  fail "Gradle variants and CI build jobs disagree"
fi
if ! diff -u <(echo "$DECLARED") <(echo "$TARGETS"); then
  fail "Gradle variants and Docker target groups disagree"
fi
if [ -z "$DECLARED" ] || [ -n "$(echo "$DECLARED" | cut -d' ' -f2 | sort | uniq -d)" ]; then
  fail "Missing or duplicate Gradle variants"
fi

# Only the default build job supplies jars to merge and release.
EXPECTED=$(sed -n 's/^ *EXPECTED_JARS: *\([0-9][0-9]*\) *$/\1/p' "$WORKFLOW")
ACTUAL=$(echo "$DECLARED" | awk '$1 == "build" { n++ } END { print n+0 }')
echo "EXPECTED_JARS         = $EXPECTED (release variants: $ACTUAL)"
if [ "$ACTUAL" -eq 0 ] || [ "$EXPECTED" != "$ACTUAL" ]; then
  fail "ci.yml EXPECTED_JARS does not match the $ACTUAL release variants"
fi

if [ "$FAIL" -ne 0 ]; then
  echo "Metadata guard FAILED"
  exit 1
fi
echo "Metadata guard passed."
