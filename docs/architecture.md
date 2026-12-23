# Architecture

![EKS architecture](images/architecture-eks.png)

## EKS

The nodes and pods are in private subnets across three zones. Karpenter runs on a small managed node group, adds Graviton instances for whatever doesn't fit there and removes the ones it can empty. It replaces one node at a time, and the members of a MongoDB replica set run in different zones.

A Network Load Balancer sends traffic straight to the gateway pods along with the visitor's address. A gateway pod that gets replaced keeps answering for three minutes, while the load balancer moves new connections to the others. Only the app can be reached from outside, so Grafana, Argo CD and Kiali open through a port forward.

Terraform generates the passwords and stores them in Parameter Store, and External Secrets turns them into Kubernetes secrets. The controllers that call AWS each have their own IAM role through Pod Identity, and the pipeline pushes images to ECR with a role it gets through OpenID Connect.

Let's Encrypt issues the certificate of the app, and cert-manager proves the domain with a DNS record. MongoDB's certificates come from a certificate authority that every new cluster makes for itself, and trust-manager copies its public certificate to the services.

The AWS account number, the domain and the name of the backup bucket aren't in Git. `scripts/eks-up.sh` reads them from AWS and puts them into the root application, which uses them in place of the examples in `kubernetes/clusters/eks`.

## Service mesh

Istio encrypts all traffic between the services with mutual TLS. Calls that aren't in this table are refused, both by Istio and by network policies.

| Service | Accepts |
|---|---|
| web | Ingress gateway |
| auth-service | `POST /auth/*` from the ingress gateway, `POST /auth/validate` from web |
| event-service | `GET /events` from the ingress gateway, MCP from web, gRPC from booking-service |
| booking-service | `/bookings` from the ingress gateway, MCP from web |
| user-service | gRPC from auth-service and booking-service |

The proxies close idle connections to a service after four seconds, one second before the web server would close them itself.

The only outside address the services can call is the Gemini API, and only from web.

Each gateway pod takes up to 10 logins or registrations and 20 chat messages a minute from one address, along with 120 batches of traces and 120 of logs from the browser. Anything above that gets a 429.

## Delivery

Argo CD installs everything on the cluster from this repository and puts back whatever gets changed by hand. A root application creates one application for each chart and each folder of manifests, in order. EKS starts with Karpenter, External Secrets, certificates, the load balancer controller and the mesh, while Proxmox starts with networking and then gets storage, certificates and the mesh. After that come monitoring and MongoDB, and the services last. On EKS, `scripts/eks-up.sh` only creates the cluster and installs Argo CD. On Proxmox, Ansible only installs Cilium and Argo CD and creates the secrets from the vault.

`kubernetes/argocd` has the applications both clusters share. `kubernetes/clusters/eks` and `kubernetes/clusters/proxmox` add the ones only that cluster needs, along with its settings, storage, certificates and gateway.

The pipeline never touches the cluster. It builds an image for each service whose code changed, tags it with the commit it was built from and commits the new tag to `main`, and Argo CD rolls it out.

Each service is an Argo Rollouts canary. A new version gets 10%, 25% and then 50% of requests for 90 seconds each, with Istio splitting the traffic from outside and from other services between the stable and the canary version. Argo Rollouts reads the canary's error rate from Prometheus every 30 seconds, and when more than 1% of its requests fail, all traffic goes back to the stable version and the canary is removed.

## Supply chain

Trivy scans every image before it's pushed and stops the release when it finds a high or critical vulnerability that has a fix. On pull requests it scans the Terraform code, the Dockerfiles, the service manifests and the images of the services that changed.

Kyverno refuses pods in the `pulsar` namespace whose images come from anywhere but ECR, or the private registry on Proxmox, apart from the Istio sidecar. It also refuses images tagged `latest` and containers without CPU and memory requests and a memory limit.

Renovate opens pull requests on Monday mornings for new chart, image, action and library versions that are at least a week old.

## Data

MongoDB runs on the Percona operator with two shards and a config server, each a replica set of three, behind two mongos routers. Members of a replica set run in different zones, or on different workers on Proxmox. A backup goes to S3 every night at 01:00, and the last seven are kept.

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

Grafana emails the team when a node's CPU or memory stays above 90% for five minutes, or when a service logs more than ten errors in a minute. Kiali shows the mesh, and on Proxmox Hubble shows network flows.

## Logins

`auth-service` gives out an access token that lasts an hour and a refresh token that lasts a day. The frontend swaps the refresh token for a new pair when the access token runs out.

The booking service checks the access token on every request and takes the user from it. People can only see, make and cancel their own bookings, and a booking that belongs to someone else looks like it doesn't exist.

The chat asks `auth-service` who the token belongs to, then passes it on to the booking service, which checks it again. Without a login the assistant can only look up events. It can't create or delete events for anyone.

## Proxmox

![Proxmox architecture](images/architecture-proxmox.png)

### Network

The MikroTik router keeps servers, employees, guests and Wi-Fi on separate networks. Employees can reach the servers, while guests and Wi-Fi can only reach the app through the load balancers. From the internet, only ports 80 and 443 are forwarded, and the gateway refuses Grafana and Argo CD to everyone except employees and servers.

SSH and WinBox are only open to the employee network, and a device that makes more than five login attempts in a minute is blocked for an hour. The router's web pages aren't counted, because loading one page opens several connections.

### Virtual machines

Four Proxmox nodes form the `Pulsar-DC` cluster. VMs with the same role start on different nodes, and failover keeps them apart when a node goes down. Every VM is backed up at midnight, and the last three backups are kept.

### Load balancing

`lb1` and `lb2` run HAProxy and share 192.168.100.20 through Keepalived. Port 6443 goes to the control planes that pass a readiness check, and ports 80 and 443 go to the Istio ingress gateway, which gets its address from MetalLB.

### Kubernetes

The cluster has three control planes and three workers on containerd. Cilium handles pod networking and replaces kube-proxy. Ansible turns the passwords in the vault into the same Kubernetes secrets as on EKS. Secrets are encrypted in etcd, and the API server keeps an audit log.

Longhorn has two storage classes. `longhorn` keeps three copies of a volume and is used by the monitoring stack. `longhorn-local` keeps one copy on the same node as the pod and is used by MongoDB, which already replicates its own data.
