resource "aws_iam_role_policy" "load_balancer_controller" {
  name   = "manage-load-balancers"
  role   = aws_iam_role.pod_identity["load-balancer-controller"].id
  policy = file("${path.module}/load-balancer-controller.json")
}
