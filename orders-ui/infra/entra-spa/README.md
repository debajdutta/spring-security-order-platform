# infra/entra-spa: the orders-ui app registration in Microsoft Entra ID

**What this does and why.** The Angular app needs its **own** client in Entra so users can sign in from the
browser (Authorization Code + PKCE) and get an access token for order-service. Until now a token was copied from
Postman, which belongs to the Postman client. This Terraform configuration registers the app as a
**single-page application** (SPA) that may call the platform API on the user's behalf, and grants admin consent so
test users see no consent prompt.

**Two teams, one tenant.** The API registration, its scopes and roles, and the test users are owned by the
platform's `infra/entra` at the repository root (the backend team). This configuration (the UI team) only **reads** them and
creates the UI's own registration, in its **own Terraform state**. Neither can change the other's resources.

## In plain terms

The plan creates **4 things in Entra plus 1 local file**, and changes nothing that already exists:

1. **An app registration `ssop-orders-ui`**: the Angular app's identity, "a web page at `http://localhost:4200/` that
   people can sign in to". Type **single-page application**: the browser does the sign-in itself, with no secret.
2. **Permission requests**: call the order API **as the signed-in user** (`Orders.Read`, `Orders.Write`), sign the user
   in and know their name (`openid`, `profile`), renew the sign-in quietly (`offline_access`).
3. **Its enterprise application (service principal)**: the app's presence in the tenant, needed before anyone can sign
   in to it.
4. **Admin consent** for those permissions: "the admin already said yes", so test users never see an "Allow this app?"
   prompt.
5. **On your Mac:** `public/entra.json` with the tenant ID, the new client ID, the redirect URI and the API scopes, for
   the Angular app (git-ignored; step 3.1 wrote `src/environments/entra.local.ts`, replaced in 3.2).

**Only looked up, never changed:** the order API (`ssop-order-service-api`) and its scopes; the roles
(`Orders.Reader/Writer/Admin`) and the users' role assignments; the Postman and batch apps; the platform's Terraform;
order-service.

## Design: how the app gets permission, and where `aud` and the roles come from

The UI app never sets `aud`, and it gets no roles of its own. Each piece comes from a different place:

