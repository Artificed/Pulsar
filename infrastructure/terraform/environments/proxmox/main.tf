resource "proxmox_download_file" "ubuntu" {
  for_each = local.proxmox_nodes

  node_name    = each.value
  datastore_id = var.image_datastore
  content_type = "import"
  url          = var.cloud_image_url
  file_name    = "noble-server-cloudimg-amd64.qcow2"
  overwrite    = false
}

module "virtual_machine" {
  source   = "../../modules/proxmox-virtual-machine"
  for_each = local.virtual_machines

  name      = each.key
  vm_id     = 1000 + each.value.host
  node_name = each.value.node
  tags      = [replace(each.value.role, "_", "-")]

  cores     = local.roles[each.value.role].cores
  memory_mb = local.roles[each.value.role].memory_mb
  disk_gb   = local.roles[each.value.role].disk_gb

  datastore_id = var.vm_datastore
  image_id     = proxmox_download_file.ubuntu[each.value.node].id

  bridge       = var.bridge
  ipv4_address = "${cidrhost(local.network.cidr, each.value.host)}/${local.prefix_length}"
  ipv4_gateway = local.network.gateway
  dns_domain   = local.network.domain
  dns_servers  = [local.network.gateway]

  username        = var.username
  ssh_public_keys = var.ssh_public_keys
}
