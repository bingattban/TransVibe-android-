#!/usr/bin/env bash
# Retry transient dispatch failures without repeating a successful merge.
set -euo pipefail
: "${GITHUB_REPOSITORY:?repository required}"
: "${MERGED_MAIN_SHA:?verified merge SHA required}"

main_matches() {
    local head
    head="$(gh api "repos/$GITHUB_REPOSITORY/branches/main" --jq .commit.sha)" || return 1
    [[ "$head" == "$MERGED_MAIN_SHA" ]]
}

build_exists() {
    local found
    found="$(gh run list -R "$GITHUB_REPOSITORY" --workflow android-ci.yml --branch main \
        --commit "$MERGED_MAIN_SHA" --limit 20 --json status,conclusion \
        --jq 'any(.[]; .status != "completed" or .conclusion == "success")')" || return 1
    [[ "$found" == true ]]
}

for attempt in 1 2 3; do
    if build_exists; then
        echo "Post-merge build already queued, running or successful for $MERGED_MAIN_SHA."
        exit 0
    fi
    if ! main_matches; then
        echo "::warning::Could not confirm main matches the verified merge SHA (attempt $attempt/3)."
    elif gh workflow run android-ci.yml -R "$GITHUB_REPOSITORY" --ref main; then
        echo "Post-merge build dispatch accepted for $MERGED_MAIN_SHA."
        exit 0
    else
        echo "::warning::Post-merge dispatch failed (attempt $attempt/3). Merge remains intact."
    fi
    if (( attempt < 3 )); then sleep "$((attempt * 15))"; fi
done
if build_exists; then exit 0; fi
echo "::error::Merge succeeded, but post-merge build could not be scheduled for $MERGED_MAIN_SHA."
exit 1
