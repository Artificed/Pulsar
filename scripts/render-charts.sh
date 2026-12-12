#!/usr/bin/env bash
set -euo pipefail

platform=$(cd "$(dirname "${BASH_SOURCE[0]}")/../kubernetes/platform" && pwd)

yq --output-format json '.cluster_releases + .service_releases' "$platform/releases.yaml" |
  jq --compact-output '.[]' |
  while read -r release; do
    field() { jq --raw-output ".$1 // empty" <<<"$release"; }

    arguments=("$(field name)" "$(field chart)" --version "$(field version)" --namespace "$(field namespace)" --kube-version 1.36.8)
    if [[ -n $(field repo) ]]; then
      arguments+=(--repo "$(field repo)")
    fi
    if [[ -n $(field values) ]]; then
      arguments+=(--values "$platform/$(field values)")
    fi

    helm template "${arguments[@]}" >/dev/null
    echo "$(field name) $(field version)"
  done
