#!/usr/bin/env bash
set -euo pipefail

usage() {
  echo "usage: $0 <service> <image> [rolling|canary|blue-green]" >&2
  echo "       $0 <service> reset" >&2
  exit 64
}

if [[ $# -lt 2 || $# -gt 3 ]]; then
  usage
fi

service=$1
image=$2
strategy=${3:-rolling}
if [[ $image == reset ]]; then
  strategy=reset
fi

canary="$service-canary"
namespace=pulsar
max_error_percent=${MAX_ERROR_PERCENT:-1}
prometheus=/api/v1/namespaces/observability/services/http:kube-prometheus-stack-prometheus:9090/proxy/api/v1/query
watch_seconds=${WATCH_SECONDS:-90}
read -ra canary_weights <<<"${CANARY_WEIGHTS:-10 25 50}"

in_namespace() {
  kubectl --namespace "$namespace" "$@"
}

set_canary_weight() {
  in_namespace get virtualservices --selector "app.kubernetes.io/name=$service" --output json |
    jq --argjson weight "$1" '
      .items[].spec.http[].route[] |=
        if .destination.subset == "canary" then .weight = $weight
        else .weight = 100 - $weight
        end' |
    in_namespace replace --filename - >/dev/null
  echo "$service: $1% of requests go to the canary"
}

start_canary() {
  in_namespace get deployment "$service" --output json |
    jq --arg name "$canary" --arg image "$image" '
      {
        apiVersion,
        kind,
        metadata: {name: $name, labels: .metadata.labels},
        spec: (
          .spec
          | .selector.matchLabels.track = "canary"
          | .template.metadata.labels.track = "canary"
          | .template.metadata.labels.version = "canary"
          | (.template.spec.containers[] | select(.name == "app") | .image) = $image
        )
      }' |
    in_namespace apply --filename -
  in_namespace rollout status "deployment/$canary" --timeout 5m
}

error_percent() {
  local requests query
  requests="istio_requests_total{reporter=\"destination\",destination_workload=\"$canary\",destination_workload_namespace=\"$namespace\""
  query="100 * (
      (sum(rate($requests,response_code=~\"5..\"}[${watch_seconds}s])) or vector(0))
      + (sum(rate($requests,grpc_response_status=~\"2|13|14\"}[${watch_seconds}s])) or vector(0))
    ) / sum(rate($requests}[${watch_seconds}s]))"
  kubectl get --raw "$prometheus?query=$(jq -rn --arg query "$query" '$query | @uri')" |
    jq --raw-output '.data.result[0].value[1] // "NaN"'
}

watch_canary() {
  local percent
  sleep "$watch_seconds"
  in_namespace rollout status "deployment/$canary" --timeout 10s
  percent=$(error_percent)
  if [[ $percent == NaN ]]; then
    echo "$service: no requests reached the canary, going back to the stable version" >&2
    return 1
  fi
  echo "$service: $percent% of canary requests failed"
  if ! jq --exit-status --null-input --argjson percent "$percent" --argjson limit "$max_error_percent" '$percent <= $limit' >/dev/null; then
    echo "$service: over the $max_error_percent% limit, going back to the stable version" >&2
    return 1
  fi
}

remove_canary() {
  set_canary_weight 0
  in_namespace delete deployment "$canary" --ignore-not-found
}

update_stable() {
  local previous
  previous=$(in_namespace get deployment "$service" \
    --output 'jsonpath={.spec.template.spec.containers[?(@.name=="app")].image}')
  in_namespace set image "deployment/$service" "app=$image"
  if ! in_namespace rollout status "deployment/$service" --timeout 10m; then
    if [[ $previous != "$image" ]]; then
      in_namespace rollout undo "deployment/$service"
    fi
    return 1
  fi
}

case $strategy in
  rolling)
    remove_canary
    update_stable
    ;;
  canary)
    trap remove_canary EXIT
    start_canary
    for weight in "${canary_weights[@]}"; do
      set_canary_weight "$weight"
      watch_canary
    done
    update_stable
    ;;
  blue-green)
    trap remove_canary EXIT
    start_canary
    set_canary_weight 100
    watch_canary
    update_stable
    ;;
  reset)
    remove_canary
    ;;
  *)
    usage
    ;;
esac
