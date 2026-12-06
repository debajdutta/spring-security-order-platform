# Providers used to create the Microsoft Entra ID setup for spring-security-order-platform.
terraform {
  required_version = ">= 1.6"

  required_providers {
    # Microsoft Entra ID (formerly Azure AD): app registrations, service principals, users, role assignments
    azuread = {
      source  = "hashicorp/azuread"
      version = "~> 3.10"
    }
    # Generated IDs (scope and role IDs) and test-user passwords
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
    # Writes the local, git-ignored config files for the services and Postman (generated/)
    local = {
      source  = "hashicorp/local"
      version = "~> 2.5"
    }
  }
}

# Signs in with your Azure CLI session: run `az login --tenant <tenant-id> --allow-no-subscriptions` first.
provider "azuread" {
  tenant_id = var.tenant_id
}
