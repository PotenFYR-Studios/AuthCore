#!/usr/bin/env bash
set -euo pipefail

# Exercise the real guard against disposable copies, including a same-count substitution.
root=$PWD
fixture=$(mktemp -d)
workflow=.github/workflows/ci.yml
targets=test/docker/versions.json
files=(gradle.properties changelogs/changelog.md settings.gradle.kts
  src/main/java/in/potenfyr/authcore/AuthCoreServer.java "$workflow" "$targets")
cp --parents "${files[@]}" "$fixture/"
cd "$fixture"
cleanup() {
  rm -f -- "${files[@]}" result.log
  rmdir -p changelogs src/main/java/in/potenfyr/authcore .github/workflows test/docker
  cd "$root"
  rmdir "$fixture"
}
trap cleanup EXIT
guard="$root/.github/scripts/version-guard.sh"
bash "$guard"

reject() {
  local file=$1 edit=$2 reason=$3
  sed "$edit" "$root/$file" > "$file"
  if bash "$guard" > result.log 2>&1 || ! grep -Fq "$reason" result.log; then
    cat result.log
    echo "Unexpected guard result for $edit" >&2
    exit 1
  fi
  cp "$root/$file" "$file"
  echo "Rejected $edit"
}

reject "$workflow" 's/EXPECTED_JARS: [0-9]*/EXPECTED_JARS: 99/' 'EXPECTED_JARS does not match'
reject "$workflow" 's/variant: 26.3-forge$/variant: 26.4.1-forge/' 'CI build jobs disagree'
reject "$workflow" '/variant: 26.4.1-fabric$/d' 'CI build jobs disagree'
reject "$workflow" '/variant: 1.18.2-fabric$/p' 'CI build jobs disagree'
reject "$workflow" 's/-Pinclude2641//' 'Experimental builds must be PR-only'
reject "$workflow" 's/if: github.event_name == .pull_request./if: always()/' 'Experimental builds must be PR-only'
reject "$workflow" '/^  experimental:$/a\      - uses: actions/upload-artifact@v7' 'Experimental builds must be PR-only'
reject "$targets" 's/"experimental": true/"experimental": false/' 'Docker target groups disagree'
reject settings.gradle.kts '/if (providers.gradleProperty("include2641")/d' 'CI build jobs disagree'
