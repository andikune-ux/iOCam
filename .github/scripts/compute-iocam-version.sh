#!/usr/bin/env bash
set -euo pipefail

ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT"

STATE_FILE=".versioning/iocam-version-state.json"
if [[ ! -f "$STATE_FILE" ]]; then
  echo "::error::Missing $STATE_FILE"
  exit 1
fi

BASE_MAJOR="$(python3 -c 'import json; print(json.load(open("'"$STATE_FILE"'"))["base_major"])')"
BASELINE_MONTH="$(python3 -c 'import json; print(json.load(open("'"$STATE_FILE"'"))["baseline_month"])')"
OVERHAUL_COUNT="$(python3 -c 'import json; print(json.load(open("'"$STATE_FILE"'"))["major_overhaul_count"])')"

TODAY="$(TZ=Asia/Jakarta date +%F)"
YEAR="${TODAY:0:4}"
MONTH="${TODAY:5:2}"
DAY=$((10#${TODAY:8:2}))
BASE_YEAR="${BASELINE_MONTH:0:4}"
BASE_MONTH="${BASELINE_MONTH:5:2}"
MONTH_DELTA=$(((10#$YEAR - 10#$BASE_YEAR) * 12 + 10#$MONTH - 10#$BASE_MONTH))
if (( MONTH_DELTA < 0 )); then
  echo "::error::Jakarta month is earlier than the stored version baseline."
  exit 1
fi
MAJOR=$((BASE_MAJOR + MONTH_DELTA + OVERHAUL_COUNT))

SOURCE_SHA="${IOCAM_SOURCE_SHA:-${GITHUB_SHA:-$(git rev-parse HEAD)}}"
git rev-parse --verify "$SOURCE_SHA^{commit}" >/dev/null
git fetch --tags --force origin

COMMIT_ORDINAL="$(git rev-list --count "$SOURCE_SHA")"
if (( COMMIT_ORDINAL < 1 || COMMIT_ORDINAL > 99999 )); then
  echo "::error::Commit ordinal outside supported range: $COMMIT_ORDINAL"
  exit 1
fi

parse_tag() {
  local tag="$1"
  if [[ "$tag" =~ ^une-dev-v\.([0-9]+)\.([0-9]+)\.([0-9]+)$ ]]; then
    printf '%s %s %s\n' "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}" "${BASH_REMATCH[3]}"
  fi
}

EXISTING_TAG=""
while IFS= read -r candidate; do
  [[ -n "$candidate" ]] || continue
  if parse_tag "$candidate" >/dev/null; then
    EXISTING_TAG="$candidate"
  fi
done < <(git tag --points-at "$SOURCE_SHA")

HIGHEST_TAG=""
while IFS= read -r candidate; do
  [[ -n "$candidate" ]] || continue
  if parse_tag "$candidate" >/dev/null; then
    HIGHEST_TAG="$candidate"
  fi
done < <(git tag --list 'une-dev-v.*' | sort -V)

if [[ -n "$EXISTING_TAG" ]]; then
  read -r TAG_MAJOR TAG_DAY ORDINAL <<< "$(parse_tag "$EXISTING_TAG")"
  if [[ -n "$HIGHEST_TAG" ]]; then
    read -r HIGH_MAJOR HIGH_DAY HIGH_ORDINAL <<< "$(parse_tag "$HIGHEST_TAG")"
    if (( TAG_MAJOR < HIGH_MAJOR || (TAG_MAJOR == HIGH_MAJOR && TAG_DAY < HIGH_DAY) || (TAG_MAJOR == HIGH_MAJOR && TAG_DAY == HIGH_DAY && ORDINAL < HIGH_ORDINAL) )); then
      echo "::error::Existing source tag $EXISTING_TAG is older than latest published tag $HIGHEST_TAG."
      exit 1
    fi
  fi
  TAG="$EXISTING_TAG"
  TAG_EPOCH="$(git for-each-ref --format='%(creatordate:unix)' "refs/tags/$TAG")"
  VERSION_DATE="$(TZ=Asia/Jakarta date -d "@$TAG_EPOCH" +%F)"
  VERSION_DAY_OF_YEAR="$(TZ=Asia/Jakarta date -d "$VERSION_DATE" +%j)"
  TAG_MAJOR="$TAG_MAJOR"
  TAG_DAY="$TAG_DAY"
else
  ORDINAL="$COMMIT_ORDINAL"
  if [[ -n "$HIGHEST_TAG" ]]; then
    read -r HIGH_MAJOR HIGH_DAY HIGH_ORDINAL <<< "$(parse_tag "$HIGHEST_TAG")"
    if (( MAJOR < HIGH_MAJOR || (MAJOR == HIGH_MAJOR && DAY < HIGH_DAY) )); then
      echo "::error::Calculated version prefix $MAJOR.$DAY is behind latest published version $HIGHEST_TAG."
      exit 1
    elif (( MAJOR == HIGH_MAJOR && DAY == HIGH_DAY )); then
      ORDINAL=$((ORDINAL > HIGH_ORDINAL ? ORDINAL : HIGH_ORDINAL + 1))
    fi
  fi
  if (( ORDINAL < 1 || ORDINAL > 99999 )); then
    echo "::error::Version ordinal outside supported range: $ORDINAL"
    exit 1
  fi
  TAG_MAJOR="$MAJOR"
  TAG_DAY="$DAY"
  TAG="une-dev-v.$MAJOR.$DAY.$ORDINAL"
  VERSION_DAY_OF_YEAR="$(TZ=Asia/Jakarta date -d "$TODAY" +%j)"
fi

VERSION_CODE=$((TAG_MAJOR * 50000000 + VERSION_DAY_OF_YEAR * 100000 + ORDINAL))
VERSION_NAME="une-dev v.$TAG_MAJOR.$TAG_DAY.$ORDINAL"

{
  echo "IOCAM_VERSION_NAME=$VERSION_NAME"
  echo "IOCAM_VERSION_CODE=$VERSION_CODE"
  echo "IOCAM_VERSION_TAG=$TAG"
  echo "IOCAM_SOURCE_SHA=$SOURCE_SHA"
} >> "$GITHUB_ENV"

{
  echo "version_name=$VERSION_NAME"
  echo "version_code=$VERSION_CODE"
  echo "tag_name=$TAG"
  echo "source_sha=$SOURCE_SHA"
} >> "$GITHUB_OUTPUT"

echo "iOCam version: $VERSION_NAME"
echo "versionCode: $VERSION_CODE"
echo "source: $SOURCE_SHA"
