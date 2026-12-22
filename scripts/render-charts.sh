#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "usage: $0 <cluster> <kubernetes version>" >&2
  exit 64
fi

repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cache=$(helm env HELM_REPOSITORY_CACHE)
kubernetes=$2

charts=$("$repository/scripts/applications.sh" "$1" | jq --raw-output --arg repository "$repository" '
  select(.kind == "Application")
  | . as $application
  | (.spec.sources // [.spec.source])[]
  | select(.chart)
  | [.helm.releaseName // $application.metadata.name, .chart, .targetRevision, .repoURL,
      "--namespace", $application.spec.destination.namespace]
    + [.helm.valueFiles[]? | "--values", $repository + ltrimstr("$values")]
  | @tsv
')

render() {
  local release=$1 chart=$2 version=$3 url=$4 error source
  shift 4
  if [[ -f $cache/$chart-$version.tgz ]]; then
    source=("$cache/$chart-$version.tgz")
  elif [[ $url == *://* ]]; then
    source=("$chart" --repo "$url" --version "$version")
  else
    source=("oci://$url/$chart" --version "$version")
  fi
  if ! error=$(helm template "$release" "${source[@]}" "$@" --kube-version "$kubernetes" 2>&1 >/dev/null); then
    echo "$release $version doesn't render on Kubernetes $kubernetes. $error" >&2
    return 1
  fi
  echo "$release $version"
}

renders=()
while IFS=$'\t' read -r -a chart; do
  while (($(jobs -pr | wc -l) >= 8)); do
    sleep 0.1
  done
  render "${chart[@]}" &
  renders+=("$!")
done <<<"$charts"

failed=0
for pid in "${renders[@]}"; do
  wait "$pid" || failed=1
done
exit "$failed"
