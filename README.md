# Pulsar

A Kubernetes platform for AWS EKS, written as code from the network up to the dashboards. It runs an event booking app with Spring Boot services, a Next.js frontend and a Gemini chat assistant. The same platform can also be set up on Proxmox machines, starting with the router.

![EKS architecture](docs/images/architecture-eks.png)

## The platform

| Layer | Built with | What it does |
|---|---|---|
| Infrastructure | Terraform | Creates the network, cluster and IAM roles, separate from the images, secrets and backups that stay when the cluster is deleted |
| Network | Amazon VPC, Network Load Balancer, Route 53, ExternalDNS | Keeps the nodes in private subnets across three zones and points the app's domain at the load balancer |
| Cluster | EKS, Karpenter, EBS, cert-manager | Runs on Graviton instances that Karpenter adds and removes, with encrypted volumes |
| Secrets and access | Parameter Store, External Secrets, Pod Identity | Turns the passwords in Parameter Store into Kubernetes secrets and gives each controller its own IAM role |
| Service mesh | Istio, Kiali | Encrypts traffic between services with mutual TLS and refuses calls a service doesn't need |
| Database | MongoDB, Percona operator | Splits the data into two shards, each a replica set of three |
| Delivery | GitHub Actions, ECR, Argo CD, Argo Rollouts | Tests and builds the services that changed, then rolls them out from Git as canaries |
| Security | Trivy, Kyverno, Renovate | Scans the images and the infrastructure code, refuses pods that break the rules and opens pull requests for new versions |
| Monitoring | OpenTelemetry, Prometheus, Loki, Tempo, Grafana | Collects logs, metrics and traces, and emails the team when a node runs hot or errors spike |

## How it works

A Network Load Balancer passes web traffic straight to the Istio ingress gateway. The gateway sends `/auth`, `/events` and `/bookings` to their services and everything else to the frontend. User records, event changes and the MCP endpoints can't be reached from outside.

Argo CD installs everything on the cluster from this repository and keeps it in sync. A push to `main` tests the services that changed, builds their images for ARM, scans them with Trivy and pushes them to ECR, and the pipeline commits the new image tags. Argo Rollouts then moves 10%, 25% and 50% of requests to the new version and goes back to the old one when too many fail.

The cluster is meant to run for a few hours and get deleted again, while the images, secrets and DNS zone stay and the backups are kept for 30 days. The [EKS guide](docs/eks.md) covers starting, upgrading and deleting it.

## On Proxmox

Proxmox uses the same applications, policies and dashboards from this repository. These layers are different:

![Proxmox architecture](docs/images/architecture-proxmox.png)

| Layer | Built with | What it does |
|---|---|---|
| Network | MikroTik | Keeps servers, employees, guests and Wi-Fi on separate networks, with a firewall, NAT, DNS, DHCP and bandwidth limits |
| Virtual machines | Proxmox VE, Terraform | Spreads the VMs over four nodes, restarts them elsewhere when a node goes down and backs them up every night |
| Servers | Ansible | Sets up the load balancers, registry, cluster and build runner |
| Load balancing | HAProxy, Keepalived, MetalLB | Shares one virtual IP between two load balancers, in front of the API servers and the ingress gateway |
| Cluster | Kubernetes, containerd, Cilium, Hubble, Longhorn, cert-manager | Runs three control planes and three workers with replicated storage |

The router forwards web traffic to a virtual IP shared by two HAProxy servers, which pass it to the gateway. A runner inside the network builds the images and pushes them to a private registry.

| When this goes down | This happens |
|---|---|
| One load balancer | The virtual IP moves to the other one |
| One control plane | The other two keep the cluster running |
| One worker | Its pods start on the other workers, and MongoDB keeps a majority in every replica set |
| One Proxmox node | Its VMs restart on the remaining nodes |

This is how the two compare:

| Part | EKS | Proxmox |
|---|---|---|
| Nodes | Graviton instances that Karpenter adds and removes | VMs set up by Ansible |
| Pod network | Amazon VPC CNI | Cilium |
| Volumes | EBS | Longhorn |
| Load balancer | Network Load Balancer, with its DNS record from ExternalDNS | HAProxy and MetalLB |
| Certificate of the app | Let's Encrypt | Internal certificate authority |
| Secrets | Parameter Store, read by External Secrets | Ansible Vault |
| Images | ECR | Private registry |
| Access to AWS | An IAM role for each controller through Pod Identity | Access key for the MongoDB backups |

## Dashboards

These are from the cluster on EKS, starting with Argo CD after a fresh start:

![Argo CD applications](docs/images/argocd.png)

The calls between the services while nodes were being replaced under load, without a failed request:

![Service dependencies dashboard](docs/images/grafana-services.png)

The nodes in the same hour, starting with the upgrade from Kubernetes 1.36 to 1.37:

![Node dashboard](docs/images/grafana-nodes.png)

