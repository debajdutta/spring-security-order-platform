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

# The Angular app's settings, written next to its other environment files. Git-ignored (IDs stay out of the repo);
# the app reads it from step 3.2 on. Re-written on every apply; never edit it by hand.
resource "local_file" "angular_config" {
  filename        = "${path.module}/../../src/environments/entra.local.ts"
  file_permission = "0600"
  content         = <<-EOT
    // Written by Terraform (infra/entra-spa/outputs.tf). Git-ignored: don't commit, don't edit by hand.
    // Re-run `terraform apply` in infra/entra-spa to regenerate it.
    export const entraConfig = {
      tenantId: '${var.tenant_id}',
      clientId: '${azuread_application.orders_ui.client_id}',
      authority: '${local.authority}',
      redirectUri: '${var.redirect_uri}',
      apiScopes: ['${local.api_scopes[0]}', '${local.api_scopes[1]}'],
    } as const;
  EOT
}
