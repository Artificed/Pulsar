#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <service>" >&2
  exit 64
fi

service=$1
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ $service == web ]]; then
  sources=(apps/web)
else
  sources=(
    .dockerignore
    proto
    services/Dockerfile
    services/build-logic
    services/contracts
    services/gradle
    services/gradle.properties
    services/gradlew
    services/settings.gradle
    "services/$service"
  )
fi

git log --max-count 1 --format=%H -- "${sources[@]}"
