#!/usr/bin/env bash
# Retry only an explicitly identified HTTP 429 Gradle dependency fetch failure.
# Never convert a failed test or build to success; never skip any task.
set -euo pipefail
if (( $# == 0 )); then
    echo "Usage: retry_gradle_resolution.sh command [args...]" >&2
    exit 2
fi
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
delays=(15 30 60)
for attempt in 0 1 2 3; do
    if "$@" 2>&1 | tee "$log"; then
        exit 0
    else
        codes=("${PIPESTATUS[@]}")
    fi
    status="${codes[0]}"
    if (( codes[1] != 0 )); then
        echo "Failed to capture Gradle output; refusing retry" >&2
        exit "${codes[1]}"
    fi
    # Match the actual Gradle transport failure, not a generic 429 number.
    if (( attempt == 3 )) || ! grep -Eq 'Could not (GET|HEAD).*Received status code 429 from server' "$log"; then
        exit "$status"
    fi
    echo "::warning::Gradle dependency server rate-limited the request (HTTP 429); retry $((attempt + 1))/3 after ${delays[attempt]}s."
    sleep "${delays[attempt]}"
done
