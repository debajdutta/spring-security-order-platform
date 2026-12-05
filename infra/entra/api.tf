# The protected API: order-service.
#
# Portal: App registrations → <prefix>-order-service-api
#   - Expose an API: identifier URI api://<client-id> and the delegated permissions (scopes) Orders.Read, Orders.Write
#   - App roles:     Orders.Reader, Orders.Writer, Orders.Admin
#   - Manifest:      requestedAccessTokenVersion = 2 (v2 tokens: iss = login.microsoftonline.com/<tenant>/v2.0,
#                    aud = this app's client ID). Without it Entra issues v1 tokens and order-service rejects them.

data "azuread_client_config" "current" {}

resource "random_uuid" "scope_orders_read" {}
resource "random_uuid" "scope_orders_write" {}
resource "random_uuid" "role_reader" {}
resource "random_uuid" "role_writer" {}
resource "random_uuid" "role_admin" {}

resource "azuread_application" "api" {
  display_name     = "${var.name_prefix}-order-service-api"
  sign_in_audience = "AzureADMyOrg" # single tenant: only users of this directory
  owners           = [data.azuread_client_config.current.object_id]

  lifecycle {
    # The identifier URI (api://<client-id>) is managed by azuread_application_identifier_uri.api below, because
    # it contains this app's own client ID. Without ignore_changes, every update of this application would write
    # its own (empty) identifier_uris and silently remove the URI: clients then get "invalid_resource" (AADSTS500011).
    ignore_changes = [identifier_uris]
  }

  # Optional claim idtyp: Entra sets "idtyp": "app" in application (app-only, Client Credentials) access tokens.
  # Microsoft's recommended way for an API to tell an application token from a user token: order-service uses it
  # to let an application permission (Orders.Reader) count as the app's scope too (application-entra.properties).
  optional_claims {
    access_token {
      name = "idtyp"
    }
  }

  api {
    requested_access_token_version = 2

    # Delegated permissions (scopes): what a client app may do ON BEHALF OF a signed-in user.
    oauth2_permission_scope {
      id                         = random_uuid.scope_orders_read.result
      value                      = "Orders.Read"
      type                       = "User" # users may consent themselves; admin consent is granted below anyway
      admin_consent_display_name = "Read orders"
      admin_consent_description  = "Allows the app to read orders on behalf of the signed-in user."
      user_consent_display_name  = "Read your orders"
      user_consent_description   = "Allows the app to read orders on your behalf."
      enabled                    = true
    }
    oauth2_permission_scope {
      id                         = random_uuid.scope_orders_write.result
      value                      = "Orders.Write"
      type                       = "User"
      admin_consent_display_name = "Create and change orders"
      admin_consent_description  = "Allows the app to create and change orders on behalf of the signed-in user."
      user_consent_display_name  = "Create and change your orders"
      user_consent_description   = "Allows the app to create and change orders on your behalf."
      enabled                    = true
    }
  }

  # App roles: what a USER (assigned in users.tf) or an APPLICATION (application permission, clients.tf) may do.
  app_role {
    id                   = random_uuid.role_reader.result
    value                = "Orders.Reader"
    display_name         = "Orders Reader"
    description          = "Read and search orders."
    allowed_member_types = ["User", "Application"] # users, and the batch job as an application permission
    enabled              = true
  }
  app_role {
    id                   = random_uuid.role_writer.result
    value                = "Orders.Writer"
    display_name         = "Orders Writer"
    description          = "Create orders and change the ones you created."
    allowed_member_types = ["User"]
    enabled              = true
  }
  app_role {
    id                   = random_uuid.role_admin.result
    value                = "Orders.Admin"
    display_name         = "Orders Admin"
    description          = "Everything, including changing any order and deleting."
    allowed_member_types = ["User"]
    enabled              = true
  }
}

# The API's service principal ("Enterprise application"): the tenant-local object that roles are assigned on.
resource "azuread_service_principal" "api" {
  client_id = azuread_application.api.client_id
  owners    = [data.azuread_client_config.current.object_id]

  # Shows the app in the portal's default "Enterprise applications" list. The portal adds this marker
  # (tag WindowsAzureActiveDirectoryIntegratedApp) when you register an app by clicking; Terraform only when asked.
  # Without it the service principal still works, but the list's default filter hides it.
  feature_tags {
    enterprise = true
  }
}

# Identifier URI api://<client-id>: the prefix clients use to request this API's scopes
# (e.g. api://<client-id>/Orders.Read). Separate resource because it refers to the app's own client ID;
# depends on the service principal to avoid a known first-apply failure.
resource "azuread_application_identifier_uri" "api" {
  application_id = azuread_application.api.id
  identifier_uri = "api://${azuread_application.api.client_id}"
  depends_on     = [azuread_service_principal.api]
}

locals {
  api_scope_prefix = "api://${azuread_application.api.client_id}"
  role_ids = {
    "Orders.Reader" = random_uuid.role_reader.result
    "Orders.Writer" = random_uuid.role_writer.result
    "Orders.Admin"  = random_uuid.role_admin.result
  }
}
