terraform {
  required_version = ">= 1.11"

  backend "s3" {}

  required_providers {
    proxmox = {
      source  = "bpg/proxmox"
      version = "~> 0.126"
    }
  }
}

provider "proxmox" {
  endpoint = var.proxmox_endpoint
}
