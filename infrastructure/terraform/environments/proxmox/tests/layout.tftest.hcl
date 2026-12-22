mock_provider "proxmox" {}

variables {
  proxmox_endpoint = "https://192.168.100.11:8006/"
  ssh_public_keys  = ["ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIExample test"]
}

run "survives_losing_one_proxmox_node" {
  command = plan

  assert {
    condition = alltrue([
      for role in local.spread_roles : length(distinct([
        for vm in local.virtual_machines : vm.node if vm.role == role
        ])) == length([
        for vm in local.virtual_machines : vm if vm.role == role
      ])
    ])
    error_message = "VMs that share a role must start on different Proxmox nodes."
  }

  assert {
    condition     = length([for vm in local.virtual_machines : vm if vm.role == "control_plane"]) == 3
    error_message = "etcd needs three control planes to survive losing one."
  }

  assert {
    condition     = length([for vm in local.virtual_machines : vm if vm.role == "worker"]) >= 3
    error_message = "The three-member MongoDB replica sets need three workers."
  }

  assert {
    condition     = alltrue([for rule in proxmox_harule.spread : rule.affinity == "negative"])
    error_message = "Failover must keep VMs of the same role apart."
  }
}

run "addresses_follow_the_ip_plan" {
  command = plan

  assert {
    condition     = length(distinct(values(output.addresses))) == length(local.virtual_machines)
    error_message = "Every VM needs its own address."
  }

  assert {
    condition     = output.addresses["cp1"] == "192.168.100.31" && output.addresses["registry"] == "192.168.100.51"
    error_message = "Addresses must match docs/proxmox-ip-plan.md."
  }
}

run "keeps_three_nightly_backups" {
  command = plan

  assert {
    condition     = proxmox_backup_job.nightly.schedule == "00:00" && proxmox_backup_job.nightly.prune_backups["keep-last"] == "3"
    error_message = "Backups run at midnight and keep the last three."
  }
}
