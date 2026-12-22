#!/usr/bin/env bash
# shellcheck disable=SC2317,SC2329
set -euo pipefail

if [[ $# -ne 0 ]]; then
  echo "usage: $0" >&2
  exit 64
fi

repository=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
cluster=pulsar

export AWS_PAGER="" AWS_REGION=ap-southeast-3 KUBECONFIG="$HOME/.kube/pulsar-eks"

cluster_terraform() {
  terraform -chdir="$repository/infrastructure/terraform/environments/eks/cluster" "$@"
}

kube() {
  kill -0 $$ 2>/dev/null || return 1
  kubectl --request-timeout=10s "$@"
}

aws_list() {
  aws "$@" --output json | jq --raw-output '.[]'
}

public_address() {
  local address octet='(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])'
  address=$(curl --fail --silent --show-error --ipv4 --max-time 10 https://checkip.amazonaws.com) || return 1
  [[ $address =~ ^$octet(\.$octet){3}$ ]] || return 1
  echo "$address"
}

wait_for() {
  local minutes=$1 deadline
  shift
  deadline=$(($(date +%s) + minutes * 60))
  until "$@"; do
    (($(date +%s) < deadline)) || return 1
    sleep 10
  done
}

clear_away() {
  local what=$1 minutes=$2 deadline left count shown="" errors
  shift 2
  errors=$scratch/${what// /-}
  deadline=$(($(date +%s) + minutes * 60))
  while true; do
    if left=$("$@" 2>"$errors"); then
      count=$(grep --count . <<<"$left")
    else
      left=unknown
      count=unknown
    fi
    if [[ $count != "$shown" ]]; then
      echo "$what left: $count"
      [[ $count != unknown ]] || tail -n 10 "$errors"
      shown=$count
    fi
    [[ $count != 0 ]] || return 0
    (($(date +%s) < deadline)) || break
    sleep 10
  done
  echo "$what left after $minutes minutes: ${left//$'\n'/, }"
  tail -n 10 "$errors"
  return 1
}

api_answers() {
  kube get --raw /api/v1/namespaces/kube-system >/dev/null 2>&1
}

connect() {
  aws eks update-kubeconfig --name "$cluster" --kubeconfig "$KUBECONFIG" >/dev/null || return 1
  if wait_for 1 api_answers; then
    return 0
  fi
  echo "The Kubernetes API doesn't answer, so it gets opened for $TF_VAR_admin_cidrs."
  aws eks update-cluster-config --name "$cluster" --output json --resources-vpc-config \
    "endpointPublicAccess=true,publicAccessCidrs=$(jq --raw-output 'join(",")' <<<"$TF_VAR_admin_cidrs")" \
    >/dev/null || return 1
  wait_for 10 api_answers
}

delete_objects() {
  local kind name namespace
  while read -r kind name namespace; do
    kube delete "$kind" "$name" ${namespace:+--namespace "$namespace"} --ignore-not-found --wait=false >/dev/null
  done
}

drop_finalizers() {
  local kind name namespace
  while read -r kind name namespace; do
    kube patch "$kind" "$name" ${namespace:+--namespace "$namespace"} --type merge \
      --patch '{"metadata":{"finalizers":null}}' >/dev/null
  done
}

custom_resources() {
  local crds crd
  crds=$(kube get customresourcedefinitions "$@" --ignore-not-found --output name) || return 1
  for crd in $crds; do
    kube get "${crd#*/}" --all-namespaces --output json |
      jq --raw-output --arg kind "${crd#*/}" \
        '.items[] | [$kind, .metadata.name, .metadata.namespace // empty] | join(" ")' || return 1
  done
}

scale_to_zero() {
  local kind=$1 name=$2 namespace=$3 workload
  workload=$(kube get "$kind" "$name" --namespace "$namespace" --ignore-not-found --output name) || return 1
  [[ -n $workload ]] || return 0
  kube scale "$kind" "$name" --namespace "$namespace" --replicas 0 >/dev/null
  kube get pods --namespace "$namespace" --selector "app.kubernetes.io/name=$name" --ignore-not-found --output name || return 1
  kube get "$kind" "$name" --namespace "$namespace" --output json |
    jq --raw-output 'select(.spec.replicas != 0) | "\(.kind) \(.metadata.name)"'
}

load_balancer_services() {
  kube get services --all-namespaces --output json |
    jq --raw-output '.items[] | select(.spec.type == "LoadBalancer") | "service \(.metadata.name) \(.metadata.namespace)"'
}

delete_load_balancer_services() {
  load_balancer_services | delete_objects
  load_balancer_services
}

dns_records() {
  local zone
  zone=$(aws route53 list-hosted-zones-by-name --dns-name "$domain" --output json |
    jq --raw-output --arg name "$domain." '.HostedZones[] | select(.Name == $name) | .Id') || return 1
  [[ -z $zone ]] || aws route53 list-resource-record-sets --hosted-zone-id "$zone" --output json |
    jq --raw-output --arg owner "external-dns/owner=$cluster," '
      .ResourceRecordSets[]
      | select(.Type == "TXT" and any(.ResourceRecords[]?; .Value | contains($owner)))
      | .Name'
}

remove_load_balancer() {
  if ! clear_away "Load balancers" 10 delete_load_balancer_services; then
    echo "The load balancer controller doesn't delete it, so it gets deleted through AWS."
    load_balancer_services | drop_finalizers
  fi
  clear_away "DNS records" 5 dns_records
}

databases() {
  custom_resources perconaservermongodbs.psmdb.percona.com prometheuses.monitoring.coreos.com
}

workloads_with_volumes() {
  kube get deployments,statefulsets --all-namespaces --output json | jq --raw-output '
    .items[]
    | select(.spec.volumeClaimTemplates or any(.spec.template.spec.volumes[]?; .persistentVolumeClaim))
    | "\(.kind) \(.metadata.name) \(.metadata.namespace)"'
}

delete_volumes() {
  databases | drop_finalizers
  databases | delete_objects
  workloads_with_volumes | delete_objects
  kube delete job database-setup --namespace mongodb --ignore-not-found --wait=false >/dev/null
  kube delete persistentvolumeclaims --all --all-namespaces --wait=false >/dev/null
  kube get persistentvolumes --output json | jq --raw-output '.items[] | "\(.spec.claimRef.name) \(.metadata.name)"'
}

delete_disruption_budgets() {
  kube delete poddisruptionbudgets --all --all-namespaces --wait=false >/dev/null
}

karpenter_objects() {
  custom_resources nodepools.karpenter.sh nodeclaims.karpenter.sh ec2nodeclasses.karpenter.k8s.aws
}

karpenter_runs() {
  kube get deployment karpenter --namespace kube-system --output json |
    jq --exit-status '.status.availableReplicas > 0' >/dev/null
}

delete_karpenter_objects() {
  delete_disruption_budgets
  karpenter_objects | delete_objects
  karpenter_objects
}

remove_karpenter_nodes() {
  local objects
  delete_disruption_budgets
  objects=$(karpenter_objects) || objects=unknown
  [[ -n $objects ]] || return 0
  if ! wait_for 5 karpenter_runs 2>/dev/null || ! clear_away "Karpenter objects" 15 delete_karpenter_objects; then
    echo "Karpenter doesn't delete its nodes, so it gets stopped and they get deleted through AWS."
    clear_away "Karpenter pods" 3 scale_to_zero deployment karpenter kube-system
  fi
}

empty_cluster() {
  local load_balancer_job volumes_job
  echo "Stopping Argo CD so that it doesn't put anything back."
  clear_away "Argo CD controllers" 3 scale_to_zero statefulset argocd-application-controller argocd
  echo "Deleting the load balancer and the volumes."
  remove_load_balancer &
  load_balancer_job=$!
  clear_away Volumes 15 delete_volumes &
  volumes_job=$!
  wait "$load_balancer_job" "$volumes_job"
  echo "Deleting the nodes Karpenter started."
  remove_karpenter_nodes
}

with_cluster_tag() {
  local arns
  arns=$(cat)
  [[ -z $arns ]] || xargs -n 20 aws elbv2 describe-tags --output json --resource-arns <<<"$arns" |
    jq --raw-output --arg cluster "$cluster" '
      .TagDescriptions[]
      | select(any(.Tags[]; .Key == "elbv2.k8s.aws/cluster" and .Value == $cluster))
      | .ResourceArn'
}

load_balancers() {
  aws_list elbv2 describe-load-balancers --query 'LoadBalancers[].LoadBalancerArn' | with_cluster_tag
}

target_groups() {
  aws_list elbv2 describe-target-groups --query 'TargetGroups[].TargetGroupArn' | with_cluster_tag
}

security_groups() {
  local tag
  for tag in "elbv2.k8s.aws/cluster,Values=$cluster" "kubernetes.io/cluster/$cluster,Values=owned"; do
    aws_list ec2 describe-security-groups --query 'SecurityGroups[].GroupId' --filters "Name=tag:$tag" || return 1
  done
}

karpenter_instances() {
  aws_list ec2 describe-instances --query 'Reservations[].Instances[].InstanceId' \
    --filters "Name=tag:kubernetes.io/cluster/$cluster,Values=owned" "Name=tag-key,Values=karpenter.sh/nodepool" "$@"
}

karpenter_launch_templates() {
  aws_list ec2 describe-launch-templates --query 'LaunchTemplates[].LaunchTemplateId' \
    --filters "Name=tag:kubernetes.io/cluster/$cluster,Values=owned" "Name=tag-key,Values=karpenter.sh/nodepool"
}

ebs_volumes() {
  aws_list ec2 describe-volumes --query 'Volumes[].VolumeId' --filters "Name=tag:Project,Values=$cluster" "$@"
}

encryption_keys() {
  local keys key errors=$scratch/encryption-keys
  keys=$(aws_list kms list-keys --query 'Keys[].KeyId') || return 1
  for key in $keys; do
    if ! aws_list kms describe-key --key-id "$key" \
      --query "[KeyMetadata][?KeyState!='PendingDeletion' && contains(Description, '$cluster cluster')].Arn" 2>"$errors" &&
      ! grep --quiet AccessDenied "$errors"; then
      cat "$errors" >&2
      return 1
    fi
  done
}

network_interfaces() {
  aws_list ec2 describe-network-interfaces --query 'NetworkInterfaces[].NetworkInterfaceId' \
    --filters "Name=tag:cluster.k8s.amazonaws.com/name,Values=$cluster" "$@"
}

delete_each() {
  local id
  while read -r id; do
    if "$@" "$id" >/dev/null; then
      echo "Deleted $id" >&3
    fi
  done
}

sweep() {
  load_balancers | delete_each aws elbv2 delete-load-balancer --load-balancer-arn
  target_groups | delete_each aws elbv2 delete-target-group --target-group-arn
  karpenter_instances "Name=instance-state-name,Values=pending,running,stopping,stopped" |
    delete_each aws ec2 terminate-instances --instance-ids
  karpenter_launch_templates | delete_each aws ec2 delete-launch-template --launch-template-id
  ebs_volumes "Name=status,Values=available" "Name=tag:ebs.csi.aws.com/cluster,Values=true" |
    delete_each aws ec2 delete-volume --volume-id
  network_interfaces "Name=status,Values=available" |
    delete_each aws ec2 delete-network-interface --network-interface-id
  security_groups | delete_each aws ec2 delete-security-group --group-id
}

sweep_repeatedly() {
  while kill -0 $$ 2>/dev/null; do
    sweep 2>/dev/null
    sleep 30
  done
}

sweep_and_look() {
  sweep
  load_balancers &&
    target_groups &&
    karpenter_instances "Name=instance-state-name,Values=pending,running,shutting-down,stopping,stopped" &&
    karpenter_launch_templates &&
    ebs_volumes "Name=status,Values=creating,available,in-use,error" &&
    network_interfaces &&
    security_groups &&
    aws_list ec2 describe-addresses --query 'Addresses[].AllocationId' --filters "Name=tag:Project,Values=$cluster" &&
    encryption_keys &&
    aws_list kms list-aliases --query "Aliases[?AliasName=='alias/$cluster-cluster'].AliasName" &&
    aws_list eks list-clusters --query "clusters[?@ == '$cluster'].join(' ', ['EKS cluster', @])" &&
    aws_list ec2 describe-vpcs --query 'Vpcs[].VpcId' --filters "Name=tag:Name,Values=$cluster"
}

destroy() {
  local try
  for try in 1 2 3; do
    if cluster_terraform destroy -auto-approve -input=false -lock-timeout=5m; then
      return 0
    fi
    echo "Terraform couldn't delete everything on try $try of 3."
    echo "If it says the state is locked and no other Terraform is running, unlock it in another window with the ID it shows:"
    echo "  terraform -chdir=infrastructure/terraform/environments/eks/cluster force-unlock ID"
    sleep 60
  done
  return 1
}

clean_up() {
  jobs -p | xargs kill 2>/dev/null
  rm -r "$scratch"
}

account=$(aws sts get-caller-identity --query Account --output text)
if ! domain=$(aws ssm get-parameter --name "/$cluster/domain" --query Parameter.Value --output text); then
  echo "Couldn't read the parameter /$cluster/domain in account $account. If the cluster is in another account, log in to that one first. If it's in this one, run terraform apply in the foundation to get the parameter back, then run $0 again." >&2
  exit 1
fi

cluster_terraform init -input=false -backend-config=backend.hcl
running=$(aws_list eks list-clusters --query "clusters[?@ == '$cluster']")

if [[ -z ${TF_VAR_admin_cidrs:-} ]]; then
  address=$(public_address) || address=192.0.2.1
  export TF_VAR_admin_cidrs="[\"$address/32\"]"
fi

cat <<EOF

This deletes the EKS cluster $cluster in AWS account $account and everything that runs in it.
The MongoDB data, metrics, logs and traces on its volumes are lost for good.
The images, the secrets and the DNS zone stay, and so do the MongoDB backups in S3 until they're 30 days old.
EOF
read -r -p "Type yes to go on: " answer || true
if [[ $answer != yes ]]; then
  echo "Nothing was deleted."
  exit 1
fi

scratch=$(mktemp -d)
exec 3>&1
set +e
trap 'exit 130' INT
trap 'exit 143' TERM
trap clean_up EXIT
if command -v caffeinate >/dev/null; then
  caffeinate -i -w $$ &
fi

if [[ -z $running ]]; then
  echo "The cluster itself is already gone."
elif connect; then
  empty_cluster
else
  echo "The Kubernetes API can't be reached, so everything gets deleted through AWS."
fi

echo "Deleting the cluster with Terraform."
sweep_repeatedly &
sweeper=$!
destroy
destroyed=$?
kill "$sweeper"
wait "$sweeper" 2>/dev/null

echo "Looking for anything that's left in AWS."
clear_away "AWS resources" $((destroyed == 0 ? 15 : 5)) sweep_and_look
swept=$?

if [[ -n $(dns_records) ]]; then
  echo "The DNS records of the app are still there. They're free, and the next start replaces them."
fi

if ((destroyed == 0 && swept == 0)); then
  echo "Everything is gone."
  exit 0
fi

if ((destroyed != 0)); then
  echo "Terraform still has these:"
  cluster_terraform state list
fi
echo "Something is left that can cost money. Run $0 again, or delete what's listed above in the AWS console." >&2
exit 1
