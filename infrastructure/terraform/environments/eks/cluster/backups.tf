data "aws_iam_policy_document" "mongodb_backup" {
  statement {
    actions   = ["s3:ListBucket"]
    resources = [data.aws_s3_bucket.mongodb_backups.arn]
  }

  statement {
    actions   = ["s3:DeleteObject", "s3:GetObject", "s3:PutObject"]
    resources = ["${data.aws_s3_bucket.mongodb_backups.arn}/*"]
  }
}

resource "aws_iam_role_policy" "mongodb_backup" {
  name   = "store-backups"
  role   = aws_iam_role.pod_identity["mongodb-backup"].id
  policy = data.aws_iam_policy_document.mongodb_backup.json
}
