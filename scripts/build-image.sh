#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "usage: $0 <service> <tag>" >&2
  exit 64
fi

service=$1
image="registry.pulsar.local/pulsar/$service:$2"
repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)

if [[ $service == web ]]; then
  docker build --tag "$image" "$repository/apps/web"
else
  docker build --build-arg "SERVICE=$service" --file "$repository/services/Dockerfile" --tag "$image" "$repository"
fi

"$repository/scripts/scan-image.sh" "$image"
docker push "$image"
