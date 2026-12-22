#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

export AWS_REGION=ap-southeast-3 KUBECONFIG="$HOME/.kube/pulsar-eks"
directory=infrastructure/terraform/environments/eks/cluster

account=$(aws sts get-caller-identity --query Account --output text)
domain=$(aws ssm get-parameter --name /pulsar/domain --query Parameter.Value --output text)
bucket=$(aws ssm get-parameter --name /pulsar/backup-bucket --query Parameter.Value --output text)
address=$(curl --fail --silent --show-error --ipv4 https://checkip.amazonaws.com)
export TF_VAR_admin_cidrs="[\"$address/32\"]"

terraform -chdir=$directory init -backend-config=backend.hcl
terraform -chdir=$directory apply
aws eks update-kubeconfig --name pulsar

version=$(awk '/targetRevision/ { print $2; exit }' kubernetes/argocd/applications/argocd.yaml)
helm upgrade --install argocd argo-cd \
  --repo https://argoproj.github.io/argo-helm \
  --version "$version" \
  --namespace argocd \
  --create-namespace \
  --values kubernetes/argocd/values.yaml \
  --values kubernetes/clusters/eks/values/argocd.yaml \
  --wait

kubectl apply --filename kubernetes/argocd/projects.yaml
sed \
  -e "s/HOST/app.$domain/" \
  -e "s/REGISTRY/$account.dkr.ecr.$AWS_REGION.amazonaws.com/" \
  -e "s/BACKUP_BUCKET/$bucket/" \
  kubernetes/clusters/eks/root.yaml | kubectl apply --filename -

cat <<EOF

Argo CD installs everything else now. This shows how far it is:
  KUBECONFIG=~/.kube/pulsar-eks kubectl --namespace argocd get applications --watch

Once all of them are Healthy, the app is at https://app.$domain.
The cluster costs money until you delete it with scripts/eks-down.sh.
EOF
