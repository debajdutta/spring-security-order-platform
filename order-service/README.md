# order-service

The orders REST API of [**spring-security-order-platform**](../README.md), a learning and portfolio
project built in phases. This service holds the business features (orders, status lifecycle, search)
and is secured with Spring Security as an **OAuth2 resource server**: it accepts signed JWT access tokens
from [`auth-server`](../auth-server/), checks the user's roles from the token, and keeps method-level
ownership rules. It stores no users or passwords. (Phase 2 used HTTP Basic with users in the database:
see the tags up to `v0.2.0-phase2`.)

See the [root README](../README.md) for the platform overview, the phases, tags and the roadmap.

**Stack:** Java 21 · Spring Boot 4.2 (Spring Framework 7) · Spring Security 7 · Spring Data JPA / Hibernate · MySQL 8 · H2 (tests) · Lombok · Maven

## Features

- **Secured with Spring Security (OAuth2 resource server):** JWT access tokens from our auth-server and/or Microsoft Entra ID (one Spring profile per token issuer), each verified with its issuer's public keys; roles from the token's `roles` claim, Entra's names mapped to ours; per-endpoint role rules with a role hierarchy, and a method-level **ownership rule** (writers change only their own orders)
- CRUD API for orders with a **status lifecycle** enforced in the domain (`CREATED → CONFIRMED → SHIPPED → DELIVERED`, or `→ CANCELLED`)
- **Search endpoint** with its own API vocabulary, explicit request/response mapping and a hand-written JPQL query
- **API versioning** in the URL (`/api/v1/...`) using Spring Framework 7's built-in support
- **Consistent errors** as RFC 9457 Problem Details (400 validation, 404, 409 business rules and concurrent edits)
- **Optimistic locking** (`@Version`) so concurrent updates can't silently overwrite each other
- **Actuator** endpoints for health (including DB), info, metrics and mappings
- **100 sample orders** generated on startup for realistic testing
- **Calls inventory-service as itself** (phase 7): before an order is created, a stock check with order-service's own access token (OAuth2 Client Credentials), cached and renewed, over **mutual TLS** (its own client certificate); 409 when out of stock, 503 and no order when stock can't be checked
- **Integration tests** against an in-memory database (business rules, search, and the full access policy with tokens), plus a Postman collection

## Quick start

