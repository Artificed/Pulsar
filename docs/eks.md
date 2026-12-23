# EKS

![EKS architecture](images/architecture-eks.png)

This sets the platform up on AWS in Jakarta (`ap-southeast-3`) and deletes it again. The cluster costs about $0.80 an hour, so it's meant to run for a few hours at a time. What stays in between costs about $1 a month.

You need:

- An AWS account on the paid plan with the Jakarta region turned on, and the AWS CLI logged in to it
- A quota of 32 vCPUs for running On-Demand Standard instances, which starts at 5 in a new account and can be raised in Service Quotas
- A domain whose DNS records you can change
- An S3 bucket with versioning turned on for the Terraform state
- Terraform, kubectl, Helm and [yq](https://github.com/mikefarah/yq), and k6 for the load test

The region and the repository address belong to this project. Replace them with yours first, the region in `infrastructure/terraform/environments/eks`, `kubernetes/clusters/eks`, `.github/workflows/pipeline.yaml` and `scripts`, and the address in `kubernetes/argocd` and `kubernetes/clusters`. The account number, domain and backup bucket in `kubernetes/clusters/eks` are only examples, and `scripts/eks-up.sh` fills in the real ones.

Your copy of the repository has to be public, since Argo CD reads it without logging in. Set `github_repository` in the foundation to its name, which is `OWNER@ID/REPO@ID` for a repository created, renamed or moved after 15 July 2026.

## 1. What stays

The foundation has the image repositories, the role the pipeline pushes with, the DNS zone, the backup bucket, the secrets, the logs of the control plane and a budget alert.

```bash
cd infrastructure/terraform/environments/eks/foundation
cp backend.example.hcl backend.hcl
cp terraform.example.tfvars terraform.tfvars
```

Put the state bucket in `backend.hcl`, and the address for the budget alert and the domain in `terraform.tfvars`. The app gets `app.` in front of the domain, so with `pulsar.example.com` it's at `app.pulsar.example.com`.

The pipeline logs in to AWS through GitHub's identity provider, and an account that doesn't have it yet gets it with this command:

```bash
aws iam create-open-id-connect-provider \
  --url https://token.actions.githubusercontent.com \
  --client-id-list sts.amazonaws.com
```

```bash
terraform init -backend-config=backend.hcl
terraform plan -out=foundation.tfplan
terraform apply foundation.tfplan
```

It prints four name servers. Add them as `NS` records for `pulsar.example.com` at the provider that hosts `example.com`. For a domain you bought at Route 53 and use without a subdomain, change its name servers to these four instead, which can take two days, and delete the zone AWS made for it. This prints the four name servers once the records work:

```bash
dig +short NS pulsar.example.com
```

AWS also sends a mail to the address for the budget alert. Open its link within 12 hours while you're logged in to the same AWS account, and check that the console shows the address as Active. Until then, no alert gets sent.

Terraform generates the passwords, and the Gemini key and the mail account are set by hand. Separate several alert addresses with `;`.

```bash
aws ssm put-parameter --region ap-southeast-3 --name /pulsar/gemini-api-key \
  --type SecureString --overwrite --value '<key>'

aws ssm put-parameter --region ap-southeast-3 --name /pulsar/smtp \
  --type SecureString --overwrite --value '{
  "alert_email_addresses": "<address>",
  "from_address": "<address>",
  "host": "smtp.gmail.com:587",
  "password": "<app password>",
  "user": "<address>"
}'
```

Without these two the chat assistant and the alert emails don't work, but everything else does.

In the GitHub repository settings, under Secrets and variables, Actions, add a secret called `AWS_ACCOUNT_ID` with the account number and a variable called `DEPLOY_EKS` set to `true`. Then run the Pipeline workflow, which builds the images for ARM, pushes them to ECR and commits their tags to `main`.

## 2. Start the cluster

```bash
cd "$(git rev-parse --show-toplevel)"
cp infrastructure/terraform/environments/eks/cluster/backend.example.hcl infrastructure/terraform/environments/eks/cluster/backend.hcl
```

Put the state bucket in this `backend.hcl` too, then start the script.

```bash
scripts/eks-up.sh
```

It shows the Terraform plan and creates the network, the cluster and the first nodes once you type `yes`. Then it installs Argo CD, which installs everything else from `main`, and prints the address of the app and a command that shows how far Argo CD is.

Some applications show as Degraded on the way there because they wait for others. If the script stops, run it again. It continues from there, unless AWS was still creating the cluster, because then Terraform deletes that one first and starts over. When a fix you pushed doesn't reach an application that's stuck, [end its sync](operations.md#change-the-platform). The Kubernetes API only answers the address the script was started from, so run it again when yours changes too.

Every start gets a new certificate from Let's Encrypt, which gives out five a week for the same name.

## If a run gets cut off

When the window gets closed or the computer crashes while Terraform is running, the next run says that the state is locked. Unlock it with the ID it shows and run the script again.

```bash
terraform -chdir=infrastructure/terraform/environments/eks/cluster force-unlock <ID>
```

If it then says that something already exists, the last run was cut off before Terraform could write that down. Delete it in the AWS console and run the script once more.

When the run was cut off while Helm was installing Argo CD, the next one says that another operation is in progress. Remove the unfinished install and run the script again.

```bash
KUBECONFIG=~/.kube/pulsar-eks helm uninstall argocd --namespace argocd
```

## Open the dashboards

Nothing but the app can be reached from outside, so each dashboard needs a port forward in its own terminal.

```bash
export KUBECONFIG=~/.kube/pulsar-eks

kubectl --namespace argocd port-forward service/argocd-server 8080:80
kubectl --namespace observability port-forward service/kube-prometheus-stack-grafana 3000:80
kubectl --namespace istio-system port-forward service/kiali 20001
```

Argo CD is then at http://localhost:8080 with the user `admin`, Grafana at http://localhost:3000 with the user `monitoring`, and Kiali at http://localhost:20001, where you log in with a token. These print the two passwords and the token:

```bash
kubectl --namespace argocd get secret argocd-initial-admin-secret --output jsonpath='{.data.password}' | base64 --decode
kubectl --namespace observability get secret grafana-admin --output jsonpath='{.data.admin-password}' | base64 --decode
kubectl --namespace istio-system create token kiali
```

## Run the load test

Start it with the address of the app:

```bash
BASE_URL=https://app.pulsar.example.com k6 run scripts/load-test.js
```

For an hour, five visitors a second look at the events and one a second books a seat and cancels it again. Press Ctrl+C to end it earlier. It then prints how many requests failed on each page, and the test fails when that's more than 1% of all requests. Requests that time out because of your own internet connection count as failed too.

To change the length or how many visitors look at the events, put `DURATION=10m` or `RATE=20` in front of the command. The computer has to stay awake while it runs. On a Mac, `caffeinate -i` in front of `k6` takes care of that.

## Upgrade Kubernetes

EKS goes up one minor version at a time. This goes from 1.36 to 1.37.

1. Check that every chart supports the new version and update the ones that don't. EKS checks the running cluster too, and its list is up to date once the refresh says `COMPLETED`.

   ```bash
   scripts/render-charts.sh eks 1.37.0

   aws eks start-insights-refresh --region ap-southeast-3 --cluster-name pulsar
   aws eks describe-insights-refresh --region ap-southeast-3 --cluster-name pulsar
   aws eks list-insights --region ap-southeast-3 --cluster-name pulsar \
     --query 'insights[].[name, kubernetesVersion, insightStatus.status]' --output table
   ```

2. Start the load test in another terminal with `DURATION=4h`, and don't release anything until the upgrade is done.
3. Set the default of `kubernetes_version` in `infrastructure/terraform/environments/eks/cluster/variables.tf` to `1.37` and run `scripts/eks-up.sh` again. Terraform upgrades the control plane first, then the add-ons and the managed nodes.
4. Karpenter notices the new version and replaces its own nodes one at a time. The upgrade is done when every node shows it, and Ctrl+C then ends the load test.

   ```bash
   export KUBECONFIG=~/.kube/pulsar-eks
   kubectl get nodes --watch
   ```

With five nodes, going from 1.36 to 1.37 took 22 minutes, and only one of about 26,500 requests at the gateway failed. For seven days, EKS can [go back to the version before](https://docs.aws.amazon.com/eks/latest/userguide/rollback-cluster.html).

## Delete the cluster

The data in MongoDB is deleted along with the cluster. To keep it, make a backup first, wait until it says `ready`, and [restore it](operations.md#restore-mongodb) after the next start. Backups get deleted after 30 days.

```bash
export KUBECONFIG=~/.kube/pulsar-eks

kubectl create --filename - <<EOF
apiVersion: psmdb.percona.com/v1
kind: PerconaServerMongoDBBackup
metadata:
  generateName: backup-
  namespace: mongodb
spec:
  clusterName: pulsar
  storageName: s3
EOF

kubectl --namespace mongodb get psmdb-backup --watch
```

```bash
scripts/eks-down.sh
```

The script deletes the load balancer, volumes and nodes that Kubernetes created, then everything Terraform created. When a step fails or takes too long, it stops there, and you can run it again once the cause is fixed. If your address changed since the start, run `scripts/eks-up.sh` first so that the Kubernetes API answers the new one.

If it keeps getting stuck, delete the load balancer `pulsar`, its security groups and the instances called `pulsar-general` in the AWS console, then let Terraform delete the rest. After that, delete the volumes with the tag `Project=pulsar` in the console too.

```bash
terraform -chdir=infrastructure/terraform/environments/eks/cluster destroy -var 'admin_cidrs=["127.0.0.1/32"]'
```

To get rid of what stays as well, empty the backup bucket and the image repositories, then run `terraform destroy` in the foundation. Setting it up again starts from step 1, with new name servers.
