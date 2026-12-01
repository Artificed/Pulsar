# Pulsar

A self-hosted Kubernetes platform on Proxmox, written as code from the router up to the dashboards. It runs an event booking app with Spring Boot services, a Next.js frontend and a Gemini chat assistant.

![Architecture](docs/images/architecture.png)

## The platform

| Layer | Built with | What it does |
|---|---|---|
| Network | MikroTik | Keeps servers, employees, guests and Wi-Fi on separate networks, with a firewall, NAT, DNS, DHCP and bandwidth limits |
| Virtual machines | Proxmox VE, Terraform | Spreads the VMs over four nodes, restarts them elsewhere when a node goes down and backs them up every night |
| Servers | Ansible | Sets up the load balancers, registry, cluster and deployment runner |
| Load balancing | HAProxy, Keepalived, MetalLB | Shares one virtual IP between two load balancers, in front of the API servers and the ingress gateway |
| Cluster | Kubernetes, containerd, Cilium, Longhorn, cert-manager | Runs three control planes and three workers with replicated storage |
| Service mesh | Istio, Kiali | Encrypts traffic between services with mutual TLS and refuses calls a service doesn't need |
| Database | MongoDB, Percona operator | Splits the data into two shards, each a replica set of three |
| Delivery | GitHub Actions | Tests and builds the services that changed, then rolls them out |
| Monitoring | OpenTelemetry, Prometheus, Loki, Tempo, Grafana, Hubble | Collects logs, metrics and traces, and emails the team when a node runs hot or errors spike |

## How it works

The router forwards web traffic to a virtual IP shared by two HAProxy servers, which pass it to the Istio ingress gateway. The gateway sends `/auth`, `/events` and `/bookings` to their services and everything else to the frontend. User records, event changes and the MCP endpoints can't be reached from outside.

A push to `main` tests the services that changed. A runner inside the network then builds their images, pushes them to a private registry and updates the cluster. New versions can go out as a rolling update, a canary or a blue-green switch, and the last two go back to the old version when too many requests fail.

| When this goes down | This happens |
|---|---|
| One load balancer | The virtual IP moves to the other one |
| One control plane | The other two keep the cluster running |
| One worker | Its pods start on the other workers, and MongoDB keeps a majority in every replica set |
| One Proxmox node | Its VMs restart on the remaining nodes |

## Dashboards

These are from the app running on one machine with Docker Compose. In both, the event service was stopped for 40 seconds, which is where the failed calls and errors come from.

![Service dependencies dashboard](docs/images/grafana-services.png)

![Application logs dashboard](docs/images/grafana-logs.png)

## Repo layout

| Path | What's there |
|---|---|
| `infrastructure/mikrotik` | Router network, firewall, Wi-Fi, bandwidth and backups |
| `infrastructure/terraform` | Proxmox VMs, failover rules and nightly backups |
| `infrastructure/ansible` | Servers, load balancers, registry, cluster and deployment runner |
| `kubernetes/platform` | Networking, storage, certificates and the service mesh, with pinned chart versions |
| `kubernetes/mongodb` | Sharded MongoDB cluster |
| `kubernetes/observability` | Monitoring stack, dashboards and alerts |
| `kubernetes/apps` | Deployments, autoscaling, routes and access rules |
| `.github/workflows` | Tests and deployment |
| `scripts` | Image builds, rollouts and chart rendering |
| `database` | Sharding script and seed data |
| `services`, `proto` | Auth, user, event and booking services and their gRPC contracts |
| `apps/web` | Next.js frontend and the chat route |

## Set it up

1. Import the router scripts.
2. Create the Proxmox cluster and its shared storage.
3. Run `terraform apply` to create the VMs.
4. Run `ansible-playbook site.yaml` to set up the servers, the cluster and everything on it.
5. Turn on deployments in the GitHub settings. Every push to `main` then deploys the services it changed.

The [setup guide](docs/setup.md) has every command. There's also an [architecture guide](docs/architecture.md), an [IP plan](docs/ip-plan.md) and an [operations guide](docs/operations.md) for deploying, scaling and restoring.

## Run the checks

The pipeline runs these too. They need Terraform, Ansible, kubectl, Helm, jq, yq, Java 25 and Node.js 24.

```bash
(cd infrastructure/terraform/environments/production && terraform init -backend=false && terraform test)
(cd infrastructure/ansible && ansible-galaxy collection install -r requirements.yaml && ansible-playbook site.yaml --syntax-check)
kubectl kustomize kubernetes/apps/overlays/production
scripts/render-charts.sh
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

Before starting, fill in `MONGO_INITDB_ROOT_PASSWORD` and `JWT_SECRET` (at least 32 characters) in `.env`. The chat assistant also needs `GEMINI_API_KEY`.

The app is at http://localhost:3000. Grafana is at http://localhost:5001, with the cluster's service and log dashboards. Sample accounts are in `database/seed/users.js`.

MongoDB doesn't start on Linux kernels 6.19 to 7.0.13. If the `mongodb` container stops right away, update Docker Desktop, or OrbStack to 2.2.2 or newer.

## What has been tested

The Ansible roles for the servers, certificates, load balancers, registry and Kubernetes nodes were run on Ubuntu 24.04 containers, including a second run with no changes and a failover between the load balancers. Terraform passes its tests against a mocked Proxmox, the manifests and charts render, and the sharding script was run on a small sharded MongoDB. The app was tested end to end in a browser with Docker Compose, with a stand-in for Gemini, and the service and log dashboards were checked while one service was down.

Creating the cluster, installing the platform on it, registering the runner and the router scripts haven't been run on real hardware yet.
