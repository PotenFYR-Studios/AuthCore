#!/usr/bin/env bash
# Publish every release jar as its own Modrinth version listing.
#
# Rebuilds of the same version create the new listings first, then delete the old ones
# and refresh the per-jar Modrinth links in README.md. This preserves the GitHub release
# staging flow: if any upload fails, the old listings are left untouched.
set -euo pipefail

VER="${VER:?VER is required}"
PROJECT="${MODRINTH_PROJECT:-authcore}"
API="${MODRINTH_API:-https://api.modrinth.com/v2}"
RELEASE_DIR="${RELEASE_DIR:-release}"
NOTES_FILE="${NOTES_FILE:-release-notes.md}"
README_PATH="${README_PATH:-README.md}"
USER_AGENT="PotenFYR-Studios/AuthCore-${VER} (release publishing)"
DRY_RUN="${DRY_RUN:-0}"

if [ -z "${MODRINTH_TOKEN:-}" ]; then
  echo "MODRINTH_TOKEN not set - skipping Modrinth publishing."
  exit 0
fi

if [ ! -d "$RELEASE_DIR" ]; then
  echo "Release directory not found: $RELEASE_DIR" >&2
  exit 1
fi
if [ ! -f "$NOTES_FILE" ]; then
  echo "Release notes file not found: $NOTES_FILE" >&2
  exit 1
fi

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
MAP_FILE="$WORK_DIR/modrinth-ids.tsv"
: > "$MAP_FILE"

# Verbatim copy of the release notes extracted for the GitHub release.
NOTES="$(cat "$NOTES_FILE")"

# label|loaders-json|game-versions-json|version-type|dependencies-json|java
metadata_for() {
  case "$1" in
    authcore-1.16.5-forge)
      printf '%s' 'Forge 1.16.5|["forge"]|["1.16.5"]|beta|[]|17' ;;
    authcore-1.16-1.18-fabric)
      printf '%s' 'Fabric 1.16–1.18.2|["fabric"]|["1.16","1.16.1","1.16.2","1.16.3","1.16.4","1.16.5","1.17","1.17.1","1.18","1.18.1","1.18.2"]|release|[{"project_id":"P7dR8mSH","dependency_type":"optional"}]|17' ;;
    authcore-1.16-1.18-forge)
      printf '%s' 'Forge 1.17.1–1.18.2|["forge"]|["1.17.1","1.18","1.18.1","1.18.2"]|release|[]|17' ;;
    authcore-1.19-1.20-fabric)
      printf '%s' 'Fabric 1.19–1.20.1|["fabric"]|["1.19","1.19.1","1.19.2","1.19.3","1.19.4","1.20","1.20.1"]|release|[{"project_id":"P7dR8mSH","dependency_type":"optional"}]|17' ;;
    authcore-1.19-1.20-forge)
      printf '%s' 'Forge 1.19–1.20.1|["forge"]|["1.19","1.19.1","1.19.2","1.19.3","1.19.4","1.20","1.20.1"]|release|[]|17' ;;
    authcore-1.20.2-1.20.4-forge)
      printf '%s' 'Forge 1.20.2–1.20.4|["forge"]|["1.20.2","1.20.3","1.20.4"]|release|[]|17' ;;
    authcore-1.20.2-1.21-fabric)
      printf '%s' 'Fabric 1.20.2–1.21.11|["fabric"]|["1.20.2","1.20.3","1.20.4","1.20.5","1.20.6","1.21","1.21.1","1.21.2","1.21.3","1.21.4","1.21.5","1.21.6","1.21.7","1.21.8","1.21.9","1.21.10","1.21.11"]|release|[{"project_id":"P7dR8mSH","dependency_type":"optional"}]|21' ;;
    authcore-1.20.2-1.21-neoforge)
      printf '%s' 'NeoForge 1.20.2–1.21.11|["neoforge"]|["1.20.2","1.20.3","1.20.4","1.20.5","1.20.6","1.21","1.21.1","1.21.2","1.21.3","1.21.4","1.21.5","1.21.6","1.21.7","1.21.8","1.21.9","1.21.10","1.21.11"]|release|[]|21' ;;
    authcore-1.20.6-1.21-forge)
      printf '%s' 'Forge 1.20.6–1.21.11|["forge"]|["1.20.6","1.21","1.21.1","1.21.3","1.21.4","1.21.5","1.21.6","1.21.7","1.21.8","1.21.9","1.21.10","1.21.11"]|release|[]|21' ;;
    authcore-26.1-26.3-fabric)
      printf '%s' 'Fabric 26.1–26.3|["fabric"]|["26.1","26.1.1","26.1.2","26.2","26.3"]|release|[{"project_id":"P7dR8mSH","dependency_type":"optional"}]|25' ;;
    authcore-26.1-26.3-forge)
      printf '%s' 'Forge 26.1–26.3|["forge"]|["26.1","26.1.1","26.1.2","26.2","26.3"]|release|[]|25' ;;
    authcore-26.1-26.3-neoforge)
      printf '%s' 'NeoForge 26.1–26.3|["neoforge"]|["26.1","26.1.1","26.1.2","26.2","26.3"]|release|[]|25' ;;
    authcore-26.4.1-fabric)
      printf '%s' 'Fabric 26.4–26.4.1|["fabric"]|["26.4","26.4.1"]|beta|[{"project_id":"P7dR8mSH","dependency_type":"optional"}]|25' ;;
    authcore-26.4.1-forge)
      printf '%s' 'Forge 26.4–26.4.1|["forge"]|["26.4","26.4.1"]|beta|[]|25' ;;
    authcore-26.4.1-neoforge)
      printf '%s' 'NeoForge 26.4–26.4.1|["neoforge"]|["26.4","26.4.1"]|beta|[]|25' ;;
    *)
      return 1 ;;
  esac
}

