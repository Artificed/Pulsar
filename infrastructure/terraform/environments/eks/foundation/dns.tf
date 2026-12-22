resource "aws_route53_zone" "main" {
  name          = var.domain
  force_destroy = true

  tags = {
    Name    = var.domain
    Project = var.project
  }
}

resource "aws_ssm_parameter" "domain" {
  name           = "/${var.project}/domain"
  type           = "String"
  insecure_value = aws_route53_zone.main.name
}
