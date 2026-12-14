#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <image tag for services that are not deployed yet>" >&2
  exit 64
fi

default_tag=$1
overlays=$(cd "$(dirname "${BASH_SOURCE[0]}")/../kubernetes/apps/overlays" && pwd)
live=$(mktemp -d "$overlays/live.XXXXXX")
trap 'rm -rf "$live"' EXIT

live_tag() {
  local image
  image=$(kubectl --namespace pulsar get deployment "$1" --ignore-not-found \
    --output 'jsonpath={.spec.template.spec.containers[?(@.name=="app")].image}') || return 1
  if [[ -n $image ]]; then
    echo "${image##*:}"
  else
    echo "$default_tag"
  fi
}

cat >"$live/kustomization.yaml" <<YAML
apiVersion: kustomize.config.k8s.io/v1beta1
kind: Kustomization
resources:
  - ../production
images:
YAML

for service in auth-service booking-service event-service user-service web; do
  tag=$(live_tag "$service")
  cat >>"$live/kustomization.yaml" <<YAML
  - name: registry.pulsar.local/pulsar/$service
    newTag: "$tag"
YAML
done

kubectl apply --kustomize "$live"
