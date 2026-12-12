output "vm_id" {
  description = "Proxmox VM ID."
  value       = proxmox_virtual_environment_vm.this.vm_id
}

output "ipv4_address" {
  description = "Static address without the prefix length."
  value       = split("/", var.ipv4_address)[0]
}
