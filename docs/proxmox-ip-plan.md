# Proxmox IP plan

## Networks

| Network | Range | Gateway | Router port | Addresses |
|---|---|---|---|---|
| Servers | 192.168.100.0/24 | 192.168.100.1 | ether2, ether3 | Static |
| Employees | 192.168.10.0/24 | 192.168.10.1 | ether4 | DHCP, .10 to .200 |
| Guests | 192.168.20.0/24 | 192.168.20.1 | ether5 | DHCP, .10 to .200 |
| Wi-Fi | 192.168.50.0/24 | 192.168.50.1 | wlan1 | DHCP, .2 to .50 |
| Kubernetes pods | 10.244.0.0/16 | | | Cilium |
| Kubernetes services | 10.96.0.0/12 | | | Kubernetes |

## Servers

| Address | Host | Proxmox node | VM ID |
|---|---|---|---|
| 192.168.100.1 | MikroTik router | | |
| 192.168.100.11 | pve1 | | |
| 192.168.100.12 | pve2 | | |
| 192.168.100.13 | pve3 | | |
| 192.168.100.14 | pve4 | | |
| 192.168.100.20 | Virtual IP of the load balancers | | |
| 192.168.100.21 | lb1 | pve1 | 1021 |
| 192.168.100.22 | lb2 | pve2 | 1022 |
| 192.168.100.31 | cp1 | pve1 | 1031 |
| 192.168.100.32 | cp2 | pve2 | 1032 |
| 192.168.100.33 | cp3 | pve3 | 1033 |
| 192.168.100.41 | worker1 | pve1 | 1041 |
| 192.168.100.42 | worker2 | pve2 | 1042 |
| 192.168.100.43 | worker3 | pve3 | 1043 |
| 192.168.100.51 | registry | pve4 | 1051 |
| 192.168.100.52 | runner | pve4 | 1052 |
| 192.168.100.200 | Istio ingress gateway | | |
| 192.168.100.200 to .220 | MetalLB pool | | |

## DNS names

| Name | Address |
|---|---|
| app.pulsar.local | 192.168.100.20 |
| grafana.pulsar.local | 192.168.100.20 |
| argocd.pulsar.local | 192.168.100.20 |
| registry.pulsar.local | 192.168.100.51 |

The router answers these names and forwards everything else to 1.1.1.1 and 9.9.9.9.
