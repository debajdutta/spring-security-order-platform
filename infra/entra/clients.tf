# The client applications that call order-service.

# Microsoft Graph: provides the sign-in scopes openid, profile, offline_access.
data "azuread_application_published_app_ids" "well_known" {}

data "azuread_service_principal" "msgraph" {
  client_id = data.azuread_application_published_app_ids.well_known.result["MicrosoftGraph"]
}

# ---------------------------------------------------------------------------------------------------------------
# Postman: a PUBLIC client (desktop app, can't keep a secret) using Authorization Code + PKCE, acting for a user.
#
# Portal: App registrations → <prefix>-postman
#   - Authentication:  platform "Mobile and desktop applications", redirect URI https://oauth.pstmn.io/v1/callback
#   - API permissions: order-service-api Orders.Read, Orders.Write (delegated); Microsoft Graph openid, profile,
#                      offline_access (delegated), all with "Granted for <tenant>" (admin consent below)
# ---------------------------------------------------------------------------------------------------------------
resource "azuread_application" "postman" {
  display_name     = "${var.name_prefix}-postman"
  sign_in_audience = "AzureADMyOrg"
  owners           = [data.azuread_client_config.current.object_id]

  public_client {
    redirect_uris = [var.postman_redirect_uri]
  }

  # Delegated permissions this client asks for (shown under "API permissions")
  required_resource_access {
    resource_app_id = azuread_application.api.client_id
    resource_access {
      id   = random_uuid.scope_orders_read.result
      type = "Scope"
    }
    resource_access {
      id   = random_uuid.scope_orders_write.result
      type = "Scope"
    }
  }
  required_resource_access {
    resource_app_id = data.azuread_application_published_app_ids.well_known.result["MicrosoftGraph"]
    resource_access {
      id   = data.azuread_service_principal.msgraph.oauth2_permission_scope_ids["openid"]
      type = "Scope"
    }
    resource_access {
      id   = data.azuread_service_principal.msgraph.oauth2_permission_scope_ids["profile"]
      type = "Scope"
    }
    resource_access {
      id   = data.azuread_service_principal.msgraph.oauth2_permission_scope_ids["offline_access"]
      type = "Scope"
    }
  }
}

resource "azuread_service_principal" "postman" {
  client_id = azuread_application.postman.client_id
  owners    = [data.azuread_client_config.current.object_id]

  # Shows the app in the portal's default "Enterprise applications" list. The portal adds this marker
  # (tag WindowsAzureActiveDirectoryIntegratedApp) when you register an app by clicking; Terraform only when asked.
  # Without it the service principal still works, but the list's default filter hides it.
  feature_tags {
    enterprise = true
  }
}

# Admin consent for all users of the tenant (no user_object_id = tenant-wide), so nobody sees a consent page.
# Portal: Enterprise applications → <prefix>-postman → Permissions
resource "azuread_service_principal_delegated_permission_grant" "postman_orders" {
  service_principal_object_id          = azuread_service_principal.postman.object_id
  resource_service_principal_object_id = azuread_service_principal.api.object_id
  claim_values                         = ["Orders.Read", "Orders.Write"]
}

resource "azuread_service_principal_delegated_permission_grant" "postman_graph" {
  service_principal_object_id          = azuread_service_principal.postman.object_id
  resource_service_principal_object_id = data.azuread_service_principal.msgraph.object_id
  claim_values                         = ["openid", "profile", "offline_access"]
}

# ---------------------------------------------------------------------------------------------------------------
# order-batch: a CONFIDENTIAL client (backend job with a secret) using Client Credentials, acting for ITSELF.
# It gets an APPLICATION permission (= the app role Orders.Reader assigned to the app), not delegated scopes:
# its tokens carry roles = ["Orders.Reader"] and no scp.
#
# Portal: App registrations → <prefix>-order-batch
#   - Certificates & secrets: one client secret (value only in Terraform state and generated/, never in git)
#   - API permissions:        order-service-api Orders.Reader (Application), "Granted for <tenant>"
# ---------------------------------------------------------------------------------------------------------------
resource "azuread_application" "batch" {
  display_name     = "${var.name_prefix}-order-batch"
  sign_in_audience = "AzureADMyOrg"
  owners           = [data.azuread_client_config.current.object_id]

  required_resource_access {
    resource_app_id = azuread_application.api.client_id
    resource_access {
      id   = random_uuid.role_reader.result
      type = "Role" # application permission
    }
  }
}

resource "azuread_service_principal" "batch" {
  client_id = azuread_application.batch.client_id
  owners    = [data.azuread_client_config.current.object_id]

  # Shows the app in the portal's default "Enterprise applications" list. The portal adds this marker
  # (tag WindowsAzureActiveDirectoryIntegratedApp) when you register an app by clicking; Terraform only when asked.
  # Without it the service principal still works, but the list's default filter hides it.
  feature_tags {
    enterprise = true
  }
}

resource "azuread_application_password" "batch" {
  application_id = azuread_application.batch.id
  display_name   = "terraform-generated"
  # No end_date: Entra's default lifetime applies (rotate by tainting this resource and re-applying).
}

# Admin consent for the application permission = assigning the app role to the batch app's service principal.
# Portal: Enterprise applications → <prefix>-order-service-api → Users and groups (shows the app as well)
resource "azuread_app_role_assignment" "batch_reader" {
  app_role_id         = random_uuid.role_reader.result
  principal_object_id = azuread_service_principal.batch.object_id
  resource_object_id  = azuread_service_principal.api.object_id
}
