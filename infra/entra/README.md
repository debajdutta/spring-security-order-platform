# infra/entra: the Microsoft Entra ID setup as code

**What this does.** Phase 4 makes order-service accept tokens from Microsoft Entra ID. For that, Entra must know the
API, its permissions and roles, the apps that call it, and some test users. This folder creates all of them in your
own tenant with one Terraform run, and removes them again with one command.

**What you'll do:** check the prerequisites (section 1) → set two values (2) → run Terraform (3) →
check the result in the Entra admin center (4) → later, remove everything (5).

## What will be created

Nothing that already exists in your tenant is changed. Everything new starts with the prefix `ssop` (variable `name_prefix`).
`terraform plan` should report **35 to add, 0 to change, 0 to destroy** on a first run (with `certs/dev/gateway.crt`
in place; 34 without it). On top of an existing setup the plan adds the gateway: **6 to add, 0 to change, 1 to destroy** (the gateway's 5
resources, and `generated/entra.env` rewritten with two more lines: a local file is replaced, not changed).

**4 app registrations** (each also appears under *Enterprise applications*)

| Name | Type | Used for |
|---|---|---|
| `ssop-order-service-api` | the API | represents order-service; its client ID becomes the token audience (`aud`) |
| `ssop-postman` | public client (no secret), sign-in with PKCE | Postman, signing in **users** |
| `ssop-order-batch` | confidential client (with a secret) | a backend job calling the API **for itself** (no user) |
| `ssop-gateway` | confidential web client with a **certificate** (no secret), sign-in with PKCE | the gateway as Backend for Frontend, signing in **users** in the browser |

**App registration vs enterprise application.** Every app above exists twice in Entra:

| | App registration | Enterprise application |
|---|---|---|
| Technical name | application object | service principal |
| What it is | the app's **definition**: client ID, redirect URIs, secrets, the scopes and roles it *offers*, the permissions it *requests* | the app's **instance in your tenant**: the consent it was *granted*, *who* has which role, sign-in settings |
| Analogy | the class | the object |

Roles are *defined* on the API's app registration and *assigned* on its enterprise application; Postman *requests*
permissions on its app registration, and the *consent* is recorded on its enterprise application. Terraform marks the
enterprise applications (`feature_tags { enterprise = true }`) so they show in the portal's default list.

**On the API**
- Application ID URI: `api://<api-client-id>`
- Scopes (delegated permissions): `Orders.Read`, `Orders.Write`
- App roles: `Orders.Reader` (for users and apps), `Orders.Writer`, `Orders.Admin` (for users)
- Token version 2
- Optional claim `idtyp` in access tokens: `"idtyp": "app"` marks an application token (Client Credentials), so order-service can tell it from a user token

**Permissions, already consented by Terraform (no consent screen for users)**
- `ssop-postman`: `Orders.Read`, `Orders.Write`, and Microsoft Graph `openid`, `profile`, `offline_access`; sign-in callback `https://oauth.pstmn.io/v1/callback`
- `ssop-order-batch`: `Orders.Reader` as an application permission; one client secret
- `ssop-gateway`: `Orders.Read`, `Orders.Write`, and Microsoft Graph `openid`, `profile`, `offline_access`; sign-in callback
  `http://localhost:8081/login/oauth2/code/entra` and the page after logout `http://localhost:8081/signed-out` (platform *Web*;
  Entra only sends the browser back to registered addresses); its credential is the certificate
  `certs/dev/gateway.crt` (public part only: the private key never leaves your machine)

**4 test users** (passwords are generated, see below)

| User | Role |
|---|---|
| `ssop.paige@<your-domain>` | `Orders.Reader` |
| `ssop.penn@<your-domain>` | `Orders.Writer` |
| `ssop.ada@<your-domain>` | `Orders.Admin` |
| `ssop.noah@<your-domain>` | none (should get 403 everywhere) |

