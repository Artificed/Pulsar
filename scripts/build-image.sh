#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 2 ]]; then
  echo "usage: $0 <service> <image> [docker build options]" >&2
  exit 64
fi

service=$1
image=$2
repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
shift 2
set -- --pull --no-cache-filter production "$@"

if [[ $service == web ]]; then
  docker build "$@" --tag "$image" "$repository/apps/web"
else
  docker build "$@" --build-arg "SERVICE=$service" --file "$repository/services/Dockerfile" --tag "$image" "$repository"
fi

"$repository/scripts/scan-image.sh" "$image"
