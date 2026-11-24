# Pulsar

An event booking platform with an AI chat assistant. The backend is four Spring Boot services behind a Next.js frontend, and the repo also has the code to run it all on a self-hosted Kubernetes cluster, from the router up to the dashboards.

![Architecture](docs/images/architecture.png)

## How it works

The router forwards web traffic to a virtual IP shared by two HAProxy servers, which pass it to the Istio ingress gateway. The gateway sends `/auth`, `/events` and `/bookings` to their services and everything else to the frontend. User records, event changes and the MCP endpoints can't be reached from outside.

The services call each other over gRPC. The event and booking services are also MCP servers, so the Gemini assistant can look up events and make or cancel bookings while you chat. It only works with the bookings of whoever is logged in.

Traffic between services is encrypted with mutual TLS, and each service only accepts calls from the ones that need it. MongoDB is split into two shards, and each service logs in with its own account that can only open its own database.

GitHub Actions tests the services that changed. A runner inside the network then builds their images, pushes them to a private registry and updates the cluster. New versions can go out as a rolling update, a canary or a blue-green switch, and the last two go back to the old version when too many requests fail.

Logs, metrics and traces go through OpenTelemetry to Loki, Prometheus and Tempo. Grafana shows node usage, service dependencies and application errors, and emails the team when a node runs hot or errors spike.

## Repo layout

| Path | What's there |
|---|---|
| `apps/web` | Next.js frontend and the chat route |
| `services` | Auth, user, event and booking services in one Gradle build |
| `proto` | gRPC contracts |
| `database` | Seed data and the sharding script |
| `kubernetes/platform` | Networking, storage, certificates and the service mesh, with pinned chart versions |
| `kubernetes/apps` | Deployments, autoscaling, routes and access rules |
| `kubernetes/mongodb` | Sharded MongoDB cluster |
| `kubernetes/observability` | Monitoring stack, dashboards and alerts |
| `infrastructure/terraform` | Proxmox VMs, failover rules and nightly backups |
| `infrastructure/ansible` | Servers, load balancers, registry, cluster and deployment runner |
| `infrastructure/mikrotik` | Router network, firewall, Wi-Fi, bandwidth and backups |
| `scripts` | Image builds and rollouts |

## Run it locally

You need Docker with Compose.

```bash
cp .env.example .env
docker compose up --build
```

Before starting, fill in `MONGO_INITDB_ROOT_PASSWORD` and `JWT_SECRET` (at least 32 characters) in `.env`. The chat assistant also needs `GEMINI_API_KEY`.

The app is at http://localhost:3000 and Grafana is at http://localhost:5001. Sample accounts are in `database/seed/users.js`.

MongoDB doesn't start on Linux kernels 6.19 to 7.0.13. If the `mongodb` container stops right away, update Docker Desktop, or OrbStack to 2.2.2 or newer.

## Run the tests

```bash
(cd services && ./gradlew check)
(cd apps/web && npm ci && npm run typecheck)
(cd infrastructure/terraform/environments/production && terraform init -backend=false && terraform test)
```

## Deploy it

- [Architecture](docs/architecture.md)
- [IP plan](docs/ip-plan.md)
- [Setup](docs/setup.md)
- [Operations](docs/operations.md)

## What has been tested

The app runs locally with Docker Compose. Logging in, booking, cancelling and the chat were tested end to end in a browser, with a stand-in for Gemini. The Ansible roles for the servers, certificates, load balancers, registry and Kubernetes nodes were run on Ubuntu 24.04 containers, including a second run with no changes and a failover between the load balancers. Terraform passes its tests against a mocked Proxmox, the manifests and charts render, and the sharding script was run on a small sharded MongoDB.

Creating the cluster, installing the platform on it, registering the runner and the router scripts haven't been run on real hardware yet.

## Screenshots

![Screenshot](https://github.com/user-attachments/assets/0bda1612-95b6-4b95-9a83-e131f96b015b)
![Screenshot](https://github.com/user-attachments/assets/b5e2af7d-e3d3-4d94-bd2a-5904d8b5973d)
![Screenshot](https://github.com/user-attachments/assets/7b6dc3d1-18a0-46ff-925f-d2900de04ca7)
![Screenshot](https://github.com/user-attachments/assets/301b7871-75c4-438b-aebd-c8c6d454d746)
![Screenshot](https://github.com/user-attachments/assets/79e620e9-e73b-4297-bedd-3caceb4ebf46)
