#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

service=$1
image=$2
trivy=ghcr.io/aquasecurity/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36

if [[ $service == web ]]; then
  docker build --pull --no-cache-filter production --tag "$image" apps/web
else
  docker build --pull --no-cache-filter production --tag "$image" \
    --build-arg "SERVICE=$service" --file services/Dockerfile .
fi

docker run --rm \
  --volume /var/run/docker.sock:/var/run/docker.sock:ro \
  --volume trivy-cache:/root/.cache \
  "$trivy" image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 --no-progress "$image"
