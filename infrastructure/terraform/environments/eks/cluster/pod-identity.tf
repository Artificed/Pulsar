locals {
  pod_identities = {
    cert-manager = {
      namespace        = "cert-manager"
      service_accounts = ["cert-manager"]
    }
    ebs-csi = {
      namespace        = "kube-system"
      service_accounts = ["ebs-csi-controller-sa"]
    }
    external-dns = {
      namespace        = "external-dns"
      service_accounts = ["external-dns"]
    }
    external-secrets = {
      namespace        = "external-secrets"
      service_accounts = ["external-secrets"]
    }
    karpenter = {
      namespace        = "kube-system"
      service_accounts = ["karpenter"]
    }
    load-balancer-controller = {
      namespace        = "kube-system"
      service_accounts = ["aws-load-balancer-controller"]
    }
    mongodb-backup = {
      namespace        = "mongodb"
      service_accounts = ["mongodb", "psmdb-operator"]
    }
  }
}

data "aws_iam_policy_document" "pod_identity_assume" {
  for_each = local.pod_identities

  statement {
    actions = ["sts:AssumeRole", "sts:TagSession"]

    principals {
      type        = "Service"
      identifiers = ["pods.eks.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:RequestTag/eks-cluster-name"
      values   = [var.project]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:RequestTag/kubernetes-namespace"
      values   = [each.value.namespace]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:RequestTag/kubernetes-service-account"
      values   = each.value.service_accounts
    }
  }
}

resource "aws_iam_role" "pod_identity" {
  for_each = local.pod_identities

  name               = "${var.project}-${each.key}"
  assume_role_policy = data.aws_iam_policy_document.pod_identity_assume[each.key].json

  tags = {
    Name = "${var.project}-${each.key}"
  }
}

resource "aws_eks_pod_identity_association" "this" {
  for_each = merge([
    for role, identity in local.pod_identities : {
      for service_account in identity.service_accounts : "${identity.namespace}/${service_account}" => {
        namespace       = identity.namespace
        service_account = service_account
        role            = role
      }
    } if role != "ebs-csi"
  ]...)

  cluster_name    = aws_eks_cluster.main.name
  namespace       = each.value.namespace
  service_account = each.value.service_account
  role_arn        = aws_iam_role.pod_identity[each.value.role].arn
}
