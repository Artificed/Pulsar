output "ecr_repository_urls" {
  description = "Image repository of each service."
  value       = { for service, repository in aws_ecr_repository.this : service => repository.repository_url }
}

output "github_ecr_push_role_arn" {
  description = "Role GitHub Actions uses to push images."
  value       = aws_iam_role.github_ecr_push.arn
}

output "name_servers" {
  description = "Name servers to add as NS records for the domain at the provider of its parent domain."
  value       = aws_route53_zone.main.name_servers
}

output "mongodb_backup_bucket" {
  description = "Bucket the MongoDB backups go to."
  value       = aws_s3_bucket.mongodb_backups.id
}
