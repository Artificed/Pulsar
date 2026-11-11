locals {
  network = {
    cidr    = "192.168.100.0/24"
    domain  = "pulsar.local"
    gateway = "192.168.100.1"
  }

  prefix_length = split("/", local.network.cidr)[1]

  roles = {
    load_balancer = { cores = 1, memory_mb = 1024, disk_gb = 16 }
    control_plane = { cores = 2, memory_mb = 4096, disk_gb = 40 }
    worker        = { cores = 4, memory_mb = 12288, disk_gb = 120 }
    registry      = { cores = 1, memory_mb = 2048, disk_gb = 100 }
    runner        = { cores = 2, memory_mb = 4096, disk_gb = 60 }
  }

  virtual_machines = {
    lb1      = { role = "load_balancer", host = 21, node = "pve1" }
    lb2      = { role = "load_balancer", host = 22, node = "pve2" }
    cp1      = { role = "control_plane", host = 31, node = "pve1" }
    cp2      = { role = "control_plane", host = 32, node = "pve2" }
    cp3      = { role = "control_plane", host = 33, node = "pve3" }
    worker1  = { role = "worker", host = 41, node = "pve1" }
    worker2  = { role = "worker", host = 42, node = "pve2" }
    worker3  = { role = "worker", host = 43, node = "pve3" }
    registry = { role = "registry", host = 51, node = "pve4" }
    runner   = { role = "runner", host = 52, node = "pve4" }
  }

  proxmox_nodes = toset([for vm in local.virtual_machines : vm.node])

  spread_roles = toset(["load_balancer", "control_plane", "worker"])
}
