# Operations

## Release a service

A push to `main` builds the services whose code changed since their last release and commits their new image tags to `kustomization.yaml` in `kubernetes/apps/overlays/eks` and `kubernetes/apps/overlays/proxmox`. Argo CD picks the commit up within a few minutes, and Argo Rollouts takes each new version through the canary steps in `kubernetes/apps/base/patches/rollout.yaml`. The error limit is in `kubernetes/apps/base/analysis.yaml`, and a canary that gets no requests goes back too.

To watch a rollout, skip its remaining steps or stop it, use the Argo Rollouts plugin for kubectl:

```bash
kubectl argo rollouts --namespace pulsar get rollout event-service --watch
kubectl argo rollouts --namespace pulsar promote event-service --full
kubectl argo rollouts --namespace pulsar abort event-service
```

To go back to an earlier version, revert the change itself and push. The pipeline then releases the old code as a new version.

```bash
git log --oneline -- services/event-service
git revert <commit>
git push
```

A release stops before the push when Trivy finds a high or critical vulnerability with a fix in an image. Update the base image or the library it names and push again.

When an image is gone from a registry, start the Pipeline workflow from the Actions tab. It builds every image that's missing.

One release waits for the images of both clusters. Set `DEPLOY_PROXMOX` to `false` while the build runner on Proxmox is down, or the EKS images wait for it too.

## Change the platform

Chart versions are in `kubernetes/argocd/applications` and their settings in `kubernetes/platform`, `kubernetes/observability` and `kubernetes/mongodb`. Anything only one cluster has is in `kubernetes/clusters/eks` or `kubernetes/clusters/proxmox`. Argo CD applies a change once it's on `main`, and it undoes changes made with `kubectl` or `helm`.

```bash
kubectl --namespace argocd get applications
```

An application that's still syncing can hold on to the chart version and settings it started with. When a fix you pushed doesn't reach it, open the application in Argo CD, click Syncing and press Terminate, and it starts again with the new ones. When the fix is in `kubernetes/argocd` or `kubernetes/clusters`, do that for `root` first.

## Open the dashboards

On EKS, every dashboard [needs a port forward](eks.md#open-the-dashboards). On Proxmox, Grafana is at https://grafana.pulsar.local and Argo CD at https://argocd.pulsar.local, and both only open from the employee and server networks, while Kiali and Hubble need a port forward.

The Argo CD user is `admin`, with this password:

```bash
kubectl --namespace argocd get secret argocd-initial-admin-secret --output jsonpath='{.data.password}' | base64 --decode
```

```bash
kubectl --namespace istio-system create token kiali
kubectl --namespace istio-system port-forward service/kiali 20001
```

```bash
kubectl --namespace kube-system port-forward service/hubble-ui 12000:80
```

Kiali is then at http://localhost:20001, where you log in with the token, and Hubble is at http://localhost:12000.

## Check MongoDB

```bash
password=$(kubectl --namespace mongodb get secret mongodb-users --output jsonpath='{.data.MONGODB_CLUSTER_ADMIN_PASSWORD}' | base64 --decode)

kubectl --namespace mongodb exec --stdin --tty pulsar-mongos-0 --container mongos -- \
  mongosh --host localhost --tls --tlsCAFile /etc/mongodb-ssl/ca.crt --username clusterAdmin --password "$password" --eval 'sh.status()'
```

If you change a script in `database`, push it and wait until Argo CD shows `mongodb-resources` as Unknown. Then delete the old job, and Argo CD creates it again with the new script.

```bash
kubectl --namespace mongodb delete job database-setup
```

## Restore MongoDB

List the backups and pick one that says `ready`.

```bash
kubectl --namespace mongodb get psmdb-backup
```

The restore replaces the data that's there now, and the app can't reach the database until it's done.

```bash
kubectl create --filename - <<EOF
apiVersion: psmdb.percona.com/v1
kind: PerconaServerMongoDBRestore
metadata:
  generateName: restore-
  namespace: mongodb
spec:
  clusterName: pulsar
  backupName: <backup name>
EOF

kubectl --namespace mongodb get psmdb-restore --watch
```

A rebuilt cluster doesn't list the old backups. Look up the name in the bucket, which is a date like `2026-12-17T18:00:00Z`, and replace the `backupName` line with the ones below. The name of the bucket is in the parameter `/pulsar/backup-bucket` on EKS and in `kubernetes/clusters/proxmox/values/mongodb.yaml` on Proxmox. The MongoDB passwords have to be the ones the old cluster had, which are in Parameter Store on EKS and in `vault.yaml` on Proxmox.

```yaml
  storageName: s3
  backupSource:
    type: logical
    destination: s3://<bucket>/<name>
```

## EKS

The [EKS guide](eks.md) covers starting, upgrading and deleting the cluster.

## Proxmox

### Renew the cluster certificates

The certificates that kubeadm makes last a year. Run this on a control plane to see when they expire:

```bash
sudo kubeadm certs check-expiration
```

Renew them on one control plane at a time, and wait until `kubectl get nodes` shows it as `Ready` before the next one.

```bash
sudo kubeadm certs renew all
sudo reboot
```

Then run the Kubernetes part of the playbook and copy the new access file to your machine.

```bash
ansible-playbook site.yaml --ask-vault-pass --tags kubernetes
scp pulsar@192.168.100.31:.kube/config ~/.kube/pulsar-proxmox
```

### Add a worker

1. Add the VM to `virtual_machines` in `infrastructure/terraform/environments/proxmox/locals.tf`.
2. Add its address to `infrastructure/ansible/inventory/proxmox/hosts.yaml` and to the [IP plan](proxmox-ip-plan.md).
3. Apply Terraform, then run the playbook.

### Restore a VM

Run this on the Proxmox node that holds the VM, here `worker1`.

```bash
ha-manager set vm:1041 --state disabled
qm wait 1041
qm set 1041 --protection 0
qmrestore /mnt/pve/backup/dump/<backup file> 1041 --force --storage ceph-vm
ha-manager set vm:1041 --state started
```

### Change bandwidth

Every network has a high queue (60M up, 80M down) and a normal one (10M both ways). Turn one on and the other off from the router.

```
/queue simple enable employees-normal
/queue simple disable employees-high
```

To give a single PC its own limit, put its queue above the one for its network.

```
/queue simple add name=pc-high target=192.168.10.25/32 max-limit=60M/80M place-before=[find name=employees-high]
```

### Turn the internet on or off

The router does this at 07:00 and 19:00 for employees, guests and Wi-Fi. The servers stay online. To do it by hand:

```
/system script run internet-off
/system script run internet-on
```

### Restore the router

The router emails a backup and a readable export every night at 02:00. Upload the backup file, then load it with the backup password.

```
/system backup load name=<backup file> password=<backup password>
```
