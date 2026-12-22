output "addresses" {
  description = "Static address of each VM."
  value       = { for name, vm in module.virtual_machine : name => vm.ipv4_address }
}
