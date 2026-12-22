resource "proxmox_backup_job" "nightly" {
  id       = "nightly"
  comment  = "Nightly backup of every VM"
  schedule = "00:00"
  storage  = var.backup_datastore
  all      = true
  mode     = "snapshot"
  compress = "zstd"

  prune_backups = {
    keep-last = "3"
  }
}
