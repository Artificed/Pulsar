#!/usr/bin/env bash
set -euo pipefail

repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)

for application in "$repository"/kubernetes/argocd/applications/*.yaml; do
  chart=$(yq --output-format json '.spec.sources[0] // {}' "$application")
  field() { jq --raw-output ".$1 // empty" <<<"$chart"; }

  if [[ -z $(field chart) ]]; then
    continue
  fi

  arguments=("$(field helm.releaseName)" "$(field chart)" --repo "$(field repoURL)" --version "$(field targetRevision)"
    --namespace "$(yq '.spec.destination.namespace' "$application")" --kube-version 1.36.8)
  while read -r values; do
    arguments+=(--values "${values/\$values/$repository}")
  done < <(jq --raw-output '.helm.valueFiles // [] | .[]' <<<"$chart")

  helm template "${arguments[@]}" >/dev/null
  echo "$(field helm.releaseName) $(field targetRevision)"
done