**3 local files** in `generated/` (git-ignored, readable only by you): `entra.env` (values for order-service and the gateway),
`order-service-entra.postman_environment.json` (import into Postman), `test-users.txt` (sign-in names and passwords).

Cost: $0 (Microsoft Entra ID Free, Terraform).

## 1. What you need

| Need | How |
|---|---|
| **An Entra tenant where you are an administrator** | Any Microsoft Entra tenant works. If you don't have one, creating a free Azure account also creates a tenant, and you are its Global Administrator. A work tenant usually won't allow you to create apps and users: use your own. |
| **Admin role** | Simplest: **Global Administrator** (the creator of a personal tenant has it). Least privilege instead: Application Administrator (apps, consent for API permissions), User Administrator (test users) and Privileged Role Administrator (admin consent for application permissions). |
| **Terraform** ≥ 1.6 | macOS: `brew tap hashicorp/tap && brew install hashicorp/tap/terraform` · others: [developer.hashicorp.com/terraform/install](https://developer.hashicorp.com/terraform/install) |
| **Azure CLI** | macOS: `brew install azure-cli` · others: [learn.microsoft.com/cli/azure/install-azure-cli](https://learn.microsoft.com/cli/azure/install-azure-cli). Terraform signs in through it. |
| **Tenant ID** | Entra admin center ([entra.microsoft.com](https://entra.microsoft.com)) → Overview → *Tenant ID* |
| **A verified domain** | Entra admin center → Domain names, e.g. `yourname.onmicrosoft.com` (every tenant has one) |

## 2. Configure

```bash
cd infra/entra
cp terraform.tfvars.example terraform.tfvars     # git-ignored
```
Edit `terraform.tfvars`:

| Variable | Required | Value |
|---|---|---|
| `tenant_id` | yes | your tenant ID |
| `user_domain` | yes | your verified domain, e.g. `yourname.onmicrosoft.com` |
| `name_prefix` | no (default `ssop`) | prefix for every app and test user; change it if you run this twice in one tenant |
| `postman_redirect_uri` | no | Postman's callback, `https://oauth.pstmn.io/v1/callback` |

## 3. Run

```bash
az login --tenant <tenant-id> --allow-no-subscriptions   # browser sign-in as the tenant admin
terraform init        # downloads the providers (writes .terraform.lock.hcl: commit that file)
../../certs/generate-dev-certs.sh   # first: the gateway's certificate (certs/dev/gateway.crt), uploaded below
terraform plan -out entra.tfplan   # shows what will be created; review it, nothing changed yet
terraform apply entra.tfplan       # creates exactly what the plan showed
```
Without `certs/dev/gateway.crt` the gateway's app registration is created without a certificate (output
`gateway_certificate_uploaded = false`); create it and apply again.
`--allow-no-subscriptions`: a personal tenant often has no Azure subscription; Entra doesn't need one.

**What you get**
- Printed outputs: issuer, API client ID (the token audience), scopes, client IDs, test-user names.
- In `generated/` (git-ignored, readable only by you):
  - `entra.env`: values for the `entra` profile of order-service and the gateway (`ENTRA_GATEWAY_CLIENT_ID`,
    `ENTRA_API_SCOPE_PREFIX`),
  - `order-service-entra.postman_environment.json`: import into Postman (also holds the test users' and the batch
    app's identities as order-service sees them, `entraPaigeId` etc. = `entra:<object id>`, for granting them regions),
  - `test-users.txt`: sign-in names and generated passwords.
- The batch client secret: `terraform output -raw batch_client_secret` (also in the Postman environment).

## 4. Verify in the Entra admin center

| Check | Where | Expect |
|---|---|---|
| The API's scopes | App registrations → `ssop-order-service-api` → Expose an API | Application ID URI `api://<client-id>`; scopes `Orders.Read`, `Orders.Write` |
| The API's roles | … → App roles | `Orders.Reader` (users + applications), `Orders.Writer`, `Orders.Admin` (users) |
| v2 tokens | … → Manifest | `"requestedAccessTokenVersion": 2` |
| `idtyp` claim | … → Token configuration | Optional claim `idtyp`, token type *Access* |
| Postman's sign-in | App registrations → `ssop-postman` → Authentication | Mobile and desktop applications: `https://oauth.pstmn.io/v1/callback` |
| Postman's consent | … → API permissions | `Orders.Read`, `Orders.Write`, `openid`, `profile`, `offline_access`, each *Granted for <tenant>* |
| Batch permission | App registrations → `ssop-order-batch` → API permissions | `Orders.Reader`, type **Application**, *Granted* |
| Gateway's sign-in | App registrations → `ssop-gateway` → Authentication | Web: `http://localhost:8081/login/oauth2/code/entra` and `http://localhost:8081/signed-out`; implicit grant off |
| Gateway's credential | … → Certificates & secrets | **Certificates (1)**: thumbprint = `openssl x509 -in certs/dev/gateway.crt -noout -fingerprint -sha1`; **Client secrets (0)** |
| Gateway's consent | … → API permissions | `Orders.Read`, `Orders.Write`, `openid`, `profile`, `offline_access`, each *Granted for <tenant>* |
| Who has which role | Enterprise applications → `ssop-order-service-api` → Users and groups | paige Reader, penn Writer, ada Admin, and the batch app with Reader; noah absent |

**Then:** import `generated/order-service-entra.postman_environment.json` into Postman with the collection
`order-service/postman/order-service-entra.postman_collection.json` to get Entra tokens for the test users and the batch job
(see the Entra section of [order-service/README.md](../../order-service/README.md)).

## 5. Remove

```bash
terraform destroy
```
Deleted app registrations stay in the tenant's recycle bin for 30 days (App registrations → Deleted applications).

## Safety

- The **state file** (`terraform.tfstate`) contains the batch client secret and the test-user passwords: it's git-ignored and stays on your machine. For a team you'd keep state in a protected remote backend.
- Tenant and client IDs aren't secrets (they appear in every token), but they're tenant-specific: they live only in the git-ignored `terraform.tfvars` and `generated/`.
- The test users are for this demo: no MFA, generated passwords. Delete them with `terraform destroy` when done.

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `Authorization_RequestDenied` / insufficient privileges | Your account lacks an admin role (section 1). |
| Error creating the identifier URI on the first apply | Known Entra timing issue; run `terraform apply` again. |
| Apply rejects the gateway certificate's dates | Set `end_date` in `azuread_application_certificate.gateway` (`gateway.tf`) to the certificate's expiry: `openssl x509 -in ../../certs/dev/gateway.crt -noout -enddate`. |
| Gateway sign-in fails with `AADSTS700027` (client assertion) | Entra doesn't know the key that signed it: the uploaded certificate differs from `certs/dev/gateway.crt` (regenerated with `--force`?). Run `terraform apply` again, restart the gateway. |
| Logout ends at Entra with an error about the post-logout address | `gateway_post_logout_redirect_uri` doesn't match where the gateway runs; set the variable and apply again. |
| Gateway sign-in fails with `AADSTS50011` (redirect URI) | The gateway runs on another port or host than `gateway_redirect_uri`; set the variable to match. |
| Postman: browser returns at once, Console shows `invalid_resource` (AADSTS500011) | The API has no Application ID URI (App registrations → API → Expose an API shows "Add"). `terraform plan` will show the identifier URI to be created; apply it. The configuration prevents it being removed again (`ignore_changes = [identifier_uris]` on the API application). |
| "does not exist" / 404 right after creation | Entra replication delay; wait a minute and `terraform apply` again. |
| `az login` shows "no subscriptions" | Use `--allow-no-subscriptions`. |
| A user name already exists | Another run used the same prefix; set a different `name_prefix`. |
| Users can't sign in | Domain mismatch: `user_domain` must be a verified domain of this tenant. |
