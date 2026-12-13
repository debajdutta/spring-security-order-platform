# The orders-ui single-page app's own Entra client.
#
# What this does: registers the Angular app as a public client of type "single-page application" that may ask
# for the platform API's delegated scopes (Orders.Read, Orders.Write) on behalf of the signed-in user, and grants
# admin consent so test users get no consent prompt.
#
# What it doesn't do: it never changes the platform's Entra setup. The API registration, its scopes and app roles,
# the test users and their role assignments are owned by the platform's infra/entra (the "backend team") and only
# READ here, through data sources. This configuration has its own Terraform state.

# ---- Read from the platform (the API owned by the backend team) ------------------------------------------------

# The API registration, found by display name. Gives its client ID (= the "aud" of its access tokens) and a map
# of its scopes: scope value ("Orders.Read") → scope ID (the GUID Entra uses in permission requests).
data "azuread_application" "api" {
  display_name = "${var.name_prefix}-order-service-api"
}

# The API's service principal (its "enterprise application" in this tenant): consent is granted against it.
data "azuread_service_principal" "api" {
  client_id = data.azuread_application.api.client_id
}

# Microsoft Graph, for the OpenID Connect scopes openid, profile, offline_access (same as the platform does).
data "azuread_application_published_app_ids" "well_known" {}

data "azuread_service_principal" "msgraph" {
  client_id = data.azuread_application_published_app_ids.well_known.result["MicrosoftGraph"]
}

data "azuread_client_config" "current" {}

# ---- Created here (owned by the UI team) ------------------------------------------------------------------------

resource "azuread_application" "orders_ui" {
  display_name     = "${var.name_prefix}-orders-ui"
  sign_in_audience = "AzureADMyOrg" # single tenant, like the platform's registrations
  owners           = [data.azuread_client_config.current.object_id]

  # "Single-page application" platform: the browser redeems the authorization code itself, with PKCE and without
  # a client secret (a browser can't keep one). Only SPA redirect URIs get the CORS-enabled token endpoint that
  # makes this possible. (The Postman client uses the mobile/desktop platform instead.)
  single_page_application {
    # Sign-in comes back to redirect_uri (the /redirect bridge); sign-out to post_logout_redirect_uri (/login, step 3.4).
    redirect_uris = [var.redirect_uri, var.post_logout_redirect_uri]
  }

  # Delegated permissions on the platform API: "this app may call the API as the signed-in user".
  # What the user may actually DO is still decided by their app roles (Reader/Writer/Admin) on the API.
  required_resource_access {
    resource_app_id = data.azuread_application.api.client_id

    resource_access {
      id   = data.azuread_application.api.oauth2_permission_scope_ids["Orders.Read"]
      type = "Scope"
    }
    resource_access {
      id   = data.azuread_application.api.oauth2_permission_scope_ids["Orders.Write"]
      type = "Scope"
    }
  }

  # OpenID Connect: sign-in (openid), the user's name (profile), and refresh tokens so MSAL can renew silently
  # (offline_access).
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

# The app's service principal in this tenant: needed for consent and sign-in.
resource "azuread_service_principal" "orders_ui" {
  client_id = azuread_application.orders_ui.client_id
  owners    = [data.azuread_client_config.current.object_id]

  feature_tags {
    enterprise = true # listed under Enterprise applications in the admin center
  }
}

# Admin consent for the API scopes ("Granted for <tenant>" in the portal): no consent prompt for test users.
resource "azuread_service_principal_delegated_permission_grant" "orders_ui_api" {
  service_principal_object_id          = azuread_service_principal.orders_ui.object_id
  resource_service_principal_object_id = data.azuread_service_principal.api.object_id
  claim_values                         = ["Orders.Read", "Orders.Write"]
}

# Admin consent for the OpenID Connect scopes.
resource "azuread_service_principal_delegated_permission_grant" "orders_ui_graph" {
  service_principal_object_id          = azuread_service_principal.orders_ui.object_id
  resource_service_principal_object_id = data.azuread_service_principal.msgraph.object_id
  claim_values                         = ["openid", "profile", "offline_access"]
}
