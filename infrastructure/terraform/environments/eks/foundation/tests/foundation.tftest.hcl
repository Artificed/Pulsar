mock_provider "aws" {
  override_during = plan

  mock_data "aws_iam_policy_document" {
    defaults = {
      json = "{}"
    }
  }
}

variables {
  budget_email = "you@example.com"
  domain       = "shop.example.org"
}

run "only_the_main_branch_can_push_images" {
  command = plan

  assert {
    condition = [
      for condition in data.aws_iam_policy_document.github_actions_assume.statement[0].condition : condition.values
      if condition.test == "StringEquals" && condition.variable == "token.actions.githubusercontent.com:sub"
    ] == [tolist(["repo:Artificed/Pulsar:ref:refs/heads/main"])]
    error_message = "The push role is only for the main branch of Artificed/Pulsar."
  }
}

run "refuses_an_address_instead_of_a_domain" {
  command = plan

  variables {
    domain = "https://pulsar.example.com"
  }

  expect_failures = [var.domain]
}
