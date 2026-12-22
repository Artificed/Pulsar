#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <cluster>" >&2
  exit 64
fi

kubectl kustomize "$(dirname "${BASH_SOURCE[0]}")/../kubernetes/clusters/$1" |
  kubectl patch --local --filename - --type merge --patch '{}' --output json |
  jq --compact-output .
