locals {
  generated_parameters = {
    "jwt-secret"                     = 64
    "mongodb/users/booking-service"  = 32
    "mongodb/users/event-service"    = 32
    "mongodb/users/migrations"       = 32
    "mongodb/users/user-service"     = 32
    "mongodb/system/backup"          = 32
    "mongodb/system/cluster-admin"   = 32
    "mongodb/system/cluster-monitor" = 32
    "mongodb/system/database-admin"  = 32
    "mongodb/system/user-admin"      = 32
    "grafana/admin-password"         = 32
    "kiali/signing-key"              = 32
  }
}

ephemeral "random_password" "generated" {
  for_each = local.generated_parameters

  length  = each.value
  special = false
}

resource "aws_ssm_parameter" "generated" {
  for_each = local.generated_parameters

  name             = "/${var.project}/${each.key}"
  type             = "SecureString"
  allowed_pattern  = "^[A-Za-z0-9]{${each.value}}$"
  value_wo         = ephemeral.random_password.generated[each.key].result
  value_wo_version = 1
}

resource "aws_ssm_parameter" "gemini_api_key" {
  name             = "/${var.project}/gemini-api-key"
  type             = "SecureString"
  value_wo         = "placeholder"
  value_wo_version = 1
}

resource "aws_ssm_parameter" "smtp" {
  name = "/${var.project}/smtp"
  type = "SecureString"
  value_wo = jsonencode({
    alert_email_addresses = "alerts@example.com"
    from_address          = "grafana@example.com"
    host                  = "localhost:25"
    password              = "placeholder"
    user                  = "placeholder"
  })
  value_wo_version = 1
}
