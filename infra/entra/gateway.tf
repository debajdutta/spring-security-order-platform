# ---------------------------------------------------------------------------------------------------------------
# gateway: a CONFIDENTIAL web client (the gateway as Backend for Frontend) using Authorization Code + PKCE, acting
# for a user who signs in in the browser. It authenticates to Entra with a CERTIFICATE, not a client secret: it signs
# a short-lived JWT with the certificate's private key (private_key_jwt, RFC 7523). Entra only stores the public
# certificate; the key stays in certs/dev/ on your machine.
#
# Portal: App registrations → <prefix>-gateway
#   - Authentication:          platform "Web", redirect URIs http://localhost:8081/login/oauth2/code/entra and
#                              http://localhost:8081/signed-out (after logout)
#   - Certificates & secrets:  one certificate (gateway.crt), no client secret
#   - API permissions:         order-service-api Orders.Read, Orders.Write (delegated); Microsoft Graph openid,
#                              profile, offline_access (delegated), all "Granted for <tenant>" (admin consent below)
#
# Needs certs/dev/gateway.crt first (../../certs/generate-dev-certs.sh). Without it, the app registration is still
# created but no certificate is uploaded (output gateway_certificate_uploaded = false): run the script, then apply again.
# ---------------------------------------------------------------------------------------------------------------
locals {
  gateway_certificate_file = "${path.module}/../../certs/dev/gateway.crt"
  gateway_has_certificate  = fileexists(local.gateway_certificate_file)
}

resource "azuread_application" "gateway" {
  display_name     = "${var.name_prefix}-gateway"
  sign_in_audience = "AzureADMyOrg"
  owners           = [data.azuread_client_config.current.object_id]

  web {
    # The sign-in callback, and where Entra may send the browser after logout (post_logout_redirect_uri must be
    # registered; Entra refuses other addresses)
    redirect_uris = [var.gateway_redirect_uri, var.gateway_post_logout_redirect_uri]
    implicit_grant {
      access_token_issuance_enabled = false # no tokens from the authorize endpoint (implicit flow): code flow only
      id_token_issuance_enabled     = false
    }
  }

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

resource "azuread_service_principal" "gateway" {
  client_id = azuread_application.gateway.client_id
  owners    = [data.azuread_client_config.current.object_id]

  feature_tags {
    enterprise = true # listed under Enterprise applications (see the postman service principal)
  }
}

# The gateway's credential: the public certificate. No start_date/end_date set: Entra derives them from the upload.
# If apply rejects the dates, set end_date to the certificate's expiry
# (openssl x509 -enddate -noout -in ../../certs/dev/gateway.crt).
# A new certificate (generate-dev-certs.sh --force) changes `value`, so the next apply replaces it (key rotation).
resource "azuread_application_certificate" "gateway" {
  count          = local.gateway_has_certificate ? 1 : 0
  application_id = azuread_application.gateway.id
  type           = "AsymmetricX509Cert"
  value          = file(local.gateway_certificate_file)
}

# Admin consent for all users of the tenant, so nobody sees a consent page.
resource "azuread_service_principal_delegated_permission_grant" "gateway_orders" {
  service_principal_object_id          = azuread_service_principal.gateway.object_id
  resource_service_principal_object_id = azuread_service_principal.api.object_id
  claim_values                         = ["Orders.Read", "Orders.Write"]
}

resource "azuread_service_principal_delegated_permission_grant" "gateway_graph" {
  service_principal_object_id          = azuread_service_principal.gateway.object_id
  resource_service_principal_object_id = data.azuread_service_principal.msgraph.object_id
  claim_values                         = ["openid", "profile", "offline_access"]
}
