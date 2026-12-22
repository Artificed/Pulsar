mock_provider "aws" {
  override_during = plan

  mock_data "aws_caller_identity" {
    defaults = {
      account_id = "123456789012"
    }
  }

  mock_data "aws_iam_policy_document" {
    defaults = {
      json = "{}"
    }
  }

  mock_data "aws_eks_addon_version" {
    defaults = {
      version = "v1.0.0-eksbuild.1"
    }
  }

  mock_resource "aws_subnet" {}
}

override_data {
  target          = data.aws_ssm_parameter.domain
  override_during = plan
  values = {
    insecure_value = "shop.example.org"
  }
}

override_data {
  target          = data.aws_ssm_parameter.backup_bucket
  override_during = plan
  values = {
    insecure_value = "pulsar-mongodb-backups-123"
  }
}

variables {
  admin_cidrs = ["203.0.113.7/32"]
}

run "api_only_answers_the_admin" {
  command = plan

  assert {
    condition     = aws_eks_cluster.main.vpc_config[0].public_access_cidrs == toset(["203.0.113.7/32"])
    error_message = "Only the addresses in admin_cidrs can reach the Kubernetes API from the internet."
  }

  assert {
    condition     = aws_eks_cluster.main.vpc_config[0].endpoint_private_access
    error_message = "The nodes need the private endpoint of the Kubernetes API."
  }
}

run "refuses_an_api_without_an_admin" {
  command = plan

  variables {
    admin_cidrs = []
  }

  expect_failures = [var.admin_cidrs]
}

run "refuses_an_api_open_to_everyone" {
  command = plan

  variables {
    admin_cidrs = ["203.0.113.7/32", "0.0.0.0/0"]
  }

  expect_failures = [var.admin_cidrs]
}

run "finds_what_the_foundation_created" {
  command = plan

  assert {
    condition     = data.aws_ssm_parameter.domain.name == "/pulsar/domain" && data.aws_route53_zone.main.name == "shop.example.org"
    error_message = "The zone has to be the one for the domain in the parameter."
  }

  assert {
    condition     = data.aws_ssm_parameter.backup_bucket.name == "/pulsar/backup-bucket" && data.aws_s3_bucket.mongodb_backups.bucket == "pulsar-mongodb-backups-123"
    error_message = "The bucket has to be the one in the parameter."
  }
}

run "roles_only_work_for_their_own_service_account" {
  command = plan

  assert {
    condition = {
      for role, identity in local.pod_identities : role => [
        for service_account in identity.service_accounts : "${identity.namespace}/${service_account}"
      ]
      } == {
      cert-manager             = ["cert-manager/cert-manager"]
      ebs-csi                  = ["kube-system/ebs-csi-controller-sa"]
      external-dns             = ["external-dns/external-dns"]
      external-secrets         = ["external-secrets/external-secrets"]
      karpenter                = ["kube-system/karpenter"]
      load-balancer-controller = ["kube-system/aws-load-balancer-controller"]
      mongodb-backup           = ["mongodb/mongodb", "mongodb/psmdb-operator"]
    }
    error_message = "Each role is for its own controller."
  }

  assert {
    condition = {
      for condition in one(data.aws_iam_policy_document.pod_identity_assume["mongodb-backup"].statement[*].condition) :
      "${condition.test} ${condition.variable}" => join(" ", condition.values)
      } == {
      "StringEquals aws:RequestTag/eks-cluster-name"           = "pulsar"
      "StringEquals aws:RequestTag/kubernetes-namespace"       = "mongodb"
      "StringEquals aws:RequestTag/kubernetes-service-account" = "mongodb psmdb-operator"
    }
    error_message = "A role can only be used by the service accounts it was made for."
  }

  assert {
    condition = toset([
      for association in aws_eks_pod_identity_association.this : "${association.namespace}/${association.service_account}"
      ]) == toset([
      "cert-manager/cert-manager",
      "external-dns/external-dns",
      "external-secrets/external-secrets",
      "kube-system/aws-load-balancer-controller",
      "kube-system/karpenter",
      "mongodb/mongodb",
      "mongodb/psmdb-operator",
    ])
    error_message = "Every controller that calls AWS needs a role."
  }

  assert {
    condition     = one(aws_eks_addon.ebs_csi.pod_identity_association[*].service_account) == "ebs-csi-controller-sa"
    error_message = "The EBS driver needs a role to create volumes."
  }
}

run "pods_cant_borrow_the_role_of_their_node" {
  command = plan

  assert {
    condition     = one(aws_launch_template.system.metadata_options[*].http_tokens) == "required" && one(aws_launch_template.system.metadata_options[*].http_put_response_hop_limit) == 1
    error_message = "Pods can't reach the instance metadata of their node."
  }

  assert {
    condition     = length(aws_eks_node_group.system.launch_template) == 1
    error_message = "The nodes have to use the launch template."
  }
}

