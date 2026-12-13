variable "tenant_id" {
  description = "Your Microsoft Entra tenant (directory) ID: the SAME tenant as the platform's infra/entra (Entra admin center → Overview → Tenant ID)."
  type        = string
}

variable "name_prefix" {
  description = "Must match the platform's name_prefix: this setup finds the API registration by its display name \"<prefix>-order-service-api\", and names the new registration \"<prefix>-orders-ui\"."
  type        = string
  default     = "ssop"
}

variable "redirect_uri" {
  description = "Where Entra sends the browser back after sign-in. Must match MSAL's redirectUri in the Angular app EXACTLY (scheme, host, port, trailing slash)."
  type        = string
  default     = "http://localhost:4200/redirect" # MSAL Browser v5 "redirect bridge" page (step 3.2)
}
