data "aws_caller_identity" "current" {}

data "aws_route53_zone" "main" {
  name = var.domain
}

data "aws_s3_bucket" "mongodb_backups" {
  bucket = "${var.project}-mongodb-backups-${data.aws_caller_identity.current.account_id}"
}
