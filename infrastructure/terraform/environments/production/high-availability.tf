resource "proxmox_haresource" "virtual_machine" {
  for_each = module.virtual_machine

  resource_id  = "vm:${each.value.vm_id}"
  state        = "started"
  max_restart  = 2
  max_relocate = 2
  comment      = each.key
}

resource "proxmox_harule" "spread" {
  for_each = local.spread_roles

  rule     = "spread-${replace(each.value, "_", "-")}"
  type     = "resource-affinity"
  affinity = "negative"

  resources = [
    for name, vm in local.virtual_machines :
    proxmox_haresource.virtual_machine[name].resource_id if vm.role == each.value
  ]
}
