#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 3 ]]; then
  echo "usage: $0 <registry> <service> <tag> [docker build options]" >&2
  exit 64
fi

service=$2
image="$1/$service:$3"
repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
shift 3

if [[ $service == web ]]; then
  docker build "$@" --tag "$image" "$repository/apps/web"
else
  docker build "$@" --build-arg "SERVICE=$service" --file "$repository/services/Dockerfile" --tag "$image" "$repository"
fi

"$repository/scripts/scan-image.sh" "$image"
docker push "$image"
