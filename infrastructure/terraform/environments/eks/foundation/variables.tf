variable "region" {
  description = "AWS region."
  type        = string
  default     = "ap-southeast-3"
}

variable "project" {
  description = "Name prefix for every resource."
  type        = string
  default     = "pulsar"
}

variable "services" {
  description = "Services that get an image repository."
  type        = set(string)
  default = [
    "auth-service",
    "booking-service",
    "event-service",
    "user-service",
    "web",
  ]
}

variable "github_repository" {
  description = "GitHub repository that pushes the images."
  type        = string
  default     = "Artificed/Pulsar"
}

variable "domain" {
  description = "Domain the app is served under, such as pulsar.example.com."
  type        = string

  validation {
    condition     = can(regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$", var.domain))
    error_message = "The domain has to look like pulsar.example.com."
  }
}

variable "budget_email" {
  description = "Email address that gets the budget alerts."
  type        = string
}

variable "daily_budget_usd" {
  description = "Daily budget for the whole AWS account in US dollars."
  type        = number
  default     = 10
}

variable "monthly_budget_usd" {
  description = "Monthly budget for the whole AWS account in US dollars."
  type        = number
  default     = 30
}