shopt -s nullglob
JARS=("$RELEASE_DIR"/authcore-*-"$VER".jar)
if [ "${#JARS[@]}" -ne 15 ]; then
  echo "Expected 15 release jars for $VER, found ${#JARS[@]}" >&2
  exit 1
fi

echo "Resolving Modrinth project $PROJECT..."
PROJECT_FILE="$WORK_DIR/project.json"
curl -fsS -H "User-Agent: $USER_AGENT" "$API/project/$PROJECT" > "$PROJECT_FILE"
PROJECT_ID="$(jq -r '.id // empty' "$PROJECT_FILE")"
if [ -z "$PROJECT_ID" ]; then
  echo "Could not resolve Modrinth project id for $PROJECT" >&2
  exit 1
fi

echo "Fetching existing Modrinth versions for $PROJECT ($PROJECT_ID)..."
EXISTING_FILE="$WORK_DIR/existing.json"
curl -fsS -H "User-Agent: $USER_AGENT" "$API/project/$PROJECT/version" > "$EXISTING_FILE"

CREATED_IDS_FILE="$WORK_DIR/new-ids.txt"
: > "$CREATED_IDS_FILE"

for JAR in "${JARS[@]}"; do
  JAR_NAME="$(basename "$JAR")"
  STEM="${JAR_NAME%-"$VER".jar}"
  if ! META="$(metadata_for "$STEM")"; then
    echo "No Modrinth metadata mapping for $JAR_NAME" >&2
    exit 1
  fi
  IFS='|' read -r LABEL LOADERS GAMES VERSION_TYPE DEPENDENCIES JAVA <<< "$META"

  FULL_CHANGELOG_LINK="[Full changelog](https://github.com/PotenFYR-Studios/AuthCore/blob/master/changelogs/changelog.md)"
  CHANGELOG="**${LABEL} · Java ${JAVA}**

${NOTES}

${FULL_CHANGELOG_LINK}"
  # Modrinth limits the changelog field to 65536 characters. The full 1.0.3 section is much
  # longer, so keep the newest entries concise and always preserve the full-changelog link.
  if [ "${#CHANGELOG}" -gt 21000 ]; then
    CHANGELOG="${CHANGELOG:0:19000}"
    CHANGELOG="${CHANGELOG%$'\n'*}"
    CHANGELOG="${CHANGELOG}

... release notes truncated; see the full changelog link below.

