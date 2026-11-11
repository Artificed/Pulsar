variable "proxmox_endpoint" {
  description = "Proxmox API URL. The API token is read from PROXMOX_VE_API_TOKEN."
  type        = string
}

variable "ssh_public_keys" {
  description = "SSH public keys allowed on every VM."
  type        = list(string)

  validation {
    condition     = length(var.ssh_public_keys) > 0
    error_message = "At least one SSH public key is required."
  }
}

variable "vm_datastore" {
  description = "Shared datastore for VM disks. Failover only works when every Proxmox node can reach it."
  type        = string
  default     = "ceph-vm"
}

variable "image_datastore" {
  description = "Datastore on each node that holds the cloud image."
  type        = string
  default     = "local"
}

variable "backup_datastore" {
  description = "Datastore for nightly backups."
  type        = string
  default     = "backup"
}

variable "bridge" {
  description = "Bridge connected to the server network."
  type        = string
  default     = "vmbr0"
}

variable "username" {
  description = "Admin user created on every VM."
  type        = string
  default     = "pulsar"
}

variable "cloud_image_url" {
  description = "Ubuntu cloud image."
  type        = string
  default     = "https://cloud-images.ubuntu.com/noble/current/noble-server-cloudimg-amd64.img"
}
