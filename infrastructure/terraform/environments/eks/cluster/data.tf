data "aws_caller_identity" "current" {}

data "aws_ssm_parameter" "domain" {
  name = "/${var.project}/domain"
}

data "aws_route53_zone" "main" {
  name = data.aws_ssm_parameter.domain.insecure_value
}

data "aws_ssm_parameter" "backup_bucket" {
  name = "/${var.project}/backup-bucket"
}

data "aws_s3_bucket" "mongodb_backups" {
  bucket = data.aws_ssm_parameter.backup_bucket.insecure_value
}
