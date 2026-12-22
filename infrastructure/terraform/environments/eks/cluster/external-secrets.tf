data "aws_iam_policy_document" "external_secrets" {
  statement {
    actions   = ["ssm:GetParameter"]
    resources = ["arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter/${var.project}/*"]
  }
}

resource "aws_iam_role_policy" "external_secrets" {
  name   = "read-parameters"
  role   = aws_iam_role.pod_identity["external-secrets"].id
  policy = data.aws_iam_policy_document.external_secrets.json
}
