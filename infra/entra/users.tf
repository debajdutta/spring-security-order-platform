# Test users (one per role, plus one without a role) and their app-role assignments on the API.
#
# Portal: Users → <prefix>.paige@<domain>, ...;
#         Enterprise applications → <prefix>-order-service-api → Users and groups (who has which role)
# Passwords are generated and written only to generated/test-users.txt (git-ignored) and the Terraform state.

locals {
  test_users = {
    paige = { display_name = "Paige Turner (Reader)", role = "Orders.Reader" }
    penn  = { display_name = "Penn Wright (Writer)", role = "Orders.Writer" }
    ada   = { display_name = "Ada Minh (Admin)", role = "Orders.Admin" }
    noah  = { display_name = "Noah Access (no role)", role = null } # signs in, gets 403 everywhere
  }
}

resource "random_password" "user" {
  for_each         = local.test_users
  length           = 20
  special          = true
  override_special = "!#%*-_=+"
  min_upper        = 2
  min_lower        = 2
  min_numeric      = 2
  min_special      = 2
}

resource "azuread_user" "test" {
  for_each              = local.test_users
  user_principal_name   = "${var.name_prefix}.${each.key}@${var.user_domain}"
  display_name          = "${var.name_prefix} ${each.value.display_name}"
  mail_nickname         = "${var.name_prefix}-${each.key}"
  password              = random_password.user[each.key].result
  force_password_change = false
}

resource "azuread_app_role_assignment" "user_role" {
  for_each            = { for name, user in local.test_users : name => user if user.role != null }
  app_role_id         = local.role_ids[each.value.role]
  principal_object_id = azuread_user.test[each.key].object_id
  resource_object_id  = azuread_service_principal.api.object_id
}
