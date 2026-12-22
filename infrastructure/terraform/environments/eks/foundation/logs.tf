resource "aws_cloudwatch_log_group" "cluster" {
  name              = "/aws/eks/${var.project}/cluster"
  retention_in_days = 7

  tags = {
    Name = "${var.project}-cluster"
  }
}