| Piece | Set by | Where | Meaning |
|---|---|---|---|
| **Roles** `Orders.Reader/Writer/Admin` | backend team | **defined on the API** registration (`infra/entra/api.tf`) and **assigned to users on the API** (`infra/entra/users.tf`, app-role assignments on the API's service principal) | What the **user** may do in this API. They belong to the API, so they follow the user into every client: Postman, `ssop-orders-ui`, later the BFF |
| **Permission to call the API** | UI team (this folder) | `required_resource_access` in `main.tf` (the API's delegated scopes, found through the API's client ID) | The **app** may ask for tokens for the API on a user's behalf |
| **Consent** | UI team (this folder) | `azuread_service_principal_delegated_permission_grant.orders_ui_api` | The admin approved that request for all users |
| **`aud`** | **Entra**, at sign-in | decided by the scope the app asks for: `api://<API client ID>/Orders.Read …` names the resource | The token is **for the order API**; order-service rejects any other `aud` (401) |

At sign-in (step 3.2) MSAL asks for the scopes in `public/entra.json`. Entra checks the app may ask (permission +
consent) and that the user signed in, then issues a token **for the API**:

```json
{
  "aud":   "<order-API client ID>",        // for the order API (from the scope prefix api://<API id>/)
  "azp":   "<ssop-orders-ui client ID>",   // which app asked (Postman's ID when it comes from Postman)
  "scp":   "Orders.Read Orders.Write",     // what the APP may do for the user (permission + consent)
  "roles": ["Orders.Writer"],              // what the USER may do in THIS API (their assignment on the API)
  "oid":   "<user's object ID>",
  "iss":   "https://login.microsoftonline.com/<tenant>/v2.0"
}
```

Only this API's roles go into `roles`, because the token is for this API. order-service then checks `aud`, signature,
issuer and expiry, and requires **both** a scope and a role per endpoint: Paige has `Orders.Write` in `scp` (the app
may write) but the role `Orders.Reader` (she may not), so creating an order gives her 403.

```
Backend team:  API "ssop-order-service-api" ── defines roles ──► Reader / Writer / Admin
                                             ── assigns users ─► Penn = Writer, Paige = Reader, …
UI team:       App "ssop-orders-ui" ── required_resource_access + consent ──► may ask for Orders.Read / Orders.Write
Sign-in:       asks for "api://<API id>/Orders.Read …" → token { aud = API, azp = orders-ui, scp, roles }
order-service: checks aud, then scope AND role
```

## What gets created

| Resource | Name / value | Why |
|---|---|---|
| App registration | `ssop-orders-ui` (`<name_prefix>-orders-ui`), single tenant, you as owner | The UI's client ID; order-service logs it as `client=...` |
| Platform | **Single-page application**, redirect URIs `http://localhost:4200/redirect` (MSAL Browser v5's redirect bridge page; `/` until step 3.2) and `http://localhost:4200/login` (where sign-out lands, step 3.4) | The browser redeems the code itself with PKCE and no secret; only SPA redirect URIs get the CORS-enabled token endpoint for that |
| API permissions (delegated) | `Orders.Read`, `Orders.Write` on `ssop-order-service-api`; Microsoft Graph `openid`, `profile`, `offline_access` | Same set as the Postman client; `offline_access` lets MSAL renew tokens silently |
| Service principal | for `ssop-orders-ui` (Enterprise applications) | Needed for consent and sign-in |
| Admin consent | 2 delegated grants (API scopes; OpenID scopes) | "Granted for <tenant>": no consent prompt |
| Local file | `../../public/entra.json` (git-ignored, mode 0600) | Tenant ID, client ID, authority, redirect URIs and API scopes; the app fetches it at start-up (step 3.2) |

**Not touched:** the API registration, scopes, app roles, test users and their role assignments, the Postman and
batch clients, the platform's Terraform state, order-service.

## Ownership: two Terraform setups, on purpose

This folder stays a **separate root module with its own state**, also after the side track is merged (decided
2026-12-13). Terraform state is split by ownership and blast radius, not by technology:

- **Backend team** (`infra/entra`): the API registration, scopes, app roles, users. A later BFF (a confidential
  client with a secret) belongs here too.
- **UI team** (this folder): only the SPA's own registration, consent and its local config file.
- **Loose coupling:** this setup **reads** the API through data sources and never manages it; a UI change can't
  touch roles or users, and plans stay small (1–5 resources).
- If resources ever had to move between the two states, use an `import` block in the target and a
  `removed { lifecycle { destroy = false } }` block in the source (reviewed in a plan), not `terraform state` commands.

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
                                                 # (its terraform.tfvars is git-ignored: copy the values from
                                                 #  the clone where you ran infra/entra, not from a fresh one)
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
  - **Authentication**: platform *Single-page application*, redirect URIs `http://localhost:4200/redirect` and
    `http://localhost:4200/login`.
  - **API permissions**: `Orders.Read`, `Orders.Write` (ssop-order-service-api), `openid`, `profile`,
    `offline_access` (Microsoft Graph), each with a green check **Granted for <your tenant>**.
- **Enterprise applications** → **ssop-orders-ui** exists.
- `public/entra.json` exists in the Angular project, and `git status` doesn't list it.

## Troubleshooting

- `Error: ... application with display name "ssop-order-service-api" not found`: wrong `name_prefix` or tenant, or
  the platform's `infra/entra` isn't applied. Nothing was created.
- `Insufficient privileges`: the signed-in account can't create registrations or grant consent; use the same
  account as for the platform's `infra/entra`.

## Remove

`terraform destroy` deletes only what this configuration created (the registration, its service principal, the
grants and the local file). The platform's setup is unaffected.
