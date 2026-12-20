# Providers for the orders-ui Entra setup: the same provider versions as the platform's infra/entra, so both
# configurations behave the same way in the same tenant.
terraform {
  required_version = ">= 1.6"

  required_providers {
    # Microsoft Entra ID: app registrations, service principals, consent grants
    azuread = {
      source  = "hashicorp/azuread"
      version = "~> 3.10"
    }
    # Writes the Angular app's local, git-ignored config file (public/entra.json; step 3.1 wrote src/environments/entra.local.ts)
    local = {
      source  = "hashicorp/local"
      version = "~> 2.5"
    }
  }
}

# Signs in with your Azure CLI session: run `az login --tenant <tenant-id> --allow-no-subscriptions` first
# (the same as for the platform's infra/entra).
provider "azuread" {
  tenant_id = var.tenant_id
}
