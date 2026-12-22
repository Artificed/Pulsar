# Proxmox

This sets the platform up on Proxmox, from empty machines to a running app. Addresses are in the [IP plan](proxmox-ip-plan.md), and the [EKS guide](eks.md) covers AWS.

You need:

- A MikroTik router with five Ethernet ports, RouterOS 7.25 or newer and the `wireless` package, which names the Wi-Fi interface `wlan1`. It has to be connected to the internet on `ether1`.
- A switch on `ether2` of the router, for the Proxmox machines and the storage server
- Four machines with Proxmox VE 9, each with an Intel Haswell, AMD Zen or newer CPU, at least 32 GB of memory and a spare disk
- Two S3 buckets, one with versioning turned on for the Terraform state and one for the MongoDB backups
- A storage server that all four Proxmox nodes can reach, for the VM backups
- Your own copy of this repository on GitHub
- Terraform and Ansible on your own machine

## 1. Router

Copy the example secrets and fill them in.

```bash
cd infrastructure/mikrotik
cp secrets.example.rsc secrets.rsc
```

The router needs a blank configuration on every port except `ether1`, which the scripts leave alone. Connect your machine to `ether4` and open WinBox. The port has no address yet, so pick the router by its MAC address under Neighbors. Drag the `.rsc` files into Files, open a terminal and run the import.

```
/import file-name=install.rsc
```

The router now gives your machine an address on the employee network, and it only accepts logins from there. `secrets.rsc` is deleted from the router when the import finishes, so delete your local copy too or keep it somewhere safe.

## 2. Proxmox

Give each machine its static address from the IP plan, then create the cluster on `pve1` and join the others to it.

```bash
pvecm create Pulsar-DC
```

```bash
pvecm add 192.168.100.11
```

VM disks have to be on storage that every node can reach, or failover won't work. This sets up Ceph on the spare disks. Run the first block on `pve1`, the second on the other three nodes and the third on `pve1` again.

```bash
pveceph install --repository no-subscription
pveceph init --network 192.168.100.0/24
pveceph mon create
pveceph osd create /dev/sdb
```

```bash
pveceph install --repository no-subscription
pveceph mon create
pveceph mgr create
pveceph osd create /dev/sdb
```

```bash
pveceph pool create ceph-vm --add_storages
```

Add the backup storage and let the nodes store cloud images.

```bash
pvesm add nfs backup --server <storage server> --export <path> --content backup
pvesm set local --content iso,vztmpl,import
```

Create an account and a token for Terraform.

```bash
pveum role add Terraform --privs "Datastore.Allocate Datastore.AllocateSpace Datastore.AllocateTemplate Datastore.Audit SDN.Use Sys.Audit Sys.Console Sys.Modify VM.Allocate VM.Audit VM.Clone VM.Config.CDROM VM.Config.CPU VM.Config.Cloudinit VM.Config.Disk VM.Config.HWType VM.Config.Memory VM.Config.Network VM.Config.Options VM.GuestAgent.Audit VM.Migrate VM.PowerMgmt"
pveum user add terraform@pve
pveum acl modify / --users terraform@pve --roles Terraform
pveum user token add terraform@pve terraform --privsep 0
```

Proxmox signs its own certificates, so copy its certificate authority and add it to your system's trusted certificates.

```bash
scp root@192.168.100.11:/etc/pve/pve-root-ca.pem .
```

## 3. Virtual machines

```bash
cd infrastructure/terraform/environments/proxmox
cp backend.example.hcl backend.hcl
cp terraform.example.tfvars terraform.tfvars
```

Put your bucket in `backend.hcl` and your SSH public key in `terraform.tfvars`. The credentials come from the environment.

```bash
export PROXMOX_VE_API_TOKEN='terraform@pve!terraform=<token>'
export AWS_ACCESS_KEY_ID=<key> AWS_SECRET_ACCESS_KEY=<secret>

terraform init -backend-config=backend.hcl
terraform plan -out=proxmox.tfplan
terraform apply proxmox.tfplan
```

## 4. Servers and cluster

In the GitHub settings of your repository, under Actions, General, require approval for all external contributors. The playbook connects a runner to the repository, and nobody else's pull request should run on it.

```bash
cd infrastructure/ansible
ansible-galaxy collection install -r requirements.yaml
cp vault.example.yaml inventory/proxmox/group_vars/all/vault.yaml
```

Set `github_repository` in `inventory/proxmox/group_vars/all/main.yaml` to your repository, replace `https://github.com/Artificed/Pulsar.git` with its address in `kubernetes/argocd` and `kubernetes/clusters`, and put the name and region of the backup bucket in `kubernetes/clusters/proxmox/values/mongodb.yaml`. Fill in `vault.yaml`, then encrypt it.

| Value | How to get it |
|---|---|
| `vault_etcd_encryption_key` | `openssl rand -base64 32` |
| Passwords and `vault_jwt_secret` | `openssl rand -hex 32` |
| `vault_github_token` | Fine-grained GitHub token for this repository with write access to Administration |
| `vault_gemini_api_key` | Google AI Studio |
| `vault_mongodb_backup_s3` | Access key of an AWS user that can list, read, write and delete in the backup bucket |
| `vault_smtp` | Your mail provider, with an app password for Gmail |

```bash
ansible-vault encrypt inventory/proxmox/group_vars/all/vault.yaml
ansible-playbook site.yaml --ask-vault-pass
```

The playbook can be run again at any time. To run one part of it, add one of these tags:

| Tag | What it sets up |
|---|---|
| `common` | Base packages, SSH and security updates |
| `certificates` | Internal certificate authority |
| `load_balancer` | HAProxy and Keepalived |
| `registry` | Image registry |
| `kubernetes` | Nodes, control plane and workers |
| `platform` | Cilium, secrets and Argo CD, which installs the rest |
| `runner` | GitHub Actions runner that builds the images |

## 5. Deployment

In the GitHub repository settings, under Secrets and variables, Actions, add a variable called `DEPLOY_PROXMOX` set to `true`. Then run the Pipeline workflow from the Actions tab. It builds every image and commits their tags, and Argo CD starts the services. After that, every push to `main` releases the services it changed.

To get version updates, install the Renovate app from the GitHub Marketplace on the repository. Its settings are in `renovate.json`.

The pipeline pushes that commit to `main` as `github-actions[bot]`, so a branch protection rule on `main` has to let it through.

## 6. Check it

Copy the cluster access file and the certificate authority from `cp1`.

```bash
scp pulsar@192.168.100.31:.kube/config ~/.kube/pulsar-proxmox
scp pulsar@192.168.100.31:/usr/local/share/ca-certificates/pulsar-ca.crt .
export KUBECONFIG=~/.kube/pulsar-proxmox

kubectl get nodes
kubectl --namespace argocd get applications
kubectl --namespace pulsar get rollouts
kubectl --namespace mongodb get psmdb
```

Add `pulsar-ca.crt` to your system's trusted certificates, then open https://app.pulsar.local, https://grafana.pulsar.local and https://argocd.pulsar.local. The Grafana user is `monitoring`.
