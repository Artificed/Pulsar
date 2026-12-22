# Pulsar

A self-hosted Kubernetes platform on Proxmox, written as code from the router up to the dashboards. It runs an event booking app with Spring Boot services, a Next.js frontend and a Gemini chat assistant. The same platform can also be set up on AWS EKS.

![Architecture](docs/images/architecture.png)

## The platform

| Layer | Built with | What it does |
|---|---|---|
| Network | MikroTik | Keeps servers, employees, guests and Wi-Fi on separate networks, with a firewall, NAT, DNS, DHCP and bandwidth limits |
| Virtual machines | Proxmox VE, Terraform | Spreads the VMs over four nodes, restarts them elsewhere when a node goes down and backs them up every night |
| Servers | Ansible | Sets up the load balancers, registry, cluster and build runner |
| Load balancing | HAProxy, Keepalived, MetalLB | Shares one virtual IP between two load balancers, in front of the API servers and the ingress gateway |
| Cluster | Kubernetes, containerd, Cilium, Longhorn, cert-manager | Runs three control planes and three workers with replicated storage |
| Service mesh | Istio, Kiali | Encrypts traffic between services with mutual TLS and refuses calls a service doesn't need |
| Database | MongoDB, Percona operator | Splits the data into two shards, each a replica set of three |
| Delivery | GitHub Actions, Argo CD, Argo Rollouts | Tests and builds the services that changed, then rolls them out from Git as canaries |
| Security | Trivy, Kyverno, Renovate | Scans the images and the infrastructure code, refuses pods that break the rules and opens pull requests for new versions |
| Monitoring | OpenTelemetry, Prometheus, Loki, Tempo, Grafana, Hubble | Collects logs, metrics and traces, and emails the team when a node runs hot or errors spike |

## How it works

The router forwards web traffic to a virtual IP shared by two HAProxy servers, which pass it to the Istio ingress gateway. The gateway sends `/auth`, `/events` and `/bookings` to their services and everything else to the frontend. User records, event changes and the MCP endpoints can't be reached from outside.

Argo CD installs everything on the cluster from this repository and keeps it in sync. A push to `main` tests the services that changed, a runner inside the network builds their images, scans them with Trivy and pushes them to a private registry, and the pipeline commits the new image tags. Argo Rollouts then moves 10%, 25% and 50% of requests to the new version and goes back to the old one when too many fail.

| When this goes down | This happens |
|---|---|
| One load balancer | The virtual IP moves to the other one |
| One control plane | The other two keep the cluster running |
| One worker | Its pods start on the other workers, and MongoDB keeps a majority in every replica set |
| One Proxmox node | Its VMs restart on the remaining nodes |

## On AWS

EKS uses the same applications, policies and dashboards from this repository. These parts are different:

| Part | Proxmox | EKS |
|---|---|---|
| Nodes | VMs set up by Ansible | Graviton instances that Karpenter adds and removes |
| Pod network | Cilium | Amazon VPC CNI |
| Volumes | Longhorn | EBS |
| Load balancer | HAProxy and MetalLB | Network Load Balancer, with its DNS record from ExternalDNS |
| Certificate of the app | Internal certificate authority | Let's Encrypt |
| Secrets | Ansible Vault | Parameter Store, read by External Secrets |
| Images | Private registry | ECR |
| Access to AWS | Access key for the MongoDB backups | An IAM role for each controller through Pod Identity |

The cluster is meant to run for a few hours and get deleted again, while the images, secrets and DNS zone stay and the backups are kept for 30 days. The [EKS guide](docs/eks.md) covers starting, upgrading and deleting it.

## Dashboards

In both screenshots, the event service was stopped for 40 seconds, which is where the failed calls and errors come from.

![Service dependencies dashboard](docs/images/grafana-services.png)

![Application logs dashboard](docs/images/grafana-logs.png)

## Repo layout

| Path | What's there |
|---|---|
| `infrastructure/mikrotik` | Router network, firewall, Wi-Fi, bandwidth and backups |
| `infrastructure/terraform/environments/proxmox` | Proxmox VMs, failover rules and nightly backups |
| `infrastructure/terraform/environments/eks` | Network, cluster and IAM roles on AWS, and the image repositories, secrets and backup bucket that stay |
| `infrastructure/ansible` | Servers, load balancers, registry, cluster and build runner |
| `kubernetes/argocd` | Argo CD and one application for each chart and folder below, with pinned chart versions |
| `kubernetes/clusters` | Applications, settings, storage, certificates and gateway that only Proxmox or only EKS has |
| `kubernetes/platform` | Service mesh, certificates and rate limits |
| `kubernetes/policies` | Kyverno rules for the pods of the services |
| `kubernetes/mongodb` | Sharded MongoDB cluster |
| `kubernetes/observability` | Monitoring stack, dashboards and alerts |
| `kubernetes/apps` | Deployments, canary rollouts, autoscaling, routes and access rules, with the image tags of each cluster |
| `.github/workflows` | Tests, image builds and releases |
| `scripts` | Image builds, scans and tags, chart rendering, starting and deleting the EKS cluster, and the load test |
| `database` | Sharding script and seed data |
| `services`, `proto` | Auth, user, event and booking services and their gRPC contracts |
| `apps/web` | Next.js frontend and the chat route |

## Set it up

1. Import the router scripts.
2. Create the Proxmox cluster and its shared storage.
3. Run `terraform apply` to create the VMs.
4. Run `ansible-playbook site.yaml` to set up the servers and the cluster and start Argo CD, which installs everything else.
5. Turn on deployments in the GitHub settings. Every push to `main` then releases the services it changed.

The [setup guide](docs/setup.md) has every command. There's also an [architecture guide](docs/architecture.md), an [IP plan](docs/ip-plan.md), an [operations guide](docs/operations.md) for releasing, scaling and restoring, and an [EKS guide](docs/eks.md) for AWS.

## Run the checks

The pipeline runs these too. They need Docker, Terraform, Ansible, kubectl, Helm, jq, Java 25 and Node.js 24.

```bash
for environment in proxmox eks/foundation eks/cluster; do
  (cd "infrastructure/terraform/environments/$environment" && terraform init -backend=false && terraform test)
done
(cd infrastructure/ansible && ansible-galaxy collection install -r requirements.yaml && ansible-playbook site.yaml --syntax-check)
for cluster in proxmox eks; do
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
