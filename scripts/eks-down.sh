#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

export AWS_REGION=ap-southeast-3 KUBECONFIG="$HOME/.kube/pulsar-eks"
directory=infrastructure/terraform/environments/eks/cluster

account=$(aws sts get-caller-identity --query Account --output text)
address=$(curl --fail --silent --show-error --ipv4 https://checkip.amazonaws.com)
export TF_VAR_admin_cidrs="[\"$address/32\"]"

echo "This deletes the EKS cluster in AWS account $account and all data in MongoDB."
read -r -p "Type yes to go on: " answer
[[ $answer == yes ]] || exit 1

terraform -chdir=$directory init -backend-config=backend.hcl

cluster=$(aws eks list-clusters --query "clusters[?@ == 'pulsar']" --output text)
if [[ -n $cluster ]]; then
  aws eks update-kubeconfig --name pulsar

  echo "Stopping Argo CD so it doesn't put anything back"
  kubectl delete statefulset argocd-application-controller --namespace argocd --ignore-not-found --cascade=foreground

  echo "Deleting the load balancer"
  kubectl delete service istio-ingressgateway --namespace istio-ingress --ignore-not-found --timeout=10m

  echo "Deleting the volumes"
  kubectl delete deployment psmdb-operator --namespace mongodb --ignore-not-found --cascade=foreground
  kubectl delete statefulsets,persistentvolumeclaims --all --namespace mongodb --timeout=10m
  kubectl delete namespace observability --ignore-not-found --wait=false
  kubectl wait persistentvolumes --all --for=delete --timeout=10m

  echo "Deleting the nodes Karpenter started"
  kubectl delete poddisruptionbudgets --all --all-namespaces
  karpenter=$(kubectl get customresourcedefinition nodepools.karpenter.sh --ignore-not-found --output name)
  if [[ -n $karpenter ]]; then
    kubectl delete nodepools,ec2nodeclasses --all --timeout=20m
  fi
fi

terraform -chdir=$directory destroy -auto-approve

volumes=$(aws ec2 describe-volumes --filters Name=tag:Project,Values=pulsar --query 'Volumes[].VolumeId' --output text)
if [[ -n $volumes ]]; then
  echo "These volumes are still there and cost money: $volumes" >&2
  exit 1
fi
echo "Everything is gone."