Prerequisites: JDK 21, MySQL 8 reachable on `localhost:3306` (Docker is fine), the [auth-server](../auth-server/) running on port 9000 (it issues the tokens), and, to create orders, [inventory-service](../inventory-service/) on port 8082 (phase 7: without it, creating an order answers 503; everything else works). For the mutual-TLS call to inventory-service, the development certificates: `./certs/generate-dev-certs.sh` once, from the repository root (`start.sh` stops with a hint if they're missing).

```bash
# 1. Create the database (once). Run in your MySQL container/client as root:
#    CREATE DATABASE IF NOT EXISTS orders_db;
#    Optional but recommended - a dedicated app user instead of root:
#    CREATE USER 'orders_app'@'%' IDENTIFIED BY '<password>';
#    GRANT ALL PRIVILEGES ON orders_db.* TO 'orders_app'@'%';

# 2. Configure credentials (git-ignored file)
cd order-service
cp .env.example .env.local      # then edit DB_USERNAME / DB_PASSWORD

# 3. Run tests, then start the app on http://localhost:8080
./start.sh                      # or: ./start.sh --skip-tests
```

Tables are created automatically and the orders table is topped up to 100 sample orders. Every API call needs an access
token from the auth-server (see [Security](#security)); users sign in there.

Check it is up: <http://localhost:8080/actuator/health> should report `"status":"UP"` with the database `UP`.

**Postman:** import both files in [`postman/`](postman/) and select the **order-service local** environment. The collection uses
OAuth 2.0: in its **Authorization** tab click **Get New Access Token**, sign in as `ada` / `password`, then **Use Token**.
The **Security** folder has a subfolder per user (paige, noah, penn, ada), each with its own token; to switch user, sign out
at <http://localhost:9000/logout> first. If the browser stops at "Your call is authenticated", allow pop-ups for `oauth.pstmn.io`.

**Creating an order needs inventory-service running** (phase 7: stock check, over mutual TLS). The requests order products
that exist in its demo stock ("Mechanical Keyboard", "Desk Lamp", "Laptop Stand"); *penn* also orders the sold-out
"Standing Desk" and gets **409**. A product inventory doesn't know answers 409 too; with inventory-service stopped,
creating answers 503.

**Run the Security folder top to bottom.** Its folders pass order IDs on: *ada – setup* saves `adaOrderId`,
*penn* saves `pennOrderId`, and the last folder, *ada*, deletes both (cleanup). Two traps:
- After a re-import, run *ada – setup* first: otherwise `adaOrderId` is empty → **400**.
- Re-running *penn* after *ada*: ada's order is already deleted → **404**. Run *ada – setup* again first.

## Security

order-service is an OAuth2 **resource server**: it never sees passwords. Users sign in at the
[auth-server](../auth-server/), which issues a signed JWT access token; every request carries it as
`Authorization: Bearer <token>`. The API is **stateless** (no session, CSRF protection off).

**How a token is checked** (Spring Security; the trusted issuers are configured under `app.security.*`, see
[Trusting two token issuers](#trusting-two-token-issuers)):
1. Choose the issuer from the token's `iss`; only trusted issuers are used (default: our auth-server). On its first
   token, read the issuer's discovery document and download its public keys (JWKS).
2. Verify the token's signature with the key named by its `kid`, then the issuer (`iss`), the expiry (`exp`) and the
   **audience** (`aud` must contain `order-service`).
3. Build the user: name = the token's `sub` (e.g. `penn`, recorded as `createdBy`), authorities from `security/TokenAuthorities`:
   `roles: ["WRITER"]` → `ROLE_WRITER`, `scope` → `SCOPE_orders.read`, ...
4. Apply the access rules below.

**Audience check.** `app.security.issuers.auth-server.audience=order-service` (env `AUTH_AUDIENCE`): a token
issued for another API, even by the same auth-server, gets **401** `invalid_token`. Why this matters when many services
trust one issuer: see [Audience](../auth-server/README.md#audience-which-api-a-token-is-for).
*Try it:* `AUTH_AUDIENCE=payments-service ./start.sh --skip-tests` → every token is rejected
(`WWW-Authenticate: Bearer error="invalid_token", ...`). The automated tests replace the decoder where this check lives
(`IssuerJwtDecoders`), so this manual run is the proof.

**Demo users** (defined in the auth-server; password `password`):

| User | Role | Can |
|---|---|---|
| `paige` | READER | list, get, search |
| `penn` | WRITER | + create; replace / change status of **orders he created** |
| `ada` | ADMIN | everything: change any order, delete, actuator details |
| `noah` | *(none)* | nothing (403) |

**Access rules** (`security/SecurityConfig`, first match wins; role hierarchy ADMIN ⊃ WRITER ⊃ READER). Order endpoints
need **both** a scope (what the client app was granted) **and** a role (what the user may do):

| Request | Scope (the app) | Role (the user) | Data rule |
|---|---|---|---|
| `/actuator/health` | — | public | — |
| other `/actuator/**` | — | ADMIN | — |
| `GET /api/v1/orders/**` (list, get, search) | `orders.read` | READER | — |
| `POST /api/v1/orders` | `orders.write` | WRITER | — |
| `PUT`, `PATCH /api/v1/orders/**` | `orders.write` | WRITER | the user created the order (or is ADMIN) |
| `DELETE /api/v1/orders/**` | `orders.write` | ADMIN | — |
| anything else | denied | | |

Examples: penn (WRITER) using an app granted only `orders.read` can read but not create (**403**: the app may not);
paige (READER) using an app granted `orders.write` can't create either (**403**: the user may not).

The ownership rule is method-level: `@PreAuthorize("hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication)")`
on `OrderService`, because it needs the order's data.

**Services (no user).** A backend job calls with a Client Credentials token: `sub` = its client id, its scopes,
and the **application role** the auth-server assigned to it (`order-batch` → READER). The same rules apply, so
order-batch can read but not write; a client without an application role gets 403. Why this is standard practice:
see [Application roles](../auth-server/README.md#application-roles-tokens-for-services-not-people).

**Responses:** no token, or an invalid or expired one → **401** with `WWW-Authenticate: Bearer` (plus `error="invalid_token"`
when a token was rejected); a valid token whose scope or role doesn't allow the call → **403**. Both use the same Problem Details
JSON as other errors.

Roles are taken from the token, so a role change at the auth-server applies with the user's next token (tokens live
5 minutes). Tokens survive an auth-server restart when it loads its signing key from a keystore (phase 6); without
one it generates a new key at each start, and older tokens then get 401: get a new one.

**Old user tables (only if your database dates from phase 2).** order-service stores no users any more: they live
in the auth-server (or in Entra ID), and order-service only reads the user's name and roles from the token. The
phase 2 tables `app_users` and `app_user_roles` are unused from `phase3-step6` on, and nothing creates them, so a
fresh database never has them. If yours still does: `DROP TABLE app_user_roles; DROP TABLE app_users;`

## Tokens from Microsoft Entra ID

**What this does.** With the profile `entra`, order-service trusts **Microsoft Entra ID** instead of our auth-server.
The access rules stay exactly the same (scope AND role, role hierarchy, ownership). What changes is how the token is
read: Entra uses its own names, which are translated into ours at the edge, and the user is identified by Entra's `oid`.

**What changes with the profile `entra`** ([`application-entra.properties`](src/main/resources/application-entra.properties)):

| | default (our auth-server) | profile `entra` |
|---|---|---|
| trusted issuer | `http://localhost:9000` | `https://login.microsoftonline.com/<tenant>/v2.0` (`ENTRA_ISSUER_URI`) |
| required audience | `order-service` | the API's client ID (`ENTRA_API_CLIENT_ID`) |
| the user (log, `createdBy`, "own orders") | `sub` (`penn`) | `entra:` + `oid` (penn's object ID) |
| roles | as in the token (`READER`) | `Orders.Reader` → `READER`, `Orders.Writer` → `WRITER`, `Orders.Admin` → `ADMIN` |
| scopes | as in the token (`orders.read`) | `scp` `Orders.Read` → `orders.read`, `Orders.Write` → `orders.write` |
| other roles/scopes in the token | used as they are | **ignored** (allow-list) |

Why a mapping instead of renaming the roles in Entra: `Orders.Reader` is Entra's naming convention, and the next
provider (Keycloak, Okta) has yet another. The mapping keeps the provider's model out of our rules (an
"anti-corruption layer"); it lives in [`TrustedIssuersProperties`](src/main/java/io/github/debajdutta/orderservice/security/TrustedIssuersProperties.java)
and [`TokenAuthorities`](src/main/java/io/github/debajdutta/orderservice/security/TokenAuthorities.java). Why an
allow-list: a role someone adds in Entra, even one called `ADMIN`, must not turn into our `ROLE_ADMIN` by accident.
Why `oid`: Entra's `sub` is different for every application (pairwise), and `preferred_username` can be renamed;
`oid` is the user's stable ID in the tenant. Why the `entra:` prefix: see [Trusting two token issuers](#trusting-two-token-issuers).

**Run it**

1. `infra/entra` applied (see [infra/entra/README.md](../infra/entra/README.md)); it writes
   `infra/entra/generated/entra.env` with `ENTRA_ISSUER_URI` and `ENTRA_API_CLIENT_ID`.
2. `SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests` (start.sh loads `entra.env`; without it, it stops and says so).
   The auth-server is not needed. At startup you should see:
   ```
   Profile entra: trusting tokens from https://login.microsoftonline.com/<tenant>/v2.0
   ... SecurityConfig : Trusted issuer 'entra': iss=https://login.microsoftonline.com/<tenant>/v2.0, audience=<api-client-id>,
       principal claim=oid, id prefix=entra:, role mapping={Orders.Reader=READER, ...}, scope mapping={Orders.Read=orders.read, ...},
       app tokens: idtyp=app, role scopes={Orders.Reader=orders.read}
   ```
3. Postman: import [`postman/order-service-entra.postman_collection.json`](postman/order-service-entra.postman_collection.json)
   and the environment Terraform generated (`infra/entra/generated/order-service-entra.postman_environment.json`),
   select **order-service entra**. Run the folders top to bottom; each user folder has its own token (folder →
   Authorization → Get New Access Token → pick the account; passwords in `infra/entra/generated/test-users.txt`).

**What you should see** (each request has a test for the status)

| Folder | Request | Status | Why |
|---|---|---|---|
| as paige (Orders.Reader) | list | 200 | `READER` + `orders.read` |
| | create | 403 | her `scp` has `Orders.Write` (the app may write), but her role is Reader |
| as noah (no role) | list | 403 | no `roles` claim |
| as ada - setup | create | 201 | `createdBy` = `entra:` + ada's `oid` |
| as penn (Orders.Writer) | create | 201 | `createdBy` = `entra:` + penn's `oid` |
| | change own order | 200 | ownership: he created it |
| | change ada's order | 403 | not his |
| | delete | 403 | needs ADMIN |
| as ada (Orders.Admin) | change penn's order, delete both | 200, 204, 204 | ADMIN |
| as order-batch | list | 200 | application token (`idtyp=app`): `Orders.Reader` → `READER`, and also grants `orders.read` (see below) |
| | create | 403 | the application permission is read-only |

Access log, one line per call:
```
GET  /api/v1/orders -> 200 (15 ms) issuer=entra user=entra:<paige's oid> client=<postman client id> roles=[READER] scopes=[orders.read, orders.write]
POST /api/v1/orders -> 403 (4 ms) issuer=entra user=entra:<paige's oid> client=<postman client id> roles=[READER] scopes=[orders.read, orders.write]
GET  /api/v1/orders -> 200 (12 ms) issuer=entra user=entra:<batch service principal> client=<batch client id> roles=[READER] scopes=[orders.read]
```
The roles and scopes are the mapped ones, exactly what the rules checked. To see what was dropped from a token:
`LOGGING_LEVEL_IO_GITHUB_DEBAJDUTTA_ORDERSERVICE_SECURITY=DEBUG` (or the `debug` profile) →
`Ignored token role 'ADMIN' (not mapped)`.

**Application tokens (order-batch, Client Credentials).** Our rules need a scope AND a role. The two token issuers
build a machine token differently:

| | our auth-server | Microsoft Entra ID |
|---|---|---|
| what the job asks for | `scope=orders.read` | `scope=api://<api>/.default` (Entra allows only `.default` here) |
| scope in the token | `scope: ["orders.read"]` (allowed for this client) | **none**: no `scp`, nobody delegated anything |
| role in the token | `roles: ["READER"]` (`app.security.client-roles`) | `roles: ["Orders.Reader"]` (the application permission) |
| order-service | both present: rule passes as it is | must fill the gap |

In Entra the **application permission is the app's only grant**, so it plays both parts. For an application token,
`Orders.Reader` also grants `orders.read` (`app.security.issuers.entra.app-token.*` in `application-entra.properties`); the
token then gives the same authorities as the auth-server's: `SCOPE_orders.read`, `ROLE_READER`. Microsoft's own
guidance is the same: check `scp` for user tokens, `roles` for application tokens.

How the service knows it's an application token: Entra's optional claim **`idtyp`**, which is `app` in app-only tokens
(requested in [`infra/entra/api.tf`](../infra/entra/api.tf)). It's an explicit, signed marker; "no `scp`" is not
used as a sign, because a token can lack it for other reasons and guessing would fail open. A token without the
marker (for example one issued before the claim was configured) gets nothing extra: **403**. User tokens are never
affected: their `scp` decides. DEBUG shows the grant: `Application token: role 'Orders.Reader' grants scope 'orders.read'`.

**Negative checks:** an auth-server token sent to the `entra` profile gets **401** ("no matching key(s) found": it's
signed with keys Entra doesn't have), and an Entra token sent to the default profile gets the same 401. The log line
shows which is which:
```
GET /api/v1/orders -> 401 (3 ms) user=- reason="... no matching key(s) found" token(unverified): iss=http://localhost:9000 kid=...
```

**Good to know:** orders created with auth-server tokens have `createdBy` = `penn`; under Entra penn is his `oid`, so
he can't change those older orders, only the ones he creates with an Entra token. One identity per issuer is a real
design question: it comes back when the API trusts both issuers at once.

**Tests:** [`EntraTokenSecurityIntegrationTest`](src/test/java/io/github/debajdutta/orderservice/security/EntraTokenSecurityIntegrationTest.java)
runs the real `entra` profile with Entra-shaped tokens (the decoder is mocked, so no tenant is needed);
`TokenAuthoritiesTest` covers the mapping, the allow-list and the `oid` principal.

### What Entra's tokens contain

Before the profile existed, an Entra token got **401**. The response header and the access log say why:
```
WWW-Authenticate: Bearer error="invalid_token", error_description="An error occurred while attempting to decode the Jwt:
  Signed JWT rejected: Another algorithm expected, or no matching key(s) found"
```
The token's `kid` (key ID) is not among the auth-server's keys (`http://localhost:9000/oauth2/jwks`), so the
signature can't be verified. The signature is checked **first**: until it is valid, nothing in the token (`iss`,
`aud`, `exp`) can be trusted, so those claims are never even looked at.

| | our auth-server | Microsoft Entra ID (v2 token) |
|---|---|---|
| issuer (`iss`) | `http://localhost:9000` | `https://login.microsoftonline.com/<tenant>/v2.0` |
| audience (`aud`) | `order-service` | the API's client ID |
| the user | `sub` (`paige`) | `oid` (stable object ID; Entra's `sub` differs per app) |
| the client app | `client_id` | `azp` |
| scopes | `scope`: array, `orders.read` | `scp`: one space-separated string, `Orders.Read Orders.Write` |
| roles | `roles: ["READER"]` | `roles: ["Orders.Reader"]` |
| a backend job's token | `roles` + `scope` | `roles` (application permission), **no `scp`** |

**Two kinds of Entra token** (claims you can check against `terraform output`):

| Claim | user token (Postman, Authorization Code + PKCE) | app token (order-batch, Client Credentials) |
|---|---|---|
| `azp` | `postman_client_id` | `batch_client_id` |
| `azpacr` (how the client authenticated) | `0` = public client, no secret | `1` = client secret |
| `oid` | the user's object ID | the batch app's **service principal** object ID |
| `sub` | random-looking, different per app (pairwise) | same as `oid` |
| `scp` | `Orders.Read Orders.Write`: what the user let the app do (delegated) | absent: no user, nothing delegated |
| `roles` | the user's app role (`Orders.Reader` for paige) | the application permission (`Orders.Reader`) |
| `name`, `preferred_username`, `sid` | the person and their sign-in session | absent |

Note that paige's token carries `Orders.Write` in `scp` although she is only a Reader: `scp` limits the **app**,
`roles` limits the **user**. order-service requires both (scope AND role), so she gets 403 on writes.

## Trusting two token issuers

**What this does.** One running order-service accepts access tokens from **our auth-server and Microsoft Entra ID at
the same time**. Each issuer has its own users, keys, audience and claim names; each token is verified and read with
the settings of the issuer that signed it. The access rules (scope AND role, role hierarchy, ownership) are the same
for everyone.

**What an issuer must provide** (any OAuth 2.0 authorization server, not only these two):

| Requirement | Why | auth-server / Entra |
|---|---|---|
| Signed **JWT** access tokens | The API verifies them itself, without calling the issuer | ✅ / ✅ |
| Published signing keys (JWKS), found via metadata at `<issuer>/.well-known/openid-configuration` (OIDC discovery) or `oauth-authorization-server` (RFC 8414) | The API downloads the keys on the issuer's first token | ✅ / ✅ |
| A fixed `iss` | Selects the issuer, then checked under the signature | `http://localhost:9000` / `https://login.microsoftonline.com/<tenant>/v2.0` |
| An `aud` naming this API | A token for another API can't be replayed here | `order-service` / the API's client ID |
| A user ID claim, roles and scopes somewhere | Names may differ: translated per issuer | `sub`, `roles`, `scope` / `oid`, `roles`, `scp` |

OpenID Connect itself is for signing people in (ID tokens, used by the *client*); the API only needs the access token.
An issuer that hands out **opaque** tokens would need introspection (RFC 7662) instead of local verification: not
built here.

**How a request is handled**

1. **Choose the issuer** from the token's `iss`, among the configured issuers (they are the allow-list). Not
   configured → **401** `Invalid issuer`, and that issuer is **never contacted**: fetching keys from whatever URL a token
   names would let a sender make the service call any address (SSRF). Reading `iss` before verification is safe: it
   only selects whose keys check the token, and step 2 checks `iss` again under the signature.
2. **Verify** with that issuer's keys and settings: signature, `iss`, `exp`, `aud`.
3. **Read** with that issuer's settings: the caller's ID (`sub` → `penn`; `oid` → `entra:<oid>`), roles and scopes
   translated into ours.
4. **Authorize** with the same rules for all.

Spring Security: `oauth2ResourceServer().authenticationManagerResolver(...)` with
`JwtIssuerAuthenticationManagerResolver`, one manager per trusted issuer (`SecurityConfig`), decoders per issuer
(`IssuerJwtDecoders`, keys fetched lazily: an issuer that is down only fails its own callers).

**Configuration: one Spring profile per issuer** ([`TrustedIssuersProperties`](src/main/java/io/github/debajdutta/orderservice/security/TrustedIssuersProperties.java)).
Each issuer profile adds that issuer's settings (`app.security.issuers.<name>.*`); the API trusts every configured
issuer. Logging is a separate profile, `debug`, that combines with any of them.

| Profiles | Trusts | Run |
|---|---|---|
| *(none)* → default `auth-server` | auth-server | `./start.sh` |
| `auth-server` | auth-server | `SPRING_PROFILES_ACTIVE=auth-server ./start.sh` |
| `entra` | Entra | `SPRING_PROFILES_ACTIVE=entra ./start.sh` |
| `auth-server,entra` | both | `SPRING_PROFILES_ACTIVE=auth-server,entra ./start.sh` |
| `auth-server,entra,debug` | both, with debug logging | `SPRING_PROFILES_ACTIVE=auth-server,entra,debug ./start.sh` |

Files: [`application-auth-server.properties`](src/main/resources/application-auth-server.properties),
[`application-entra.properties`](src/main/resources/application-entra.properties). The default
(`spring.profiles.default=auth-server` in `application.properties`) applies only when **no** profile is given, so
`debug` alone trusts nothing: use `auth-server,debug`. No issuer configured stops the app at startup with a message
saying so. Adding an issuer (e.g. Okta, Cognito) is one more profile file.

Good to know: Spring doesn't check profile names. A typo (`entar`) silently loads nothing, and that issuer isn't
trusted. The startup lines show what is: one `Trusted issuer '<name>'` line per issuer. No spaces in the list
either (`auth-server, entra` without quotes splits into a shell command).

**Identity: an ID is only unique within its issuer.** Each issuer has its own users; nothing stops two issuers from
using the same ID for different people. OpenID Connect Core (5.7) says it directly: only issuer + subject together
identify a user. So Entra's IDs get a prefix (`app.security.issuers.entra.id-prefix=entra:`): an Entra user is
`entra:8ae0…`, an auth-server user stays `penn` (unprefixed, so existing orders keep their owner). The prefix is what
`createdBy` records and what the ownership rule compares: a user of one issuer can never own another issuer's
user's orders, even with the same raw ID. *Not built:* **account linking** (one person known to both issuers,
counted as one user): that needs an internal user table mapping both identities to one ID.

**Run it**

1. Start the auth-server, and make sure `infra/entra` is applied.
2. `SPRING_PROFILES_ACTIVE=auth-server,entra ./start.sh --skip-tests`. At startup:
   ```
   Profile entra: trusting tokens from https://login.microsoftonline.com/<tenant>/v2.0
   ... SecurityConfig : Trusted issuer 'auth-server': iss=http://localhost:9000, audience=order-service, principal claim=sub, id prefix=none, ...
   ... SecurityConfig : Trusted issuer 'entra': iss=https://login.microsoftonline.com/<tenant>/v2.0, audience=<api-client-id>, principal claim=oid, id prefix=entra:, ...
   ```
3. Run **both** Postman collections against this one service: [`order-service`](postman/order-service.postman_collection.json)
   (auth-server tokens) and [`order-service-entra`](postman/order-service-entra.postman_collection.json) (Entra tokens).
   Every result is the same as with each issuer alone.

**What you should see** in the access log:
```
GET /api/v1/orders -> 200 (14 ms) issuer=auth-server user=paige client=postman roles=[READER] scopes=[openid, orders.read, profile, orders.write]
GET /api/v1/orders -> 200 (16 ms) issuer=entra user=entra:<paige's oid> client=<postman client id> roles=[READER] scopes=[orders.read, orders.write]
GET /api/v1/orders -> 200 (11 ms) issuer=auth-server user=order-batch client=order-batch roles=[READER] scopes=[orders.read]
GET /api/v1/orders -> 200 (12 ms) issuer=entra user=entra:<batch service principal> client=<batch client id> roles=[READER] scopes=[orders.read]
```
**Negative check:** a token from any other issuer →
`GET /api/v1/orders -> 401 user=- reason="Invalid issuer" token(unverified): iss=<its issuer> kid=...`. With the
profile `entra` only, auth-server tokens get exactly this.

**Tests:** [`MultiIssuerSecurityIntegrationTest`](src/test/java/io/github/debajdutta/orderservice/security/MultiIssuerSecurityIntegrationTest.java)
(profiles `auth-server,entra`): both issuers accepted; each read with its own names (Entra's role name means nothing from the
auth-server, and the reverse); both issuers' application tokens; an Entra user whose raw ID is `penn` is not penn; an
unknown issuer gets 401 and its keys are never requested; a token naming the auth-server is verified with the
auth-server's keys only. [`TrustedIssuersPropertiesTest`](src/test/java/io/github/debajdutta/orderservice/security/TrustedIssuersPropertiesTest.java):
the startup checks.

*Further reading, not built:* introspection for opaque tokens (RFC 7662); a **multi-tenant** Entra app, where every
customer tenant is its own issuer (`…/<tenant-id>/v2.0`), so the allow-list becomes a pattern plus a list of allowed
tenants; a **federating broker** (Entra External ID, Keycloak, Auth0) that accepts sign-ins from many identity
providers and issues its own tokens, so the API trusts one issuer again.

## Data-level access (phase 5)

**What this does.** Scopes and roles answer *"may you call this endpoint?"*. Phase 5 adds *"which records and which
fields may you see?"*: the two most common API data leaks in the OWASP API Security Top 10 (API1 *Broken Object
Level Authorization*, API3 *Broken Object Property Level Authorization*). Everything is enforced with Spring Security
and works the same for both token issuers.

**The rules (built step by step)**

| Rule | Step |
|---|---|
| Every order has a **region** (`EU`, `US`, `APAC`), set at creation, never changed | 5.1 ✅ |
| Which regions a caller may see is a **region grant** in order-service's database | 5.1 ✅ |
| Admins manage grants through an admin API; a change counts on the caller's next request | 5.2 ✅ |
| Lists and search show only the caller's regions (filtered in the query: paging and totals stay right) | 5.3 ✅ |
| A single order outside your regions → **404** (its existence isn't revealed); creating outside → 403 | 5.4 ✅ |
| The customer's name is masked for Readers | 5.5 ✅ |
| One table-driven test proves every rule for every kind of caller (the access matrix below) | 5.6 ✅ |

**Who can do what (the access matrix).** Verified row by row by `AccessMatrixIntegrationTest` (step 5.6). Orders
used: penn's EU order, ada's EU order, the Entra user's EU order, one US order.

| Caller | Role | Regions | List, search | Get one order | Create | Change status / replace | Delete | Region grants API |
|---|---|---|---|---|---|---|---|---|
| paige | READER | US | US only, name masked | US 200; EU **404** | 403 | 403 | 403 | 403 |
| penn | WRITER | EU | EU only, full name | EU 200; US **404** | EU 201; US 403 | own 200; others' in EU 403; US **404** | 403 | 403 |
| `entra:<oid>` | WRITER (Entra) | EU | EU only, full name | EU 200; US **404** | EU 201; US 403 | own 200; penn's 403 | 403 | 403 |
| ada | ADMIN | all (no grants needed) | all, full name | 200 | any region 201 | any order 200 | 204 | 200 |
| order-batch | READER (application, read scope) | EU, US, APAC | all granted, name masked | 200 | 403 | 403 | 403 | 403 |
| noah | none | none | 403 | 403 (even for an unknown id) | 403 | 403 | 403 | 403 |

How to read it:
- **403** means "you may not do this kind of thing" (role or scope, or a record you can see but don't own).
- **404** means "this record doesn't exist for you": outside your regions it answers exactly like an unknown id.
- The endpoint check comes first: noah gets 403 even for an id that doesn't exist, so nothing is revealed.
- Bulk confirm keeps only the ids you may change (penn sends his, ada's and the US order: only his is confirmed).
- The Entra user follows the same rules as penn: the data rules use the caller's name, roles and grants, never the
  token issuer.

**Why grants live in the database, not the token.** The token says who you are and your coarse role (READER,
WRITER, ADMIN; ADMIN short-circuits to all regions). Which regions you may see is a business entitlement that
changes during a session and tends to grow (read in one region, edit in another, valid until a date). In a table it
takes effect on the next request, with no new token, and the identity provider stays free of order rules. In a
larger organisation these entitlements might come from a central entitlement service instead; `DataScopeProvider`
is the seam where that would plug in.

**Step 5.1: the data model** (5.1 itself enforces nothing; filtering starts in 5.3)

- **Orders:** `region` is required when creating (`"region": "EU"`; missing → 400 with `errors.region`), shown in
  every response and in search results, and can't be changed (the PUT body has no region). Orders that existed
  before the column get one once at startup, spread by id:
  `Assigned a region to 105 existing orders without one`. (`ddl-auto=update` adds the column; with Flyway this would
  be a proper migration.)
- **Region grants**, table `region_grant (principal, region, created_at, created_by)`, one row per caller and region.
  `principal` is our namespaced identity, exactly `Authentication.getName()`: `paige` (auth-server) or
  `entra:<oid>` (Entra). The table holds grants, not users; the two "paiges" are two principals with their own
  grants (no account linking).

  | Caller | Grants | Why |
  |---|---|---|
  | ADMIN (ada) | none needed | the role grants all regions |
  | `paige` (READER) | US | seeded |
  | `penn` (WRITER) | EU | seeded |
  | `order-batch` (Client Credentials) | EU, US, APAC | seeded: the reporting job reads everything |
  | Entra users `entra:<oid>` | granted by an admin (step 5.2) | their IDs exist only in your tenant |
  | anyone else with a role | none → sees nothing | fail closed |

  Seeded at startup if missing (`app.data-access.seed-grants[paige]=US` in `application.properties`); grants added
  later are kept: `Region grants: 5 grants for 3 principals (seeded 5 new)`.
- **Who am I:** `GET /api/v1/me` (any valid token) shows what the API knows about you:
  ```json
  { "user": "paige", "issuer": "auth-server", "roles": ["READER"], "scopes": ["openid", "orders.read", ...],
    "regions": ["US"], "unrestricted": false }
  ```
  ada: `"regions": ["EU", "US", "APAC"], "unrestricted": true`. An Entra user before any grant: `"regions": []`.
  Postman: **Who am I** in every user folder of both collections. DEBUG shows each lookup:
  `Data scope for paige: regions=[US]`.

**Step 5.2: managing grants (admin API)**

| Request | Body | Answer |
|---|---|---|
| `GET /api/v1/admin/region-grants` | | every caller with their regions |
| `GET /api/v1/admin/region-grants/{principal}` | | `{"principal":"paige","regions":["US"]}` (`[]` if none) |
| `PUT /api/v1/admin/region-grants/{principal}` | `{"regions":["US","EU"]}` | the new set (replaces; `[]` removes all) |
| `DELETE /api/v1/admin/region-grants/{principal}` | | 204, all removed (offboarding) |

- `{principal}` is the caller's identity exactly as `GET /api/v1/me` shows it: `paige`, `entra:<oid>`.
- **Who may:** ADMIN role **and** the `orders.write` scope (URL rule), and ADMIN again on the service methods
  (`@PreAuthorize`, defence in depth). penn, paige, or ada through a read-only app → **403**.
- **Takes effect on the caller's next request:** the scope is read from the table on every request, so paige's
  `GET /api/v1/me` shows the new regions with the token she already has.
- **Audit:** one line per change on the logger `io.github.debajdutta.orderservice.audit`:
  `Region grants changed by ada: paige [US] -> [EU, US]`; new rows record the admin in `created_by`.
  Not built: maker-checker (a second admin approving).
- **Entra users:** Terraform writes their identities into the generated Postman environment (`entraPaigeId`,
  `entraPennId`, `entraBatchId` = `entra:<oid>`); the Entra collection's folder *Admin – region grants (as ssop.ada)*
  gives them the same regions as their auth-server namesakes (order-service started with the `entra` profile).
- Postman: *Security → Admin – region grants (as ada)*, run after the other folders; it ends by restoring paige to `[US]`.

**Step 5.3: lists and search show only your regions**

- `GET /api/v1/orders` and `GET /api/v1/orders/search` return only orders in the caller's regions. The regions are a
  **condition in the SQL** (`o.region in (:regions)`): a Spring Data JPA `Specification` for the list
  (`OrderSpecifications`, combined with the optional status), the same condition in the search's JPQL, in both its
  data and count query. So `totalElements` / `totalMatches` and paging count only what the caller may see, and no
  other region's row is ever loaded.
- ADMIN: all regions. No grants: **200 with an empty list** (you may call the endpoint, you just see nothing; no query
  is run, since `IN ()` is invalid SQL).
- The regions come from `DataScopeProvider` (one small lookup), never from the request. (A subquery on the grant
  table would save that lookup but tie the order query to where grants are stored, bypassing the seam for an
  external entitlement service.)
- With `SPRING_PROFILES_ACTIVE=auth-server,debug`: `DEBUG ... Listing orders for paige within regions=[US]`.

**Method security for data access: which annotation when** (all four from `@EnableMethodSecurity`)

| Annotation | Runs | Use it for | Avoid it for | Here |
|---|---|---|---|---|
| `@PreAuthorize` | before the method | allow/deny the whole call from arguments: role, ownership, region of the target | anything that needs the result | ownership (`@orderAccess.isCreator`), admin API |
| `@PostAuthorize` | after the method | allow/deny based on the returned object (`returnObject`) | side-effecting methods: the work is already done when it denies | step 5.4: a single order outside your regions |
| `@PreFilter` | before the method | remove elements of a collection **argument** the caller may not touch | when dropping must be visible: it's silent, so report what was done | `POST /api/v1/orders/bulk-confirm` |
| `@PostFilter` | after the method | remove elements of a returned **collection**: small, bounded lists, a last safety net | **lists and paging**: rows are loaded first, totals and page sizes are wrong, the expression runs per element, no `Page` support | `GET /api/v1/orders/recent` |

*Main data filtering belongs in the query* (Specification / `WHERE`), not in `@PostFilter`. The demonstrations show why:

- `GET /api/v1/orders/recent` (**`@PostFilter`**): loads the 10 newest orders of all regions, then removes those
  outside your regions. If the 10 newest are all APAC, paige gets **none**, even though she has US orders: "the
  visible part of the newest 10" is not "my 10 newest". And the filter expression runs (a grant lookup) per element.
- `POST /api/v1/orders/bulk-confirm` with `[ids]` (**`@PreFilter`**): before the method runs, Spring Security removes
  every id the caller may not change (`@orderAccess.canChange`: in their regions, and their own unless ADMIN); the
  remaining CREATED orders are confirmed. Silent by nature, so the response reports it:
  `{"requested": 3, "confirmed": [101]}`. URL rule as for creating (WRITER + `orders.write`).

**Interview points:** "Roles stop you calling an endpoint; data-level access decides which rows. Filter in the query,
so paging and counts are right and nothing leaks into memory. `@PostFilter` is for small lists or as a safety net,
`@PreFilter` for incoming collections, and both run per element. Return 200 with an empty list when the caller has
no data, not 403: they may use the endpoint." Tests: `RegionFilteringIntegrationTest`.

**Step 5.4: single orders (closing BOLA, OWASP API1)**

| Request | In your regions | Outside your regions |
|---|---|---|
| `GET /orders/{id}` | 200 | **404**, same body as an id that doesn't exist |
| `PUT` / `PATCH /orders/{id}` | your own (or ADMIN) → 200; someone else's → 403 | **404** |
| `POST /orders` with `"region"` | 201 | **403** (the region is your own input: nothing is hidden) |

- **Why 404, not 403:** a 403 confirms the order exists, so trying ids would map out other regions' orders. Inside
  your regions the order is visible anyway, so the ownership 403 reveals nothing.
- **How:** `GET` uses **`@PostAuthorize`** on the returned order (`@dataScope.current().allows(returnObject.region())`),
  the textbook case: read-only, nothing has happened when it denies. Changes use **`@PreAuthorize`**
  (`@orderAccess.inScope(#id) and (hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication))`), checked before
  anything changes. Both carry **`@HandleAuthorizationDenied(handlerClass = OrderAccessDeniedHandler.class)`**, which
  turns a denial into 404 (out of region) or 403 (in region, not allowed). Creating:
  `@PreAuthorize("@dataScope.current().allows(#req.region())")`.
- **Log**, for every out-of-scope attempt (typical of probing ids):
  `WARN ... Out-of-scope access: user=penn get order 102 (region US, allowed regions=[EU]) -> 404`.
- Postman: *ada – setup* also creates a US order (`adaUsOrderId`); *penn* gets 404 on reading and changing it and 403
  on creating in US; *ada* deletes it at the end. Entra users need their grants first (5.2's Entra admin folder).
- Tests: `SingleOrderAccessIntegrationTest` (404 body identical to a missing id, ownership 403 inside, ADMIN
  everywhere, no grants → 404, create outside → 403). Tests written before regions now give their callers an EU grant.

**Step 5.5: field-level access, personal data (OWASP API3)**

| | READER (paige; order-batch holds the Reader role) | WRITER, ADMIN |
|---|---|---|
| `customerName` in every order response (get, list, search, recent) | masked: `"J*** D***"` | full |
| Filter search by `customer`, sort by customer (`orderBy=customer`, `sort=customerName`) | **403** | allowed |
| `createdBy` / `updatedBy` | visible | visible |

- **How:** field-level access with DTOs. `OrderResponseMapper` (and the search response mapper) build every response
  through `MaskingPolicy`, which checks the caller's roles through the role hierarchy (ADMIN counts as WRITER). The
  entity keeps the real value; only the response differs. Spring Security's alternative, `@AuthorizeReturnObject`
  with `@HandleAuthorizationDenied` on a getter, proxies the returned object; Java records can't be proxied, so DTOs
  are the natural fit here.
- **Why filter and sort are blocked:** masking the output protects nothing if the hidden value can be queried. A
  Reader trying `customer=a`, `an`, `ann`... (or sorting) could rebuild the names. Logged as WARN:
  `Reader paige tried to filter or sort by customer -> 403`.
- **Region-specific rules:** `MaskingPolicy` takes the order's region on purpose. Privacy rules often depend on role
  and on where the data belongs (e.g. GDPR for EU customers: "EU names only for the creator and ADMIN"); that would be
  one more condition there. Not built.
- **What stays visible, and why:** `createdBy` / `updatedBy` are employees' identities. Masking them is an option for
  production, but here they're what the ownership rules are about. The actor in logs (`by=penn`, `user=penn`) is not
  masked either: "who did what" is the audit trail, and masking it in one line would protect nothing while the access
  line shows it anyway. For Entra users it's already pseudonymous (`entra:<oid>`).
- **Personal data never goes into logs, at any level (not even DEBUG/TRACE).** A log level is a runtime switch,
  logs travel to central systems and outlive erasure requests, and DEBUG gets switched on in production to chase
  problems. Logs carry identifiers (`order id=101`, `user=paige`); to see the real values in development, call the API
  as penn or ada, or query the database. DEBUG says only that masking happened:
  `Masked [customerName] for paige on 3 order(s)`.
- Tests: `DataMaskingIntegrationTest` (masked everywhere for a Reader, full for Writer/Admin, Reader role of an app,
  filter/sort → 403, the name never in the log), `MaskingPolicyTest`. Postman: paige's list checks the masking;
  *paige cannot search by customer → 403*.

**Step 5.6: the access matrix**

`AccessMatrixIntegrationTest` checks the matrix at the top of this section row by row: 53 cases, each one request with
its expected status and a short reason (`penn status US -> 404 (outside his regions: 404, not 403)`). Two tables:
*what you see* (list and search per caller: regions returned, name masked or not) and *what you may do* (get, create,
change status, replace, delete, the grants API, on your own region's and another region's orders), plus one bulk
confirm case. When a rule changes, the matrix is the one place that shows what else changed.

```bash
./mvnw test -Dtest=AccessMatrixIntegrationTest
```

**What phase 5 doesn't do (on purpose)**

- **No row-level security in the database** (e.g. MySQL views or PostgreSQL RLS policies). The rules are in the
  application, next to the other access rules, and tested there. Database-level rules are a second line of defence
  when other applications read the same tables.
- **No central entitlement service.** Grants live in order-service's own table; `DataScopeProvider` is the seam where
  an entitlement or policy service (or a policy engine such as OPA) would plug in.
- **One masked field.** Only `customerName` is personal data in this model. A real model would list its personal
  fields once, mask them through the same policy, and cover exports and caches as well.
- **Grants are per region only.** No expiry dates, no "read in one region, write in another", no delegation. The
  table and `DataScope` are where those would go.

## Calling inventory-service (phase 7): order-service's own token

Before an order is created, order-service asks [inventory-service](../inventory-service/) whether the product is in
stock. That call is **east-west** traffic (service to service), and order-service makes it **as itself**:

```
POST /api/v1/orders (user's token, aud order-service)
  1. URL rule + region rule (as before): may this user create an order here?   no -> 403, inventory is never asked
  2. stock check: GET inventory-service /api/v1/stock?product=...
       with order-service's OWN token: client "order-service", scope inventory.read, aud inventory-service
  3. save the order -> 201
```

**Why its own token, not the user's:**
- The user's token is for order-service (`aud = order-service`); inventory-service rejects it (401). That's the point
  of the audience check: a token is good only at the API it was issued for.
- "Just forward the user's token" makes every downstream service accept tokens never meant for it, and widens the
  damage of a stolen token with each hop. When the downstream service needs to know the user, the standard answer is
  **token exchange** (RFC 8693; Entra's On-Behalf-Of flow): a new token for that service, for that user. Not built
  here: the stock check doesn't depend on who the user is.
- **Least privilege:** the client `order-service` may only read stock (`inventory.read`), not change it.

**How the token is obtained** ([`inventory/InventoryClientConfig`](src/main/java/io/github/debajdutta/orderservice/inventory/InventoryClientConfig.java)):
- `spring-boot-starter-security-oauth2-client` with a client registration `inventory`: grant `client_credentials`,
  client id `order-service`, secret from `ORDER_SERVICE_CLIENT_SECRET`, token endpoint configured directly (no
  discovery at startup: order-service starts even when the auth-server is down).
- A `RestClient` with Spring Security's `OAuth2ClientHttpRequestInterceptor`: before each call it asks an
  `AuthorizedClientServiceOAuth2AuthorizedClientManager` for the token and adds `Authorization: Bearer ...`.
- **One token for the service, cached:** the principal is fixed to `order-service` (the interceptor would otherwise
  key tokens by the signed-in user: one token per user). The token is reused until about a minute before it expires,
  so with 5-minute tokens the auth-server sees roughly **one token request every 4 minutes**, however many orders.
  If inventory-service answers 401/403, the cached token is dropped and the next call gets a new one.
- **Timeouts** on both calls (token and stock): 2 s to connect, 3 s to read.

**Mutual TLS to inventory-service (step 7.2).** The stock call goes to `https://localhost:8082`, and order-service
presents its **client certificate** (`CN=order-service`, from `certs/dev/`). inventory-service accepts only workloads
with a certificate from the platform CA and checks the name against its allow-list; order-service in turn trusts
**only the platform CA** for this connection, so a server with another certificate can't pose as inventory-service.
The essential configuration:
```properties
app.inventory.base-url=https://localhost:8082
app.inventory.ssl-bundle=inventory-client
spring.ssl.bundle.pem.inventory-client.keystore.certificate=file:${CERTS_DIR:../certs/dev}/order-service.crt
spring.ssl.bundle.pem.inventory-client.keystore.private-key=file:${CERTS_DIR:../certs/dev}/order-service.key
spring.ssl.bundle.pem.inventory-client.truststore.certificate=file:${CERTS_DIR:../certs/dev}/ca.crt
```
`InventoryClientConfig` builds the inventory `RestClient`'s request factory from that bundle plus the timeouts
(Spring Boot's `ClientHttpRequestFactoryBuilder` + `HttpClientSettings.withSslBundle`); the token request to the
auth-server doesn't use it. At startup:
```
INFO ... Inventory client: https://localhost:8082, client certificate CN=order-service (expires 2027-12-20T...), trusting the platform CA only
```
After renewing order-service's certificate, restart order-service (inventory-service reloads its own automatically).

**What the user sees** ([`inventory/InventoryStockCheck`](src/main/java/io/github/debajdutta/orderservice/inventory/InventoryStockCheck.java)):

| Situation | Answer | order-service log |
|---|---|---|
| in stock | 201 | `INFO Stock check: available (requested 2, in stock 120)` |
| not enough | **409** "Not enough stock for this product." | `INFO Stock check: not enough (requested 1, in stock 0) -> 409` |
| unknown product | **409**, same message | `INFO Stock check: unknown product (requested 1) -> 409` |
| inventory-service down or slow (timeout) | **503** + `Retry-After: 30`, "Stock can't be checked right now..." | `WARN Stock check failed: inventory-service unreachable (ConnectException) -> 503`: the root cause type says which (`ConnectException` = not running, `HttpTimeoutException` = too slow) |
| inventory-service failing (5xx) | 503 | `WARN Stock check failed: inventory-service answered 500 -> 503` |
| no token (auth-server down, or it refused the client) | 503 | `WARN Stock check failed: no token for inventory-service (invalid_client) -> 503` |
| inventory-service refuses the token (401/403) | 503 | `ERROR Stock check refused by inventory-service (403): check order-service's client and scopes -> 503` |
| mutual TLS fails | 503 | `WARN Stock check failed: TLS handshake with inventory-service failed (SSLHandshakeException: <reason>) -> 503`. The reason says which side refused: `PKIX path building failed` = we don't trust inventory's certificate (wrong CA, expired); `Received fatal alert: bad_certificate` / `certificate_required` = inventory refused ours |

**Fail closed:** when stock can't be checked, no order is created. "Create it anyway" would let orders through exactly
when a dependency is down and nobody is looking. The check runs **outside a database transaction**, so a slow
inventory-service never holds a database connection. The log lines name the quantity and the outcome, not the product
(order content stays out of order-service's logs); inventory-service logs which product it was asked about.

**Known limits (on purpose, for now):**
- **Check-then-act:** two orders for the last unit can both pass. Closing that means reserving stock (decrement, release
  if the order fails): a write scope and compensation, a saga.
- **Replacing an order (`PUT`) doesn't check stock**; only creating does.
- **No retries or circuit breaker:** a retried `POST` could create an order twice without an idempotency key.
- **order-service still has a client secret** for its token request: a shared password that can leak through
  configuration, and that anyone can use to get order-service's tokens. Replacing it with order-service's key
  (`private_key_jwt`) is the planned side track "no more client secrets" (root README, Roadmap).
- **The token isn't bound to the certificate:** a stolen token still needs one of our certificates, but any of them.
  Certificate-bound tokens (RFC 8705) are part of the same side track.

Whichever issuer signs the **users** in (`auth-server`, `entra` or both), order-service's own identity is at the
auth-server. With Entra, the equivalent would be an application permission on an inventory API registration.

## Logging

**Access log (always on, INFO):** one line per API request, by `security/AccessLogFilter`:
```
GET  /api/v1/orders -> 200 (12 ms) user=paige client=postman roles=[READER] scopes=[openid, orders.read]
POST /api/v1/orders -> 403 (3 ms) user=order-batch client=order-batch roles=[READER] scopes=[orders.read]
GET  /api/v1/orders -> 401 (2 ms) user=- reason="An error occurred while attempting to decode the Jwt: The aud claim is not valid" token(unverified): iss=http://localhost:9000 kid=8f2c...
```
- Who called (`user`: the token's `sub`, or `oid` with the `entra` profile), through which app (`client_id`, or `azp`
  for Entra), with which rights (the effective roles and scopes, after Entra's names are mapped), and the result.
  A 401 shows **why** the token was rejected (expired, wrong audience, bad signature), without debug logging,
  and **where the token claims to come from**: its `iss` and the `kid` of its signing key. "No matching key(s)
  found" looks the same for a token from the wrong issuer, from another tenant, or signed with a key the issuer has
  replaced (our auth-server does that at every restart when it runs without its keystore); `iss` and `kid` tell them
  apart. Both are read
  without verifying the token (it was just rejected), hence the `unverified` label: they are only logged, never
  used, and sanitized like every other value.
- **Once at startup (INFO), one line per trusted issuer:** how its tokens are checked and read: `Trusted issuer
  'entra': iss=..., audience=..., principal claim=..., id prefix=..., role mapping=..., scope mapping=..., app tokens: ...`.
  The first thing to check when every call gets 401 or 403.
- **`issuer=`** in each access line names the trusted issuer the token came from (`auth-server`, `entra`).
- **`request=`** at the end of each access line is the `X-Request-Id` the gateway sets on every call it forwards (`-` for a
  call that didn't come through the gateway): the same ID is in the gateway's log line and its error answers, so one
  search finds both sides of a call. A direct caller could send any value, so it is sanitized like every other one.
- **Requests rejected by the request firewall** (Spring Security's `StrictHttpFirewall`: `//` or `/../` in the path,
  encoded slashes, semicolons, ...) never reach the security filter chain, so the access line above can't see them.
  A `RequestRejectedHandler` logs them on the same logger and answers 400 as Problem Details:
  `WARN ... PATCH /api/v1/orders//status -> 400 rejected by the request firewall: The request was rejected because
  the URL was not normalized`. Typical of probing, sometimes of a client bug (an empty path variable).
- Never logged: the token, request bodies, query strings. `/actuator/health` is skipped (probe noise).
- Handled exceptions are not logged again (`spring.mvc.log-resolved-exception=false`): with DevTools, Spring would
  log every deliberate 403/404/409 as a WARN `Resolved [...]` line; the access log already shows the request and status.
- Logger `io.github.debajdutta.orderservice.access` (raise to WARN to silence it).

**Debug logging (off by default):** add the profile `debug` to the issuer profile(s), e.g.
`SPRING_PROFILES_ACTIVE=auth-server,debug ./start.sh --skip-tests` (`debug` alone would trust no issuer). It loads
[`application-debug.properties`](src/main/resources/application-debug.properties):

| Logger | Level | Shows |
|---|---|---|
| `org.springframework.security` | DEBUG | filter chain per request, `Authenticated token`, granted authorities, `Secured ...` or access denied, the discovery/JWKS fetch |
| `org.springframework.security.oauth2.server.resource` | TRACE | bearer-token extraction, why a token was rejected |
| `org.springframework.security.web.access`, `org.springframework.security.authorization` | TRACE | which URL rule matched, each authorization decision (scope, role) |
| `org.springframework.web` | DEBUG | which controller method handled the request |
| `org.hibernate.SQL` | DEBUG | SQL statements (e.g. the ownership lookup), with `?` for the values. The bound values are deliberately **not** logged (`org.hibernate.orm.jdbc.bind` stays off): they include customer names |
| `io.github.debajdutta.orderservice` | DEBUG | our own code, identifiers only: `Listing orders for paige within [EU]`, `Masked [customerName] for paige on 3 order(s)`, `Order search OrderSearchCriteria[customer=<given>, sort=PLACED desc, offset=0, limit=20, regions=[EU]] -> 1 of 1 matches` |

A single logger can also be raised with an environment variable, e.g. `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_SECURITY=DEBUG ./start.sh`.

**Safe logging (applies to everything above):**
- **Log injection** (OWASP, CWE-117): values from outside (parameters, typed usernames, Basic-auth client ids, even
  token claims) could contain line breaks and forge extra log lines: a false audit entry, a way to hide an attack
  from monitoring, or a payload for a log viewer. Every logged value goes through `security/LogSafe`, which turns
  control characters into `_` and caps the length; tests try to forge a line.
- **Personal data:** usernames (`sub`) are personal data. Fine for demo users; in production decide retention and
  access to logs, and consider logging a pseudonymous id (Entra's `oid`) instead of a name.
- **Identifiers, not data:** our log lines name the order by its id (and region, status) and the caller by the
  token's subject, never the customer's name, the product, amounts, search terms or bodies. A search logs **which**
  filters were set (`customer=<given>`), not what was typed (`OrderSearchCriteria#toString`). To check a value while
  debugging, take the id from the log and look the order up (as penn or ada, or in MySQL). Tests:
  `DataMaskingIntegrationTest` (`theNameNeverAppearsInTheLog`, `searchTermsNeverAppearInTheDebugLog`, at DEBUG).
- **Debug profile = local only:** it is very noisy and shows request details from Spring's own loggers. It no longer
  logs SQL parameter values, so personal data stays out even here; still opt-in, not for production.


## API

Base path: `/api/v1`. Request and response bodies are JSON.

| Method | Path | Purpose | Success | Errors |
|---|---|---|---|---|
| GET | `/orders?status=&page=&size=&sort=` | List orders (paged, optional status filter) | 200 | 400 |
| GET | `/orders/{id}` | Get one order | 200 | 404 |
| POST | `/orders` | Create an order (stock is checked first) | 201 + `Location` | 400, 403, 409 (not enough stock), 503 (stock can't be checked) |
| PUT | `/orders/{id}` | Replace editable fields (only while `CREATED`) | 200 | 400, 404, 409 |
| PATCH | `/orders/{id}/status` | Change status (`{"status":"CONFIRMED"}`) | 200 | 400, 404, 409 |
| DELETE | `/orders/{id}` | Delete an order | 204 | 404 |
| GET | `/orders/search?...` | Search with filters, sorting and paging (below) | 200 | 400 |
| GET | `/me` | Who am I: identity, issuer, roles, scopes, regions I may see | 200 | 401 |

Create request example:

```json
{ "customerName": "Jane Doe", "product": "Laptop Stand", "quantity": 2, "unitPrice": 49.99, "region": "EU" }
```
The product must be in inventory-service's stock (its demo stock: inventory-service README); "27-inch Monitor" and
"Standing Desk" are sold out (409).

Ops endpoints (not versioned): `/actuator/health`, `/actuator/info`, `/actuator/metrics`, `/actuator/mappings`.

### Search

`GET /api/v1/orders/search` deliberately uses an API vocabulary that differs from the database model,
and translates it explicitly:

| Parameter | Meaning | Notes |
|---|---|---|
| `customer` | customer name contains | case-insensitive; `%` and `_` are matched literally |
| `item` | product name contains | case-insensitive |
| `state` | `open` (CREATED + CONFIRMED), `in_transit`, `delivered`, `cancelled` | coarser than the internal status |
| `minTotal`, `maxTotal` | order total range | total = quantity × unit price (computed) |
| `placedFrom`, `placedTo` | date range, e.g. `2026-11-01` | UTC calendar days, both inclusive |
| `orderBy` | `placed` (default), `total`, `customer`, `item` | whitelist; anything else is a 400 |
| `direction` | `asc` or `desc` (default) | |
| `limit`, `offset` | page size 1-100 (default 20), offset ≥ 0 | |

Example: `/api/v1/orders/search?state=open&minTotal=200&orderBy=total&direction=desc&limit=10`

The response contains `results[]` (orderNumber, customer, item, quantity, total, state, placedOn, href),
`paging` (offset, limit, totalMatches, hasMore) and the applied `sort`. All invalid parameters are reported together in one 400.

### Errors

Every error uses the same Problem Details shape:

```json
{
  "type": "about:blank",
  "title": "Validation error",
  "status": 400,
  "detail": "Request validation failed",
  "instance": "/api/v1/orders",
  "errors": { "quantity": "must be greater than or equal to 1" }
}
```

### Versioning

The version is part of the path (`/api/v1/...`) and each handler declares the version it serves,
e.g. `@GetMapping(path = "/{id}", version = "1")`, so a v2 handler can be added next to v1 later.
Unsupported versions such as `/api/v2/...` return 400. See `config/ApiVersioningConfig`.

## Design

```
io.github.debajdutta.orderservice
├── order
│   ├── domain/       Order entity, OrderStatus (lifecycle rules)
│   ├── dto/          Request/response records with Bean Validation
│   ├── repository/   Spring Data JPA repository
│   ├── service/      Business logic and transactions
│   ├── web/          REST controller
│   └── search/       Search feature as a vertical slice (see below)
├── common
│   ├── exception/    Exceptions + GlobalExceptionHandler (Problem Details)
│   └── web/          PageResponse, CurrentActorProvider
├── security/         SecurityConfig (rules, issuer selection), TrustedIssuersProperties + IssuerJwtDecoders (trusted issuers), TokenAuthorities (token → roles/scopes), Roles, OrderAccess (ownership), actor, 401/403 handlers
└── config/           API versioning, sample data
```

Key decisions:

- **DTOs, not entities, over HTTP.** Records with Bean Validation for requests and responses; the JPA entity never leaves the service layer.
- **CRUD is layered; search is a vertical slice.** `order/search` holds everything the search feature needs: controller, request and response types, mappers, API vocabulary and its own `EntityManager` query. Only the controller and request/response types are public; the rest is package-private, so the compiler enforces the boundary. It shares only the `Order` entity with the rest of the app.
- **Explicit mapping in search.** `request (API terms) → criteria (domain terms) → JPQL → entities → response (API terms)`. Every filter value is a bound parameter, and sorting only uses whitelisted expressions, so user input never reaches the SQL text.
- **Rules live in the domain.** Allowed status transitions are defined on `OrderStatus`; only `CREATED` orders can be edited.
- **Security added without touching business code.** `createdBy`/`updatedBy` come from the `CurrentActorProvider` interface; its implementation reads the authenticated user from Spring Security's `SecurityContext`.
- **Two levels of authorization.** URL rules in `SecurityConfig` are the coarse gate (role per endpoint, deny by default); `@PreAuthorize` on service methods handles rules that need data (ownership).
- **Identity from the token.** The API keeps no users: the authorization server decides who someone is and which roles they have; the API decides what a role may do. `TokenAuthorities` is the one place that knows where roles appear in a token, so trusting another identity provider means adapting that class.

## Configuration

Settings are in `src/main/resources/application.properties`; database values come from environment variables
(loaded from `.env.local` by `start.sh`).

| Variable / property | Default | Purpose |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME` | `localhost`, `3306`, `orders_db` | MySQL location |
| `DB_USERNAME` | `orders_app` | MySQL user |
| `DB_PASSWORD` | *(none, required)* | MySQL password |
| `app.seed-data` | `true` | Generate sample orders on startup |
| `app.seed-order-count` | `100` | Number of orders to top the table up to |
| `AUTH_ISSUER_URI` | `http://localhost:9000` | Our auth-server's issuer (`app.security.issuers.auth-server.issuer-uri`) |
| `AUTH_AUDIENCE` | `order-service` | The audience its tokens must carry |
| `SPRING_PROFILES_ACTIVE` | *(none → `auth-server`)* | Which token issuers are trusted (`auth-server`, `entra`, or both) and `debug` logging |
| `ENTRA_ISSUER_URI`, `ENTRA_API_CLIENT_ID` | *(none; profile `entra`)* | Entra's issuer and the API's client ID, from `infra/entra/generated/entra.env` |
| `INVENTORY_BASE_URL` | `https://localhost:8082` | inventory-service (`app.inventory.base-url`); timeouts `app.inventory.connect-timeout` 2s, `read-timeout` 3s |
| `CERTS_DIR` | `../certs/dev` | order-service's client certificate and the platform CA for the mutual-TLS call (`certs/generate-dev-certs.sh`) |
| `ORDER_SERVICE_CLIENT_SECRET` | `order-service-secret` (demo) | order-service's client secret at the auth-server, for its own token; must match the auth-server's `APP_ORDER_SERVICE_CLIENT_SECRET` |

Sample data is deterministic and existing rows are never changed. To regenerate: `TRUNCATE TABLE orders;` and restart.

## Testing

```bash
cd order-service
./mvnw test
```

Tests use an in-memory H2 database in MySQL mode, so no database server is needed.
They cover CRUD, validation, status rules, paging, versioning, actuator health and every search filter and error case.
`OrderSecurityIntegrationTest` covers the access policy end to end with access tokens (built by spring-security-test's
`jwt()`, with a subject, scopes and a `roles` claim, run through the real `TokenAuthorities` converter): 401 for no or
invalid tokens, scope AND role per endpoint (e.g. a writer through a read-only app), role hierarchy, deny-by-default, and
the ownership rule. `TokenAuthoritiesTest` checks the claim mapping. `IssuerTokenValidatorTest` checks the rules
behind the signature that are ours, not Spring's defaults: a token for another API (e.g. order-service's own
inventory token) or without `aud` is rejected, as is another issuer's or an expired one; each issuer has its own audience.
Business tests run as a mock admin. No auth-server and no inventory-service are needed to run the tests:
`inventory/FakeStockCheck` (in `src/test`) answers the stock check, "in stock" unless a test says otherwise.
`InventoryStockCheckTest` runs the real HTTP client against a mock inventory-service (`MockRestServiceServer`):
order-service's own token in the request, product names encoded, and every answer mapped (200, 404 → 409, 5xx /
timeout / 401 / 403 / no token → 503), each with its log line (quantities, status or error type; never the token, the
secret or the product). `InventoryMtlsClientTest` runs it over **real HTTPS** against a small JDK
HTTPS server that requires a client certificate: order-service's certificate is presented (the server sees
`CN=order-service`), a server with a certificate from another CA isn't trusted (503, WARN with `PKIX path building failed`), and without a client certificate
the connection is refused (503). Test certificates are created in memory (`support/TestPki`; no private keys committed),
and `support/TestCertificates` points the app's SSL bundle at them, so tests don't need `certs/dev/`.
`OrderStockCheckIntegrationTest`: 201 / 409 / 503 with no order saved, and the region rule checked before the stock.

## History and roadmap

This service was built in tagged steps (phase 1: the API, phase 2: Spring Security). The tag list with
diffs, notes for older tags and the roadmap are in the [root README](../README.md#how-to-follow-along).
