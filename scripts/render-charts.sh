#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

cluster=$1
kubernetes=$2

kubectl kustomize "kubernetes/clusters/$cluster" |
  yq --no-doc '
    select(.kind == "Application") | .spec.sources[] | select(has("chart"))
    | .helm.releaseName + " " + .chart + " --repo " + .repoURL + " --version " + .targetRevision
      + " " + (.helm.valueFiles // [] | map(sub("[$]values/", "--values ")) | join(" "))
  ' |
  sed 's|karpenter --repo public.ecr.aws/karpenter|oci://public.ecr.aws/karpenter/karpenter|' |
  while read -r -a chart; do
    echo "${chart[0]}"
    helm template "${chart[@]}" --kube-version "$kubernetes" >/dev/null
  done
