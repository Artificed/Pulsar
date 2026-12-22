mock_provider "aws" {
  override_during = plan

  mock_data "aws_iam_policy_document" {
    defaults = {
      json = "{}"
    }
  }

  mock_resource "aws_ecr_repository" {}

  mock_resource "aws_s3_bucket" {}
}

variables {
  budget_email = "you@example.com"
  domain       = "shop.example.org"
}

run "only_the_main_branch_can_push_images" {
  command = plan

  assert {
    condition     = length(data.aws_iam_policy_document.github_actions_assume.statement) == 1
    error_message = "Only GitHub Actions can use the push role."
  }

  assert {
    condition = [
      for condition in data.aws_iam_policy_document.github_actions_assume.statement[0].condition : condition.values
      if condition.test == "StringEquals" && condition.variable == "token.actions.githubusercontent.com:sub"
    ] == [tolist(["repo:Artificed/Pulsar:ref:refs/heads/main"])]
    error_message = "The push role is only for the main branch of Artificed/Pulsar."
  }

  assert {
    condition = [
      for condition in data.aws_iam_policy_document.github_actions_assume.statement[0].condition : condition.values
      if condition.test == "StringEquals" && condition.variable == "token.actions.githubusercontent.com:aud"
    ] == [tolist(["sts.amazonaws.com"])]
    error_message = "The push role only takes tokens made for AWS."
  }
}

run "github_can_only_reach_the_service_repositories" {
  command = plan

  assert {
    condition = alltrue([
      for statement in data.aws_iam_policy_document.github_ecr_push.statement :
      statement.actions == toset(["ecr:GetAuthorizationToken"]) || statement.resources == toset([for repository in aws_ecr_repository.this : repository.arn])
    ])
    error_message = "The push role can only reach the repositories of the services."
  }
}

run "images_cant_be_replaced" {
  command = plan

  assert {
    condition = toset([for repository in aws_ecr_repository.this : repository.name]) == toset([
      "pulsar/auth-service",
      "pulsar/booking-service",
      "pulsar/event-service",
      "pulsar/user-service",
      "pulsar/web",
    ])
    error_message = "Every service needs its own repository."
  }

  assert {
    condition     = alltrue([for repository in aws_ecr_repository.this : repository.image_tag_mutability == "IMMUTABLE"])
    error_message = "An image tag can't be used twice."
  }
}

run "every_parameter_exists" {
  command = plan

  assert {
    condition = toset(concat(
      [for parameter in aws_ssm_parameter.generated : parameter.name],
      [aws_ssm_parameter.gemini_api_key.name, aws_ssm_parameter.smtp.name],
      )) == toset([
      "/pulsar/gemini-api-key",
      "/pulsar/grafana/admin-password",
      "/pulsar/jwt-secret",
      "/pulsar/kiali/signing-key",
      "/pulsar/mongodb/system/backup",
      "/pulsar/mongodb/system/cluster-admin",
      "/pulsar/mongodb/system/cluster-monitor",
      "/pulsar/mongodb/system/database-admin",
      "/pulsar/mongodb/system/user-admin",
      "/pulsar/mongodb/users/booking-service",
      "/pulsar/mongodb/users/event-service",
      "/pulsar/mongodb/users/migrations",
      "/pulsar/mongodb/users/user-service",
      "/pulsar/smtp",
    ])
    error_message = "The parameters have to match the ones External Secrets reads."
  }

  assert {
    condition = alltrue([
      for parameter in concat(values(aws_ssm_parameter.generated), [aws_ssm_parameter.gemini_api_key, aws_ssm_parameter.smtp]) :
      parameter.type == "SecureString"
    ])
    error_message = "Every parameter has to be encrypted."
  }
}

run "secrets_stay_out_of_the_state" {
  command = plan

  assert {
    condition     = alltrue([for parameter in aws_ssm_parameter.generated : parameter.value_wo_version != null])
    error_message = "Generated secrets have to be written with value_wo."
  }

  assert {
    condition = alltrue([
      for parameter in [aws_ssm_parameter.gemini_api_key, aws_ssm_parameter.smtp] : parameter.value_wo_version == 1
    ])
    error_message = "A new value_wo_version replaces the value that was set by hand."
  }
}

run "generated_secrets_fit_the_apps_that_use_them" {
  command = plan

  assert {
    condition     = aws_ssm_parameter.generated["kiali/signing-key"].allowed_pattern == "^[A-Za-z0-9]{32}$"
    error_message = "Kiali only accepts a signing key of 16, 24 or 32 characters, and this one has 32."
  }

  assert {
    condition = alltrue([
      for parameter in aws_ssm_parameter.generated : can(regex("^\\^\\[A-Za-z0-9\\]\\{(3[2-9]|[4-9][0-9])\\}\\$$", parameter.allowed_pattern))
    ])
    error_message = "Generated secrets need at least 32 characters and can only have letters and digits."
  }
}

run "the_cluster_finds_the_domain_and_the_backups" {
  command = plan

  assert {
    condition     = aws_route53_zone.main.name == "shop.example.org"
    error_message = "The zone has to be for the domain of the app."
  }

  assert {
    condition     = aws_route53_zone.main.tags["Project"] == "pulsar"
    error_message = "ExternalDNS finds the zone by this tag."
  }

  assert {
    condition     = aws_ssm_parameter.domain.name == "/pulsar/domain" && aws_ssm_parameter.domain.insecure_value == "shop.example.org"
    error_message = "The cluster and the scripts read the domain from this parameter."
  }

  assert {
    condition     = aws_ssm_parameter.backup_bucket.name == "/pulsar/backup-bucket" && aws_ssm_parameter.backup_bucket.insecure_value == aws_s3_bucket.mongodb_backups.id
    error_message = "The cluster and the start script read the name of the backup bucket from this parameter."
  }
}

run "refuses_an_address_instead_of_a_domain" {
  command = plan

  variables {
    domain = "https://pulsar.example.com"
  }

  expect_failures = [var.domain]
}

run "backups_stay_private" {
  command = plan

  assert {
    condition     = aws_s3_bucket.mongodb_backups.bucket_prefix == "pulsar-mongodb-backups-"
    error_message = "The name of the bucket needs its own ending, because all of S3 shares the names."
  }

  assert {
    condition = alltrue([
      aws_s3_bucket_public_access_block.mongodb_backups.block_public_acls,
      aws_s3_bucket_public_access_block.mongodb_backups.block_public_policy,
      aws_s3_bucket_public_access_block.mongodb_backups.ignore_public_acls,
      aws_s3_bucket_public_access_block.mongodb_backups.restrict_public_buckets,
    ])
    error_message = "Nobody outside the account can open the backups."
  }

  assert {
    condition     = one(aws_s3_bucket_lifecycle_configuration.mongodb_backups.rule[0].expiration[*].days) == 30
    error_message = "Backups stay for 30 days."
  }
}

run "budgets_send_an_email" {
  command = plan

  assert {
    condition     = alltrue([for notification in aws_budgets_budget.daily.notification : notification.notification_type == "ACTUAL"])
    error_message = "AWS has no forecasts for a daily budget."
  }

  assert {
    condition = alltrue([
      for budget in [aws_budgets_budget.daily, aws_budgets_budget.monthly] : anytrue([
        for notification in budget.notification :
        notification.notification_type == "ACTUAL" && notification.threshold <= 100 && contains(notification.subscriber_email_addresses, "you@example.com")
      ])
    ])
    error_message = "Each budget has to send an email before the money runs out."
  }
}
