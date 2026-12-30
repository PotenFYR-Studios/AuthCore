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

# The shared 1.21.11 job must still select the correct jar for each loader.
plan=$(bash "$root/test/docker/run-tests.sh" --list --all)
[ "$(wc -l <<< "$plan")" -eq 100 ]
[ "$(cut -d'|' -f1,3 <<< "$plan" | sort -u | wc -l)" -eq 100 ]
[ "$(cut -d'|' -f1 <<< "$plan" | sort -u | wc -l)" -eq 42 ]
grep -Fq '1.16.5|1.16.5|forge|17|1.16.5-36.2.42|authcore-1.16.5-forge-*.jar' <<< "$plan"
for mc in 1.17.1 1.18 1.18.1; do
  grep -Fq "$mc|1.16-1.18|forge|17|$mc-" <<< "$plan"
done
grep -Fq "1.19|1.19-1.20|forge|17|1.19-" <<< "$plan"
for loader in fabric forge neoforge; do
  range=1.20.2-1.21
  if [ "$loader" = forge ]; then range=1.20.6-1.21; fi
  grep -F "1.21.11|1.20.2-1.21|$loader|21|" <<< "$plan" | grep -Fq "|authcore-$range-$loader-*.jar"
  grep -Fq "26.4|26.4.1|$loader|25|" <<< "$plan"
done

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
reject "$workflow" '/- group: 26.4.1$/d' 'Docker ranges and CI host tests disagree'
reject "$targets" 's/"build": "26.4.1"/"build": "26.3"/' 'Docker target groups disagree'
reject settings.gradle.kts '/mc("26.4.1"/d' 'CI build jobs disagree'
