locals {
  authority = "https://login.microsoftonline.com/${var.tenant_id}"
  # The API's identifier URI follows the platform's convention: api://<API client ID> (set in infra/entra/api.tf).
  api_uri    = "api://${data.azuread_application.api.client_id}"
  api_scopes = ["${local.api_uri}/Orders.Read", "${local.api_uri}/Orders.Write"]
}

output "orders_ui_client_id" {
  description = "The SPA's client (application) ID: MSAL's clientId; order-service logs it as client=..."
  value       = azuread_application.orders_ui.client_id
}

output "authority" {
  description = "Where MSAL sends users to sign in (single tenant)."
  value       = local.authority
}

output "api_scopes" {
  description = "Scopes the SPA asks for when it calls order-service."
  value       = local.api_scopes
}

# The Angular app's settings (step 3.2), as public/entra.json: `ng serve` serves it and `ng build` copies it into
# dist/, and main.ts fetches it before Angular starts ("runtime configuration": one build, any registration).
# Git-ignored, so the IDs stay out of the repo. Re-written on every apply; never edit it by hand.
# (Step 3.1 wrote src/environments/entra.local.ts instead; changing the filename makes Terraform replace the file.)
resource "local_file" "angular_config" {
  filename        = "${path.module}/../../public/entra.json"
  file_permission = "0600"
  content = jsonencode({
    tenantId              = var.tenant_id
    clientId              = azuread_application.orders_ui.client_id
    authority             = local.authority
    redirectUri           = var.redirect_uri
    postLogoutRedirectUri = var.post_logout_redirect_uri
    apiScopes             = local.api_scopes
  })
}
