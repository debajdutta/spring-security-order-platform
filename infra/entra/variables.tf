variable "tenant_id" {
  description = "Your Microsoft Entra tenant (directory) ID. Entra admin center → Overview → Tenant ID."
  type        = string
}

variable "user_domain" {
  description = "A verified domain of the tenant, used for the test users' sign-in names, e.g. contoso.onmicrosoft.com (Entra admin center → Domain names)."
  type        = string
}

variable "name_prefix" {
  description = "Prefix for every created app registration and test user, so they're easy to find and don't clash with existing ones."
  type        = string
  default     = "ssop"
}

variable "postman_redirect_uri" {
  description = "Redirect (callback) URL of the Postman desktop app for the Authorization Code flow."
  type        = string
  default     = "https://oauth.pstmn.io/v1/callback"
}

variable "gateway_redirect_uri" {
  description = "Where Entra sends the browser back after sign-in at the gateway (Spring Security's default callback path)."
  type        = string
  default     = "http://localhost:8081/login/oauth2/code/entra"
}

variable "gateway_post_logout_redirect_uri" {
  description = "Where Entra sends the browser after logout at the gateway (OIDC RP-Initiated Logout)."
  type        = string
  default     = "http://localhost:8081/signed-out"
}
