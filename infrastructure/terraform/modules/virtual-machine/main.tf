resource "proxmox_virtual_environment_vm" "this" {
  name          = var.name
  vm_id         = var.vm_id
  node_name     = var.node_name
  description   = "Managed by Terraform"
  tags          = sort(concat(["terraform"], var.tags))
  machine       = "q35"
  scsi_hardware = "virtio-scsi-single"
  on_boot       = true
  protection    = var.protection

  agent {
    enabled = true
    timeout = "30s"
  }

  cpu {
    cores = var.cores
    type  = "x86-64-v2-AES"
  }

  memory {
    dedicated = var.memory_mb
  }

  disk {
    datastore_id = var.datastore_id
    import_from  = var.image_id
    interface    = "scsi0"
    size         = var.disk_gb
    discard      = "on"
    iothread     = true
    ssd          = true
  }

  network_device {
    bridge = var.bridge
    model  = "virtio"
  }

  operating_system {
    type = "l26"
  }

  serial_device {}

  initialization {
    datastore_id = var.datastore_id

    dns {
      domain  = var.dns_domain
      servers = var.dns_servers
    }

    ip_config {
      ipv4 {
        address = var.ipv4_address
        gateway = var.ipv4_gateway
      }
    }

    user_account {
      username = var.username
      keys     = var.ssh_public_keys
    }
  }

  lifecycle {
    ignore_changes = [
      disk[0].import_from,
      node_name,
    ]
  }
}