A booking on its way through the services, traced with Tempo:

![Trace of a booking](docs/images/grafana-trace.png)

Traffic between the services in Kiali, where a lock means mutual TLS:

![Service mesh in Kiali](docs/images/kiali.png)

## Repo layout

| Path | What's there |
|---|---|
| `infrastructure/terraform/environments/eks` | Network, cluster and IAM roles on AWS, and the image repositories, secrets and backup bucket that stay |
| `infrastructure/mikrotik` | Router for Proxmox, with its network, firewall, Wi-Fi, bandwidth and backups |
| `infrastructure/terraform/environments/proxmox` | Proxmox VMs, failover rules and nightly backups |
| `infrastructure/ansible` | Proxmox servers, load balancers, registry, cluster and build runner |
| `kubernetes/argocd` | Argo CD and one application for each chart and folder below, with pinned chart versions |
| `kubernetes/clusters` | Applications, settings, storage, certificates and gateway that only EKS or only Proxmox has |
| `kubernetes/platform` | Service mesh, certificates and rate limits |
| `kubernetes/policies` | Kyverno rules for the pods of the services |
| `kubernetes/mongodb` | Sharded MongoDB cluster |
| `kubernetes/observability` | Monitoring stack, dashboards and alerts |
| `kubernetes/apps` | Deployments, canary rollouts, autoscaling, routes and access rules, with the image tags of each cluster |
| `.github/workflows` | Tests, image builds and releases |
| `scripts` | Image builds and scans, chart rendering, starting and deleting the EKS cluster, and the load test |
| `database` | Sharding script and seed data |
| `services`, `proto` | Auth, user, event and booking services and their gRPC contracts |
| `apps/web` | Next.js frontend and the chat route |

## Set it up

### AWS

1. Run `terraform apply` in the foundation to create the image repositories, the secrets, the DNS zone and the backup bucket.
2. Add the name servers it prints to your domain, and put the Gemini key and the mail account into Parameter Store.
3. Turn on deployments in the GitHub settings and run the pipeline, which builds the images.
4. Run `scripts/eks-up.sh` to create the cluster and start Argo CD, which installs everything else.
5. Run `scripts/eks-down.sh` to delete the cluster again.

### Proxmox

1. Import the router scripts.
2. Create the Proxmox cluster and its shared storage.
3. Run `terraform apply` to create the VMs.
4. Run `ansible-playbook site.yaml` to set up the servers and the cluster and start Argo CD, which installs everything else.
5. Turn on deployments in the GitHub settings and run the pipeline, which builds the images.

### Guides

The [EKS guide](docs/eks.md) and the [Proxmox guide](docs/proxmox.md) have every command. There's also an [architecture guide](docs/architecture.md), an [operations guide](docs/operations.md) for releasing, scaling and restoring, and an [IP plan](docs/proxmox-ip-plan.md) for the Proxmox network.

## Run the checks

The pipeline runs these too. They need Docker, Terraform, Ansible, kubectl, Helm, [yq](https://github.com/mikefarah/yq), Java 25 and Node.js 24.

```bash
for environment in eks/foundation eks/cluster proxmox; do
  (cd "infrastructure/terraform/environments/$environment" && terraform init -backend=false && terraform test)
done
(cd infrastructure/ansible && ansible-galaxy collection install -r requirements.yaml && ansible-playbook site.yaml --syntax-check)
for cluster in eks proxmox; do
  kubectl kustomize "kubernetes/apps/overlays/$cluster"
  scripts/render-charts.sh "$cluster" 1.36.8
done
(cd services && ./gradlew check)
(cd apps/web && npm ci && npm run typecheck)
```

## The app

People browse planetarium events, book seats and ask a chat assistant about both. The services call each other over gRPC. The event and booking services are also MCP servers, so the assistant can look up events and make or cancel bookings for whoever is logged in.

| Home | Chat |
|---|---|
| ![Home page](https://github.com/user-attachments/assets/0bda1612-95b6-4b95-9a83-e131f96b015b) | ![Chat assistant listing bookings](https://github.com/user-attachments/assets/79e620e9-e73b-4297-bedd-3caceb4ebf46) |

You can run it without the platform using Docker with Compose.

```bash
cp .env.example .env
docker compose up --build
```

Before starting, set `MONGO_INITDB_ROOT_PASSWORD` and `JWT_SECRET` in `.env`, each to the output of `openssl rand -hex 32`. The chat assistant also needs `GEMINI_API_KEY`. To change the database password later, run `docker compose down --volumes` first, which also deletes the local data.

The app is at http://localhost:3000. Grafana is at http://localhost:5001, with the cluster's service and log dashboards. Log in as `maya@example.com` with the password `Password12345!`, or register your own account.

MongoDB doesn't start on Linux kernels 6.19 to 7.0.13. If the `mongodb` container stops right away, update Docker Desktop, or OrbStack to 2.2.2 or newer.