run "controllers_only_reach_what_they_need" {
  command = plan

  override_resource {
    target          = aws_iam_role.node
    override_during = plan
    values = {
      arn = "arn:aws:iam::123456789012:role/pulsar-node"
    }
  }

  assert {
    condition     = one(data.aws_iam_policy_document.external_secrets.statement[*].resources) == toset(["arn:aws:ssm:ap-southeast-3:123456789012:parameter/pulsar/*"])
    error_message = "External Secrets can only read the parameters of Pulsar."
  }

  assert {
    condition = alltrue([
      for statement in data.aws_iam_policy_document.mongodb_backup.statement :
      alltrue([for resource in statement.resources : startswith(resource, data.aws_s3_bucket.mongodb_backups.arn)])
    ])
    error_message = "MongoDB can only reach its own backup bucket."
  }

  assert {
    condition = alltrue([
      for statement in concat(data.aws_iam_policy_document.cert_manager.statement, data.aws_iam_policy_document.external_dns.statement) :
      statement.resources == toset([data.aws_route53_zone.main.arn]) if contains(statement.actions, "route53:ChangeResourceRecordSets")
    ])
    error_message = "DNS records can only change in the zone of Pulsar."
  }

  assert {
    condition = {
      for statement in data.aws_iam_policy_document.external_dns.statement : one(statement.actions) => statement.resources
      } == {
      "route53:ListHostedZones"          = toset(["*"])
      "route53:ListTagsForResources"     = toset(["arn:aws:route53:::hostedzone/*"])
      "route53:ListResourceRecordSets"   = toset([data.aws_route53_zone.main.arn])
      "route53:ChangeResourceRecordSets" = toset([data.aws_route53_zone.main.arn])
    }
    error_message = "ExternalDNS has to find the zone by its tag and change the records in it."
  }

  assert {
    condition = [
      for statement in data.aws_iam_policy_document.cert_manager.statement : {
        for condition in statement.condition : condition.variable => join(" ", condition.values)
      } if contains(statement.actions, "route53:ChangeResourceRecordSets")
      ] == [{
        "route53:ChangeResourceRecordSetsNormalizedRecordNames" = "_acme-challenge.*"
        "route53:ChangeResourceRecordSetsRecordTypes"           = "TXT"
    }]
    error_message = "cert-manager can only change the TXT records of certificate challenges."
  }

  assert {
    condition = [
      for statement in data.aws_iam_policy_document.karpenter.statement : statement.resources if contains(statement.actions, "iam:PassRole")
    ] == [toset(["arn:aws:iam::123456789012:role/pulsar-node"])]
    error_message = "Karpenter can only give new nodes the node role."
  }
}

run "karpenter_finds_its_resources" {
  command = plan

  assert {
    condition     = alltrue([for subnet in aws_subnet.private : lookup(subnet.tags, "karpenter.sh/discovery", "") == "pulsar"])
    error_message = "Karpenter finds the private subnets by their tag."
  }

  assert {
    condition     = alltrue([for subnet in aws_subnet.public : !contains(keys(subnet.tags), "karpenter.sh/discovery")])
    error_message = "Karpenter can't start nodes in a public subnet."
  }

  assert {
    condition     = aws_ec2_tag.cluster_security_group.key == "karpenter.sh/discovery" && aws_ec2_tag.cluster_security_group.value == "pulsar"
    error_message = "Karpenter finds the security group by its tag."
  }

  assert {
    condition     = aws_iam_instance_profile.node.name == "pulsar-node" && aws_sqs_queue.karpenter.name == "pulsar-karpenter"
    error_message = "The names have to match the ones in the Karpenter settings."
  }
}

run "nodes_stay_in_the_private_subnets" {
  command = plan

  assert {
    condition     = aws_eks_node_group.system.subnet_ids == toset(aws_subnet.private[*].id)
    error_message = "The nodes belong in the private subnets."
  }

  assert {
    condition     = alltrue([for subnet in concat(aws_subnet.public, aws_subnet.private) : !subnet.map_public_ip_on_launch])
    error_message = "Nothing gets a public address when it starts."
  }

  assert {
    condition     = length(distinct(aws_subnet.private[*].availability_zone)) == 3
    error_message = "The members of a MongoDB replica set need three zones."
  }
}

run "load_balancers_find_the_right_subnets" {
  command = plan

  assert {
    condition = alltrue(concat(
      [for subnet in aws_subnet.public : lookup(subnet.tags, "kubernetes.io/role/elb", "") == "1"],
      [for subnet in aws_subnet.private : lookup(subnet.tags, "kubernetes.io/role/internal-elb", "") == "1"],
    ))
    error_message = "Public subnets are for public load balancers and private subnets for internal ones."
  }
}

run "network_policies_are_enforced" {
  command = plan

  assert {
    condition     = jsondecode(aws_eks_addon.vpc_cni.configuration_values).enableNetworkPolicy == "true"
    error_message = "Network policies have to be turned on in the VPC CNI."
  }
}

run "an_upgrade_takes_the_nodes_and_addons_along" {
  command = plan

  variables {
    kubernetes_version = "1.37"
  }

  assert {
    condition     = aws_eks_node_group.system.version == "1.37"
    error_message = "The nodes have to follow the version of the cluster."
  }

  assert {
    condition     = aws_eks_node_group.system.update_config[0].update_strategy == "MINIMAL"
    error_message = "An upgrade has to replace the nodes without adding more of them first."
  }

  assert {
    condition     = alltrue([for addon in data.aws_eks_addon_version.this : addon.kubernetes_version == "1.37"])
    error_message = "The add-ons have to follow the version of the cluster."
  }

  assert {
    condition = alltrue([
      for addon in [
        aws_eks_addon.coredns,
        aws_eks_addon.ebs_csi,
        aws_eks_addon.kube_proxy,
        aws_eks_addon.pod_identity_agent,
        aws_eks_addon.vpc_cni,
      ] : addon.addon_version == data.aws_eks_addon_version.this[addon.addon_name].version
    ])
    error_message = "Every add-on needs the version AWS recommends for it."
  }
}

run "never_pays_for_extended_support" {
  command = plan

  assert {
    condition     = one(aws_eks_cluster.main.upgrade_policy[*].support_type) == "STANDARD"
    error_message = "The cluster can't move to paid extended support."
  }
}
