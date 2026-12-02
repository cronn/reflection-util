#!/usr/bin/env bash
set -euo pipefail

if [[ -z "${MAVEN_CENTRAL_USERNAME:-}" || -z "${MAVEN_CENTRAL_PASSWORD:-}" ]]; then
    cat >&2 <<'MSG'
MAVEN_CENTRAL_USERNAME and MAVEN_CENTRAL_PASSWORD must be set to a Central Portal user token.
Generate one at https://central.sonatype.com → View Account → Generate User Token.
MSG
    exit 1
fi

./gradlew --no-daemon clean build publishAggregationToCentralPortal
