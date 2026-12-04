#!/usr/bin/env bash
# Retry transient Maven Central rate limiting, never suppress Gradle failures.
set -uo pipefail
if (( $# == 0 )); then
    echo 'Usage: gradle-ci.sh COMMAND [ARG...]' >&2
    exit 2
fi
log=$(mktemp) || exit 1
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
    "$@" 2>&1 | tee "$log"
    statuses=("${PIPESTATUS[@]}")
    if (( statuses[1] != 0 )); then exit "${statuses[1]}"; fi
    status=${statuses[0]}
    if (( status == 0 )); then exit 0; fi
    if (( attempt == 3 )) || ! grep -Eq '(repo\.maven\.apache\.org|repo1\.maven\.org)/.*Received status code 429 from server' "$log"; then
        exit "$status"
    fi
    delay=$((attempt * 60))
    # Retry only on an explicit Central 429, using its alternate official
    # HTTPS endpoint, then return to the default if that too is rate limited.
    if [[ ${ASTERION_CENTRAL_ENDPOINT:-} == repo1 ]]; then
        unset ASTERION_CENTRAL_ENDPOINT
    else
        export ASTERION_CENTRAL_ENDPOINT=repo1
    fi
    echo "Maven Central rate limited dependency resolution; retrying official endpoint ${ASTERION_CENTRAL_ENDPOINT:-default} in ${delay}s (attempt $((attempt + 1))/3)." >&2
    sleep "$delay" || exit $?
done
