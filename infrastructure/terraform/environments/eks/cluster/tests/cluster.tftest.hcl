mock_provider "aws" {
  override_during = plan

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

variables {
  admin_cidrs = ["203.0.113.7/32"]
}

run "nodes_stay_in_private_subnets_across_three_zones" {
  command = plan

  assert {
    condition     = aws_eks_node_group.system.subnet_ids == toset(aws_subnet.private[*].id)
    error_message = "The nodes belong in the private subnets."
  }

  assert {
    condition     = length(distinct(aws_subnet.private[*].availability_zone)) == 3
    error_message = "The members of a MongoDB replica set need three zones."
  }
}

run "refuses_an_api_open_to_everyone" {
  command = plan

  variables {
    admin_cidrs = ["0.0.0.0/0"]
  }

  expect_failures = [var.admin_cidrs]
}

run "refuses_an_api_without_an_admin" {
  command = plan

  variables {
    admin_cidrs = []
  }

  expect_failures = [var.admin_cidrs]
}
