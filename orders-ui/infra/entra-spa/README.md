# infra/entra-spa: the orders-ui app registration in Microsoft Entra ID

**What this does and why.** The Angular app needs its **own** client in Entra so users can sign in from the
browser (Authorization Code + PKCE) and get an access token for order-service. Until now a token was copied from
Postman, which belongs to the Postman client. This Terraform configuration registers the app as a
**single-page application** (SPA) that may call the platform API on the user's behalf, and grants admin consent so
test users see no consent prompt.

**Two teams, one tenant.** The API registration, its scopes and roles, and the test users are owned by the
platform's `infra/entra` at the repository root (the backend team). This configuration (the UI team) only **reads** them and
creates the UI's own registration, in its **own Terraform state**. Neither can change the other's resources.

## What gets created

| Resource | Name / value | Why |
|---|---|---|
| App registration | `ssop-orders-ui` (`<name_prefix>-orders-ui`), single tenant, you as owner | The UI's client ID; order-service logs it as `client=...` |
| Platform | **Single-page application**, redirect URI `http://localhost:4200/` | The browser redeems the code itself with PKCE and no secret; only SPA redirect URIs get the CORS-enabled token endpoint for that |
| API permissions (delegated) | `Orders.Read`, `Orders.Write` on `ssop-order-service-api`; Microsoft Graph `openid`, `profile`, `offline_access` | Same set as the Postman client; `offline_access` lets MSAL renew tokens silently |
| Service principal | for `ssop-orders-ui` (Enterprise applications) | Needed for consent and sign-in |
| Admin consent | 2 delegated grants (API scopes; OpenID scopes) | "Granted for <tenant>": no consent prompt |
| Local file | `../../src/environments/entra.local.ts` (git-ignored, mode 0600) | Tenant ID, client ID, authority, redirect URI and API scopes for the Angular app (read from step 3.2) |

**Not touched:** the API registration, scopes, app roles, test users and their role assignments, the Postman and
batch clients, the platform's Terraform state, order-service.

## What the UI team needs from the backend team (the contract)

| Item | Value | Where it comes from |
|---|---|---|
| Tenant | the tenant ID | platform `infra/entra/terraform.tfvars` |
| Naming prefix | `ssop` | platform `name_prefix`; this setup looks for `<prefix>-order-service-api` |
| API scopes | `Orders.Read`, `Orders.Write` (delegated) | platform `infra/entra/api.tf` |
| API identifier URI | `api://<API client ID>` | platform `infra/entra/api.tf` (`azuread_application_identifier_uri`) |
| App roles users get | `Orders.Reader`, `Orders.Writer`, `Orders.Admin` (assigned on the API) | platform `infra/entra/users.tf`; they apply to every client, this one included |
| API behaviour | order-service trusts Entra (`entra` profile), audience = API client ID | platform order-service |

If the backend team renames a scope or recreates the API registration, run `terraform apply` here again.

## Prerequisites

- Terraform ≥ 1.6, Azure CLI.
- The platform's `infra/entra` has been applied in the same tenant (the API registration must exist).
- Signed in: `az login --tenant <tenant-id> --allow-no-subscriptions` (an account allowed to create app
  registrations and grant admin consent, as for the platform).

## Run

```bash
cd orders-ui/infra/entra-spa                     # from the repository root
cp terraform.tfvars.example terraform.tfvars     # same tenant_id and name_prefix as the platform
terraform init
terraform plan -out spa.tfplan
```

**Review the plan before applying.** Expect **`Plan: 5 to add, 0 to change, 0 to destroy`**:

- `azuread_application.orders_ui`
- `azuread_service_principal.orders_ui`
- `azuread_service_principal_delegated_permission_grant.orders_ui_api`
- `azuread_service_principal_delegated_permission_grant.orders_ui_graph`
- `local_file.angular_config`

Stop if you see any `-` (destroy), any change to the API, or a different count. Then:

```bash
terraform apply spa.tfplan
terraform plan          # → "No changes. Your infrastructure matches the configuration."
terraform output        # orders_ui_client_id, authority, api_scopes
```

## Verify

- Entra admin center → **App registrations** → **ssop-orders-ui**:
  - **Authentication**: platform *Single-page application*, redirect URI `http://localhost:4200/`.
  - **API permissions**: `Orders.Read`, `Orders.Write` (ssop-order-service-api), `openid`, `profile`,
    `offline_access` (Microsoft Graph), each with a green check **Granted for <your tenant>**.
- **Enterprise applications** → **ssop-orders-ui** exists.
- `src/environments/entra.local.ts` exists in the Angular project, and `git status` doesn't list it.

## Troubleshooting

- `Error: ... application with display name "ssop-order-service-api" not found`: wrong `name_prefix` or tenant, or
  the platform's `infra/entra` isn't applied. Nothing was created.
- `Insufficient privileges`: the signed-in account can't create registrations or grant consent; use the same
  account as for the platform's `infra/entra`.

## Remove

`terraform destroy` deletes only what this configuration created (the registration, its service principal, the
grants and the local file). The platform's setup is unaffected.
