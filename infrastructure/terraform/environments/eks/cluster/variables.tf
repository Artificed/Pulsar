variable "region" {
  description = "AWS region."
  type        = string
  default     = "ap-southeast-3"
}

variable "project" {
  description = "Name of the cluster and name prefix for every resource."
  type        = string
  default     = "pulsar"
}

variable "kubernetes_version" {
  description = "Kubernetes version of the cluster and its nodes."
  type        = string
  default     = "1.36"
}

variable "admin_cidrs" {
  description = "Addresses that can reach the Kubernetes API from the internet, such as 203.0.113.7/32."
  type        = list(string)

  validation {
    condition     = length(var.admin_cidrs) > 0
    error_message = "At least one address is required."
  }

  validation {
    condition     = alltrue([for cidr in var.admin_cidrs : can(cidrnetmask(cidr))])
    error_message = "Every address has to be an IPv4 range such as 203.0.113.7/32."
  }

  validation {
    condition     = alltrue([for cidr in var.admin_cidrs : !endswith(cidr, "/0")])
    error_message = "The Kubernetes API can't be open to the whole internet."
  }
}

variable "vpc_cidr" {
  description = "CIDR block for the VPC."
  type        = string
  default     = "10.0.0.0/16"
}

variable "azs" {
  description = "Availability zones to spread the subnets across."
  type        = list(string)
  default     = ["ap-southeast-3a", "ap-southeast-3b", "ap-southeast-3c"]
}

variable "domain" {
  description = "Domain the app is served under."
  type        = string
  default     = "pulsar.example.com"
}
