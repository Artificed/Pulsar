variable "name" {
  description = "VM name, also used as the hostname."
  type        = string
}

variable "vm_id" {
  description = "Proxmox VM ID."
  type        = number
}

variable "node_name" {
  description = "Proxmox node the VM is created on."
  type        = string
}

variable "tags" {
  description = "Proxmox tags."
  type        = list(string)
  default     = []
}

variable "cores" {
  description = "vCPU cores."
  type        = number
}

variable "memory_mb" {
  description = "Memory in MiB."
  type        = number
}

variable "disk_gb" {
  description = "Root disk size in GiB."
  type        = number
}

variable "datastore_id" {
  description = "Datastore for the root and cloud-init disks."
  type        = string
}

variable "image_id" {
  description = "Cloud image to import as the root disk."
  type        = string
}

variable "bridge" {
  description = "Network bridge."
  type        = string
}

variable "ipv4_address" {
  description = "Static address in CIDR notation."
  type        = string

  validation {
    condition     = can(cidrhost(var.ipv4_address, 0))
    error_message = "ipv4_address must be in CIDR notation, for example 192.168.100.31/24."
  }
}

variable "ipv4_gateway" {
  description = "Default gateway."
  type        = string
}

variable "dns_domain" {
  description = "DNS search domain."
  type        = string
}

variable "dns_servers" {
  description = "DNS servers."
  type        = list(string)
}

variable "username" {
  description = "Admin user created by cloud-init."
  type        = string
}

variable "ssh_public_keys" {
  description = "SSH public keys for the admin user."
  type        = list(string)
}

variable "protection" {
  description = "Block deletion of the VM in Proxmox."
  type        = bool
  default     = true
}
