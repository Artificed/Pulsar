#!/usr/bin/env bash
# shellcheck disable=SC2317,SC2329
set -euo pipefail

if [[ $# -ne 0 ]]; then
  echo "usage: $0" >&2
  exit 64
fi

repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cluster=pulsar
overlay=kubernetes/apps/overlays/eks/kustomization.yaml
states='
  def settled:
    .metadata.annotations["argocd.argoproj.io/refresh"] == null
    and .operation == null
    and .status.health.status == "Healthy"
    and (.status.sync.status == "Synced"
      or (.status.sync.status == "OutOfSync" and .status.operationState.phase == "Succeeded"));
  def up: settled and .status.sync.status == "Synced";'

export AWS_PAGER="" AWS_REGION=ap-southeast-3 KUBECONFIG="$HOME/.kube/pulsar-eks"

cluster_terraform() {
  terraform -chdir="$repository/infrastructure/terraform/environments/eks/cluster" "$@"
}

public_address() {
  local address octet='(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])'
  address=$(curl --fail --silent --show-error --ipv4 --max-time 10 https://checkip.amazonaws.com) || return 1
  [[ $address =~ ^$octet(\.$octet){3}$ ]] || return 1
  echo "$address"
}

check_images() {
  local url revision released unreleased
  read -r url revision < <(jq --raw-output '
    select(.kind == "Application" and .metadata.name == "root") | .spec.source | "\(.repoURL) \(.targetRevision)"
  ' <<<"$applications")
  if ! GIT_TERMINAL_PROMPT=0 git -C "$repository" -c credential.helper= fetch --quiet "$url" "$revision"; then
    echo "Couldn't read $url without logging in, which is how Argo CD reads it." >&2
    exit 1
  fi
  if ! released=$(git -C "$repository" show "FETCH_HEAD:$overlay" 2>/dev/null); then
    echo "Argo CD installs what's on the $revision branch on GitHub, and $overlay isn't there yet." >&2
    exit 1
  fi
  images=$(awk '$2 == "name:" { name = $3 } $1 == "newTag:" { print name, $2 }' <<<"$released")
  unreleased=$(awk '$2 == "set-by-pipeline" { print $1 }' <<<"$images")
  if [[ -n $unreleased ]]; then
    echo "The pipeline has to release these services for EKS first: ${unreleased//$'\n'/, }." >&2
    echo "Set the repository variable DEPLOY_EKS to true and the secret AWS_ACCOUNT_ID to the account number, then run the Pipeline workflow on $revision." >&2
    exit 1
  fi
}

parameter() {
  aws ssm get-parameter --name "/$cluster/$1" --query Parameter.Value --output text
}

read_settings() {
  local account
  account=$(aws sts get-caller-identity --query Account --output text)
  if ! domain=$(parameter domain) || ! backup_bucket=$(parameter backup-bucket); then
    echo "Couldn't read /$cluster/domain and /$cluster/backup-bucket from Parameter Store in account $account. The foundation creates them, see docs/eks.md. If it's in another account, log in to that one first." >&2
    exit 1
  fi
  host=app.$domain
  app=https://$host
  registry=$account.dkr.ecr.$AWS_REGION.amazonaws.com
}

check_registry() {
  local service tag missing=""
  while read -r service tag; do
    if ! aws ecr describe-images --repository-name "$cluster/$service" --image-ids "imageTag=$tag" >/dev/null; then
      missing+="${missing:+, }$service"
    fi
  done <<<"$images"
  if [[ -n $missing ]]; then
    echo "The images of these services aren't in ECR: $missing." >&2
    echo "Run the Pipeline workflow from the Actions tab on GitHub to build them again." >&2
    exit 1
  fi
}

check_domain() {
  local zone servers
  zone=$(aws route53 list-hosted-zones-by-name --dns-name "$domain" --output json |
    jq --raw-output --arg name "$domain." '.HostedZones[] | select(.Name == $name) | .Id')
  if [[ -z $zone ]]; then
    echo "Route 53 doesn't have a zone for $domain. The foundation creates it, see docs/eks.md." >&2
    exit 1
  fi
  if [[ $zone == *$'\n'* ]]; then
    echo "Route 53 has more than one zone for $domain: ${zone//$'\n'/, }. Delete the one without the tag Project=$cluster, or use a subdomain in the foundation if something else needs it." >&2
    exit 1
  fi
  servers=$(aws route53 get-hosted-zone --id "$zone" --output json | jq --raw-output '.DelegationSet.NameServers[]' | sort)
  if [[ $(dig +short NS "$domain" | sed 's/\.$//' | sort) != "$servers" ]]; then
    echo "The provider of the domain needs exactly these NS records for $domain, and new ones can take ten minutes to show up:" >&2
    echo "$servers" >&2
    exit 1
  fi
}

allow_this_address() {
  local address
  [[ -z ${TF_VAR_admin_cidrs:-} ]] || return 0
  if ! address=$(public_address); then
    echo "Couldn't find out the public address of this computer. Set it by hand and try again:" >&2
    echo "  export TF_VAR_admin_cidrs='[\"203.0.113.7/32\"]'" >&2
    exit 1
  fi
  export TF_VAR_admin_cidrs="[\"$address/32\"]"
}

connect() {
  local tries=30 error
  aws eks update-kubeconfig --name "$cluster" --kubeconfig "$KUBECONFIG" >/dev/null
  until error=$(kubectl --request-timeout=10s get --raw /readyz 2>&1 >/dev/null); do
    if ((--tries == 0)); then
      echo "Couldn't connect to the Kubernetes API. It's open for $TF_VAR_admin_cidrs and says:" >&2
      echo "$error" >&2
      exit 1
    fi
    sleep 10
  done
}

install_argocd() {
  local argument arguments=()
  while IFS= read -r argument; do
    arguments+=("$argument")
  done < <(jq --raw-output --arg repository "$repository" '
    select(.kind == "Application" and .metadata.name == "argocd")
    | .spec.destination.namespace as $namespace
    | .spec.sources[]
    | select(.chart)
    | .helm.releaseName, .chart,
      "--repo", .repoURL,
      "--version", .targetRevision,
      "--namespace", $namespace,
      (.helm.valueFiles[] | "--values", $repository + ltrimstr("$values"))
  ' <<<"$applications")

  if [[ -n $(helm list --namespace argocd --pending --uninstalling --short) ]]; then
    helm uninstall argocd --namespace argocd --wait
  fi
  if [[ $(helm version --short) != v3.* ]]; then
    arguments+=(--server-side=true --force-conflicts)
  fi
  helm upgrade --install "${arguments[@]}" --create-namespace --take-ownership --wait --timeout 15m >/dev/null
}

start_applications() {
  jq --arg host "$host" --arg registry "$registry" --arg backup_bucket "$backup_bucket" '
    def patch($names; $path; $value):
      {target: {kind: "Application", name: $names}, patch: ([{op: "add", $path, $value}] | tojson)};
    ({apiVersion: "v1", kind: "ConfigMap", metadata: {name: "settings"}, data: {$host, $registry}} | tojson) as $settings
    | select(.kind == "AppProject" or .metadata.name == "root")
    | if .kind == "Application" then
        .spec.source.kustomize.patches = [
          patch("platform-resources|policies|pulsar"; "/spec/source/kustomize"; {patches: [{patch: $settings}]}),
          patch("mongodb"; "/spec/sources/0/helm/parameters"; [{name: "backup.storages.s3.s3.bucket", value: $backup_bucket}])
        ]
      else . end
  ' <<<"$applications" | kubectl apply --filename -
  kubectl annotate applications.argoproj.io --all --namespace argocd --overwrite \
    argocd.argoproj.io/refresh=normal >/dev/null
}

wait_for_applications() {
  local total deadline latest state='{"items": []}' progress shown="" error
  total=$(jq --slurp 'map(select(.kind == "Application" and .metadata.name != "root")) | length' <<<"$applications")
  deadline=$(($(date +%s) + 45 * 60))
  while true; do
    if latest=$(kubectl --request-timeout=10s get applications.argoproj.io --namespace argocd --output json 2>/dev/null); then
      state=$latest
      progress=$(jq --raw-output --argjson total "$total" "$states"'
        [.items[] | select(.metadata.name != "root")]
        | (map(select(up)) | length) as $done
        | (map(select(up | not) | .metadata.name) | join(", ")) as $waiting
        | "\($done) of \($total) applications are up."
          + if $waiting == "" then "" else " Waiting for \($waiting)." end
      ' <<<"$state")
    elif error=$(aws sts get-caller-identity 2>&1 >/dev/null); then
      progress="The Kubernetes API doesn't answer right now."
    else
      progress="The Kubernetes API doesn't answer right now, and the AWS CLI says: ${error##*$'\n'}"
    fi
    if [[ $progress != "$shown" ]]; then
      echo "$(date +%H:%M) $progress"
      shown=$progress
    fi
    if jq --exit-status "$states"'any(.items[]; .metadata.name == "pulsar" and up) and all(.items[]; settled)' <<<"$state" >/dev/null; then
      return 0
    fi
    (($(date +%s) < deadline)) || break
    sleep 15
  done
  echo "These applications still aren't up after 45 minutes:" >&2
  jq --raw-output "$states"'
    .items[]
    | select(up | not)
    | (.status.conditions[0].message
      // (.status.operationState | select(.phase != "Succeeded") | .message)
      // "") as $message
    | "  \(.metadata.name): \(.status.sync.status // "Unknown"), \(.status.health.status // "Unknown")"
      + if $message == "" then "" else ", \($message | split("\n")[0][:300])" end
  ' <<<"$state" >&2
  return 1
}

wait_for_app() {
  local tries=20
  echo "Waiting for $app to answer."
  until curl --fail --silent --output /dev/null --max-time 10 "$app"; do
    if ((--tries == 0)); then
      echo "$app doesn't answer yet. This shows whether it's still waiting for its certificate:" >&2
      echo "  KUBECONFIG=~/.kube/pulsar-eks kubectl --namespace istio-ingress describe certificate,challenge" >&2
      return 1
    fi
    sleep 15
  done
}

show_dashboards() {
  cat <<'EOF'

Run this first in every terminal you use for the cluster:
  export KUBECONFIG=~/.kube/pulsar-eks

Argo CD is at http://localhost:8080 with the user admin while this runs:
  kubectl --namespace argocd port-forward service/argocd-server 8080:80

Grafana is at http://localhost:3000 with the user monitoring while this runs:
  kubectl --namespace observability port-forward service/kube-prometheus-stack-grafana 3000:80

These print the two passwords:
  kubectl --namespace argocd get secret argocd-initial-admin-secret --output jsonpath='{.data.password}' | base64 --decode
  kubectl --namespace observability get secret grafana-admin --output jsonpath='{.data.admin-password}' | base64 --decode
EOF
}

show_reminder() {
  echo
  echo "The cluster costs money while it runs, so delete it with scripts/eks-down.sh when you're done."
}

applications=$("$repository/scripts/applications.sh" eks)
check_images
read_settings
check_domain
check_registry
allow_this_address
if command -v caffeinate >/dev/null; then
  caffeinate -i -w $$ &
fi

cluster_terraform init -input=false -backend-config=backend.hcl
trap show_reminder EXIT
cluster_terraform apply

echo "Installing Argo CD."
connect
install_argocd
start_applications

echo "Argo CD installs the rest now."
if ! wait_for_applications || ! wait_for_app; then
  show_dashboards
  exit 1
fi
echo
echo "The app is at $app"
show_dashboards
