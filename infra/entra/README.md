# infra/entra: the Microsoft Entra ID setup as code

Creates everything phase 4 needs in **your own Entra tenant**, in one `terraform apply`:

| What | Name (default prefix `ssop`) | Concept |
|---|---|---|
| The API | `ssop-order-service-api` | protected resource; scopes `Orders.Read`, `Orders.Write` (delegated permissions); app roles `Orders.Reader`, `Orders.Writer`, `Orders.Admin`; v2 tokens |
| Postman client | `ssop-postman` | public client, Authorization Code + PKCE, Postman callback URL, admin consent for the scopes |
| Batch client | `ssop-order-batch` | confidential client with a secret, Client Credentials, application permission `Orders.Reader` with admin consent |
| Test users | `ssop.paige@…` (Reader), `ssop.penn@…` (Writer), `ssop.ada@…` (Admin), `ssop.noah@…` (no role) | users with app-role assignments on the API |

Cost: **$0** (Microsoft Entra ID Free; Terraform is free). `terraform destroy` removes all of it again.
Why Terraform and not portal clicks: the result is the same every time, the Entra portal changes its screens often,
and app registrations managed as code are how organizations do it.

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
terraform plan        # shows what will be created: about 25 resources, nothing changed yet
terraform apply       # creates them (type "yes")
```
`--allow-no-subscriptions`: a personal tenant often has no Azure subscription; Entra doesn't need one.

**What you get**
- Printed outputs: issuer, API client ID (the token audience), scopes, client IDs, test-user names.
- In `generated/` (git-ignored, readable only by you):
  - `entra.env`: values for order-service's `entra` profile,
  - `order-service-entra.postman_environment.json`: import into Postman,
  - `test-users.txt`: sign-in names and generated passwords.
- The batch client secret: `terraform output -raw batch_client_secret` (also in the Postman environment).

## 4. Verify in the Entra admin center

| Check | Where | Expect |
|---|---|---|
| The API's scopes | App registrations → `ssop-order-service-api` → Expose an API | Application ID URI `api://<client-id>`; scopes `Orders.Read`, `Orders.Write` |
| The API's roles | … → App roles | `Orders.Reader` (users + applications), `Orders.Writer`, `Orders.Admin` (users) |
| v2 tokens | … → Manifest | `"requestedAccessTokenVersion": 2` |
| Postman's sign-in | App registrations → `ssop-postman` → Authentication | Mobile and desktop applications: `https://oauth.pstmn.io/v1/callback` |
| Postman's consent | … → API permissions | `Orders.Read`, `Orders.Write`, `openid`, `profile`, `offline_access`, each *Granted for <tenant>* |
| Batch permission | App registrations → `ssop-order-batch` → API permissions | `Orders.Reader`, type **Application**, *Granted* |
| Who has which role | Enterprise applications → `ssop-order-service-api` → Users and groups | paige Reader, penn Writer, ada Admin, and the batch app with Reader; noah absent |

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
| "does not exist" / 404 right after creation | Entra replication delay; wait a minute and `terraform apply` again. |
| `az login` shows "no subscriptions" | Use `--allow-no-subscriptions`. |
| A user name already exists | Another run used the same prefix; set a different `name_prefix`. |
| Users can't sign in | Domain mismatch: `user_domain` must be a verified domain of this tenant. |