${FULL_CHANGELOG_LINK}"
  fi

  DATA="$(jq -cn \
    --arg project_id "$PROJECT_ID" \
    --arg name "AuthCore ${VER} | ${LABEL}" \
    --arg version_number "$VER" \
    --arg changelog "$CHANGELOG" \
    --argjson dependencies "$DEPENDENCIES" \
    --argjson game_versions "$GAMES" \
    --arg version_type "$VERSION_TYPE" \
    --argjson loaders "$LOADERS" \
    '{project_id:$project_id,name:$name,version_number:$version_number,changelog:$changelog,dependencies:$dependencies,game_versions:$game_versions,version_type:$version_type,loaders:$loaders,featured:false,file_parts:["file"],primary_file:"file"}')"

  if [ "$DRY_RUN" = "1" ]; then
    echo "DRY RUN create $JAR_NAME -> $(jq -r '.name' <<< "$DATA")"
    printf '%s\tDRY%s\n' "$JAR_NAME" "${JAR_NAME##*-}" >> "$MAP_FILE"
    continue
  fi

  echo "Uploading $JAR_NAME to Modrinth..."
  RESPONSE="$(curl -sS -X POST "$API/version" \
    -H "Authorization: $MODRINTH_TOKEN" \
    -H "User-Agent: $USER_AGENT" \
    --form-string "data=$DATA" \
    -F "file=@$JAR;filename=$JAR_NAME")"
  NEW_ID="$(printf '%s' "$RESPONSE" | jq -r '.id // empty' 2>/dev/null || true)"
  if [ -z "$NEW_ID" ]; then
    echo "Modrinth upload failed for $JAR_NAME:" >&2
    printf '%s\n' "$RESPONSE" >&2
    exit 1
  fi
  echo "  created version $NEW_ID"
  printf '%s\t%s\n' "$JAR_NAME" "$NEW_ID" >> "$MAP_FILE"
  printf '%s\n' "$NEW_ID" >> "$CREATED_IDS_FILE"
done

if [ "$DRY_RUN" = "1" ]; then
  echo "DRY RUN complete. Would delete existing $VER listings:"
  jq -r --arg ver "$VER" '.[] | select(.version_number == $ver) | "  \(.id) \(.files[0].filename // "")"' "$EXISTING_FILE"
  exit 0
fi

# Delete previous listings of this version only after every new upload succeeded.
echo "Removing previous Modrinth listings for $VER..."
while IFS=$'\t' read -r OLD_ID OLD_VERSION; do
  [ -n "$OLD_ID" ] || continue
  if [ "$OLD_VERSION" != "$VER" ]; then
    continue
  fi
  if grep -qx "$OLD_ID" "$CREATED_IDS_FILE"; then
    continue
  fi
  echo "  deleting old version $OLD_ID"
  curl -fsS -X DELETE "$API/version/$OLD_ID" \
    -H "Authorization: $MODRINTH_TOKEN" \
    -H "User-Agent: $USER_AGENT" > /dev/null
done < <(jq -r '.[] | "\(.id)\t\(.version_number)"' "$EXISTING_FILE")

if [ -f "$README_PATH" ]; then
  python3 - "$MAP_FILE" "$README_PATH" <<'PY'
import re
import sys

mapping_file, readme_path = sys.argv[1], sys.argv[2]
with open(mapping_file, encoding="utf-8") as handle:
    mapping = [line.strip().split("\t", 1) for line in handle if line.strip()]

with open(readme_path, encoding="utf-8") as handle:
    text = handle.read()

changed = 0
for filename, version_id in mapping:
    pattern = re.compile(
        r"(\[`" + re.escape(filename) + r"`\]\(https://modrinth\.com/mod/authcore/version/)[A-Za-z0-9]{8}(\))"
    )
    text, count = pattern.subn(lambda match: match.group(1) + version_id + match.group(2), text)
    if count:
        changed += count
    else:
        print(f"warning: README Modrinth link not found for {filename}", file=sys.stderr)

with open(readme_path, "w", encoding="utf-8", newline="") as handle:
    handle.write(text)
print(f"Updated {changed} Modrinth links in {readme_path}.")
PY
fi

echo "Modrinth publishing complete for $VER."
