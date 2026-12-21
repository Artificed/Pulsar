# Architecture

![Architecture](images/architecture.png)

## Network

The MikroTik router keeps servers, employees, guests and Wi-Fi on separate networks. Employees can reach the servers, while guests and Wi-Fi can only reach the app through the load balancers. From the internet, only ports 80 and 443 are forwarded, and the gateway refuses Grafana and Argo CD to everyone except employees and servers.

SSH and WinBox are only open to the employee network, and a device that makes more than five login attempts in a minute is blocked for an hour. The router's web pages aren't counted, because loading one page opens several connections.

## Virtual machines

Four Proxmox nodes form the `Pulsar-DC` cluster. VMs with the same role start on different nodes, and failover keeps them apart when a node goes down. Every VM is backed up at midnight, and the last three backups are kept.

## Load balancing

`lb1` and `lb2` run HAProxy and share 192.168.100.20 through Keepalived. Port 6443 goes to the control planes that pass a readiness check, and ports 80 and 443 go to the Istio ingress gateway, which gets its address from MetalLB.

## Kubernetes

The cluster has three control planes and three workers on containerd. Cilium handles pod networking and replaces kube-proxy. Secrets are encrypted in etcd, and the API server keeps an audit log.

Longhorn has two storage classes. `longhorn` keeps three copies of a volume and is used by the monitoring stack. `longhorn-local` keeps one copy on the same node as the pod and is used by MongoDB, which already replicates its own data.

## Service mesh

Istio encrypts all traffic between the services with mutual TLS. Calls that aren't in this table are refused, both by Istio and by network policies.

| Service | Accepts |
|---|---|
| web | Ingress gateway |
| auth-service | `POST /auth/*` from the ingress gateway, `POST /auth/validate` from web |
| event-service | `GET /events` from the ingress gateway, MCP from web, gRPC from booking-service |
| booking-service | `/bookings` from the ingress gateway, MCP from web |
| user-service | gRPC from auth-service and booking-service |

The only outside address the services can call is the Gemini API, and only from web.

Each gateway pod takes up to 10 logins or registrations, 20 chat messages and 120 batches of browser telemetry a minute from one address. Anything above that gets a 429.

## Delivery

Argo CD installs everything on the cluster from this repository and puts back whatever gets changed by hand. A root application creates one application for each chart and each folder of manifests, in order: networking first, then storage, certificates and the mesh, then monitoring and MongoDB, and the services last. Ansible only installs Cilium and Argo CD, creates the secrets from the vault and hands over.

The pipeline never touches the cluster. It builds an image for each service whose code changed, tags it with the commit that last changed that service and commits the tag, and Argo CD rolls out that commit.

Each service is an Argo Rollouts canary. A new version gets 10%, 25% and then 50% of requests for 90 seconds each, with Istio splitting the traffic from outside and from other services between the stable and the canary version. Argo Rollouts reads the canary's error rate from Prometheus every 30 seconds, and when more than 1% of its requests fail, all traffic goes back to the stable version and the canary is removed.

## Supply chain

Trivy scans every image before it's pushed and stops the release when it finds a high or critical vulnerability that has a fix. It also scans the Terraform code, the Dockerfiles and the service manifests on every pull request.

Kyverno refuses pods in the `pulsar` namespace whose images come from anywhere but the private registry, apart from the Istio sidecar. It also refuses images tagged `latest` and containers without CPU and memory requests and a memory limit.

Renovate opens pull requests on Monday mornings for new chart, image, action and library versions that are at least a week old.

## Data

MongoDB runs on the Percona operator with two shards and a config server, each a replica set of three, behind two mongos routers. Members of a replica set run on different workers. A backup goes to S3 every night at 01:00, and the last seven are kept.

| Collection | Shard key |
|---|---|
| `pulsar_user_db.users` | `email`, unique |
| `pulsar_event_db.events` | `_id`, hashed |
| `pulsar_booking_db.bookings` | `userId`, hashed |

## Monitoring

The services and the browser send logs, metrics and traces to the collector gateway, and a collector on every node adds container logs and kubelet metrics. Whatever the browser sends is stored under the name `frontend`. Metrics go to Prometheus, logs to Loki and traces to Tempo.

| Dashboard | Shows |
|---|---|
| Infrastructure | CPU, memory, disk and network of each node |
| Service dependencies | Calls between services with their latency and failures |
| Application logs | Live ERROR and WARN lines |

Grafana emails the team when a node's CPU or memory stays above 90% for five minutes, or when a service logs more than ten errors in a minute. Kiali shows the mesh and Hubble shows network flows.

## Logins

`auth-service` gives out an access token that lasts an hour and a refresh token that lasts a day. The frontend swaps the refresh token for a new pair when the access token runs out.

The booking service checks the access token on every request and takes the user from it. People can only see, make and cancel their own bookings, and a booking that belongs to someone else looks like it doesn't exist.

The chat asks `auth-service` who the token belongs to, then passes it on to the booking service, which checks it again. Without a login the assistant can only look up events. It can't create or delete events for anyone.
