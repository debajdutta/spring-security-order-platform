# spring-security-order-platform

A learning and portfolio project that shows **Spring Security step by step** on a small order platform:
from HTTP Basic and database users, to an own OAuth2 / OpenID Connect token issuer, to Microsoft Entra ID.
Every step is a git tag, so you can check out any point and see exactly what changed.

**Stack:** Java 21 · Spring Boot 4.2 (Spring Framework 7) · Spring Security 7 · Spring Authorization Server · Spring Data JPA / Hibernate · MySQL 8 · Maven

> **Phase 3 complete (`v0.3.0-phase3`):** an own authorization server ([`auth-server`](auth-server/)) issues JWTs;
> order-service is an OAuth2 resource server that checks the app's **scope** and the user's **role** per endpoint,
> keeps its **ownership** rule, accepts only tokens meant for it (**audience**), and lets backend jobs in with
> **application roles**. Both services log every request and security event.

> **Phase 4 complete (`v0.4.0-phase4`):** Microsoft Entra ID. The Entra setup (API, scopes, app roles, clients,
> consent, test users) is created with Terraform in [`infra/entra`](infra/entra/). With the profile `entra`,
> order-service accepts Entra user and application tokens: Entra's role and scope names are mapped to ours, the user is
> `entra:<oid>`, an application permission also counts as the app's scope, and the access rules are unchanged. One
> Spring profile per token issuer: with `auth-server,entra`, one order-service trusts both at once.

> **Phase 5 complete (`v0.5.0-phase5`):** data-level access, beyond scopes and roles. Orders have a region; callers
> get region grants in order-service's database, managed by admins through an API. Lists and search show only your
> regions (filtered in the query); a single order outside them answers 404, as if it didn't exist (OWASP API1, BOLA);
> Readers see the customer's name masked and may not filter or sort by it (OWASP API3). One table-driven test proves
> who can do what, on which data, for both token issuers (see the order-service README, *Data-level access*).

> **Phase 6 complete (`v0.6.0-phase6`):** auth-server persistence. Step 6.1: the auth-server's users and roles in its
> own database (`auth_db`), in Spring Security's standard tables; see the auth-server README, *Where users are stored*.
> Step 6.2: clients and authorizations in `auth_db` too, and a signing key loaded from a keystore, so tokens survive an
> auth-server restart; see the auth-server README, *Where clients, authorizations and the signing key are stored*.

> **Phase 7 complete (`v0.7.0-phase7`):** service-to-service security. Step 7.1: a second service,
> [`inventory-service`](inventory-service/), and order-service calls it **as itself** before creating an order: its own
> access token (OAuth2 Client Credentials, scope `inventory.read`, audience `inventory-service`), cached and renewed by
> Spring Security, never the user's token. Out of stock → 409; inventory down → 503 and no order (fail closed).
> Step 7.2: the connection between the two uses **mutual TLS**: inventory-service accepts only workloads with a client
> certificate from the platform CA (a local CA from `certs/generate-dev-certs.sh`) and checks which workload it is.
> Not yet: order-service still authenticates to the auth-server with a client secret, and its tokens aren't bound to
> its certificate; see the side track "No more client secrets" in the Roadmap.

> **Phase 8 in progress (this branch):** the front door (north-south). Step 8.1: a [`gateway`](gateway/) (Spring
> Cloud Gateway, WebFlux, :8081) in front of order-service: `/api/**` routed unchanged (order-service still checks
> every token), everything else 404, timeouts, Problem Details for 503/504 without internal details, a generated
> `X-Request-Id`, client `X-Forwarded-*` headers removed, an access log. Step 8.2: sign-in at the gateway (BFF,
> profile `entra`): the browser signs in with Microsoft Entra ID at the gateway, which authenticates to Entra with a
> **certificate** (`private_key_jwt`, no client secret) and PKCE, keeps the tokens in its server session and adds the
> access token to API calls; a client's own bearer token still goes on unchanged; CSRF for session requests.
> order-service logs the gateway's request id. Step 8.3: BFF hardening: logout that ends the Entra session too
> (RP-Initiated Logout), the CSRF token as an `XSRF-TOKEN` cookie for the browser app, cookie attributes, idle and
> absolute session timeout, no CORS (tested). Next: orders-ui through the gateway.

## Services

| Service | Port | What it does | README |
|---|---|---|---|
| **gateway** | 8081 | Single entry point: routes `/api/**` to order-service; timeouts, safe errors, request id, access log; with profile `entra` also the browser's sign-in (BFF: tokens in the server session, certificate credential at Entra). Phase 8 | [gateway/README.md](gateway/README.md) |
| **order-service** | 8080 | Orders REST API: CRUD, status lifecycle, search, versioning; role and ownership rules | [order-service/README.md](order-service/README.md) |
| **inventory-service** | 8082 (HTTPS) | Stock levels; called by order-service with order-service's own token (Client Credentials), over mutual TLS. Phase 7 | [inventory-service/README.md](inventory-service/README.md) |
| **auth-server** | 9000 | OAuth2 / OIDC authorization server (Spring Authorization Server): sign-in, JWT access tokens, public keys | [auth-server/README.md](auth-server/README.md) |
| **orders-ui** | 4200 | Browser client (Angular 21 SPA): signs in with Microsoft Entra (MSAL, Auth Code + PKCE) and calls order-service as the user. Side track | [orders-ui/README.md](orders-ui/README.md) |

Each service is an independent Spring Boot application with its own Maven build (`pom.xml`, `mvnw`); orders-ui is an
npm project (`npm start`).

## Architecture

Phase 2 (tags up to `v0.2.0-phase2`): order-service checked passwords itself:

```
client ──HTTP Basic──▶ order-service ──▶ MySQL (orders, users)
```

Phase 3 (tags from `phase3-step0`, `v0.3.0-phase3`): the auth-server owns users and passwords; order-service only validates tokens:

```
client ──1. sign in, get JWT──▶ auth-server (:9000)
   │                                │ publishes public keys (/oauth2/jwks)
   └──2. Bearer JWT──▶ order-service (:8080) ──verifies signature, issuer, expiry, audience; checks scopes + roles──▶ MySQL (orders)
```

In phase 4 Microsoft Entra ID takes the auth-server's place (or sits next to it); order-service only changes configuration.

In phase 6 the auth-server keeps its users, clients and issued tokens in a database of its own (`auth_db`), not in
memory, and loads its signing key from a keystore; order-service's
database never holds users or passwords:

```
auth-server (:9000) ──▶ MySQL auth_db (users, clients, tokens)      order-service (:8080) ──▶ MySQL orders_db (orders, region grants)
```

The browser client (side track, tag `side-angular-spa`) is one more client of the same API, with its own Entra
registration; order-service doesn't change:

```
browser ── orders-ui (:4200) ──sign in (Auth Code + PKCE, MSAL)──▶ Entra ID
              └──/api, Bearer JWT, through the dev-server proxy──▶ order-service (:8080) ── same rules
```

In phase 7 order-service calls another service (east-west traffic) with **its own** token, not the user's:

```
user ──Bearer (aud order-service)──▶ order-service (:8080) ──1. client_credentials (once, cached)──▶ auth-server (:9000)
                                          └──2. HTTPS + client certificate (CN=order-service) + Bearer (aud inventory-service, scope inventory.read)
                                                ──▶ inventory-service (:8082) ──▶ MySQL inventory_db
```
inventory-service checks three things, in order: the **certificate** in the TLS handshake (one of our workloads?), the
**workload name** against its allow-list (allowed here?), then the **token** (what may it do?).

In phase 8 a gateway becomes the single entry point for browsers and API clients (north-south); east-west calls
don't go through it:

```
browser ──cookie──▶ gateway (:8081) ──/api/** + session's token + X-Request-Id──▶ order-service (:8080) ──▶ inventory-service (:8082)
Postman ──bearer──▶     │  └── own token, unchanged ─────────────────────────▲
                        ├── sign-in (profile entra): Microsoft Entra ID, code flow + PKCE, certificate instead of a secret
                        └── other paths: 404 (no route to inventory-service or the auth-server)
```
With the profile `entra` the gateway signs the user in (backend-for-frontend): tokens stay in its session, the
browser gets only a cookie. Without it, the gateway routes only.

In phase 5 order-service also keeps **region grants** (which regions a caller may see) in its database. They are
permissions keyed by the caller's name from the token, not users: no passwords, no profiles.

## Quick start

Prerequisites: JDK 21, `openssl`, and MySQL 8 on `localhost:3306` (Docker is fine). Each service has its own database;
the first-time setup is in each service's README.

```bash
# 0. once: the development CA and the services' certificates for mutual TLS (certs/dev/, git-ignored)
./certs/generate-dev-certs.sh

# 1. auth-server (http://localhost:9000): issues the tokens - start it first
cd auth-server
cp .env.example .env.local      # then edit AUTH_DB_PASSWORD (database setup: auth-server/README.md)
./start.sh

# 2. order-service (http://localhost:8080), in a second terminal - first time: see order-service/README.md for the database setup
cd order-service
cp .env.example .env.local      # then edit DB_USERNAME / DB_PASSWORD
./start.sh                      # runs the tests, then starts the app

# 3. inventory-service (https://localhost:8082, mutual TLS), in a third terminal - first time: see inventory-service/README.md
cd inventory-service
cp .env.example .env.local      # then edit INVENTORY_DB_PASSWORD
./start.sh                      # without it, creating an order answers 503 (reading orders still works)

# 4. gateway (http://localhost:8081), in a fourth terminal: the same API through the front door
cd gateway
./start.sh
```

Postman: import the files in [`order-service/postman/`](order-service/postman/) (the API, with a token per user; environment "order-service via gateway (local)" sends the same requests through the gateway on :8081), [`auth-server/postman/`](auth-server/postman/) (tokens, UserInfo, client credentials) and [`inventory-service/postman/`](inventory-service/postman/) (order-service's own token and what it may do; needs a client certificate in Postman's settings, see the inventory-service README). Demo users: `paige`, `penn`, `ada`, `noah`, password `password`.

## Repository layout

```
spring-security-order-platform/
├── README.md          this file: platform overview, phases, tags, roadmap
├── order-service/     orders API (Maven project, Postman collection, start.sh)
├── auth-server/       authorization server (Maven project)
├── gateway/           single entry point: Spring Cloud Gateway (WebFlux) in front of order-service (Maven project, phase 8)
├── inventory-service/ stock levels, called by order-service with its own token (Maven project, phase 7)
├── certs/             generate-dev-certs.sh: local CA + one certificate per workload for mutual TLS (output in certs/dev/, git-ignored)
├── orders-ui/         browser client (Angular SPA, side track); its own Terraform in orders-ui/infra/entra-spa
└── infra/
    └── entra/         Terraform: the Microsoft Entra ID setup for phase 4 (app registrations, roles, test users)
```

Two Terraform setups, each with its own state: `infra/entra` (backend team: the API, scopes, roles, users) and
`orders-ui/infra/entra-spa` (UI team: only the SPA's registration, which **reads** the API). A UI change can't touch
the API's roles or users.

## How to follow along

The project was built in small, tagged steps, so you can check out any point and see exactly what changed.

```bash
git checkout <tag>          # e.g. git checkout phase2-step5
git checkout main           # back to the latest version
```

**Folder layout:** up to `v0.2.0-phase2` (and `phase2-side-6b`) the repository held only order-service, directly in
the root, so run commands there (`./start.sh --skip-tests`). From `phase3-step0` on, order-service lives in `order-service/`
and the auth-server in `auth-server/`.

| Tag | What it adds | Try | Diff |
|---|---|---|---|
| `v0.1.0-phase1` | REST API: CRUD, status lifecycle, search slice, API versioning, Problem Details, sample data | Any endpoint, no credentials | — |
| `phase2-step1-3` | Spring Security starter; own stateless filter chain (HTTP Basic, CSRF off, public health); fixed user `dev` / `password` | No credentials → 401; `dev` → 200/201 | [step 1-3](https://github.com/debajdutta/spring-security-order-platform/compare/v0.1.0-phase1...phase2-step1-3) |
| `phase2-step4` | Users `paige`, `penn`, `ada`, `noah` (in memory) with roles; BCrypt password encoder. Roles not enforced yet | Any user can do everything | [step 4](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step1-3...phase2-step4) |
| `phase2-step5` | Role rules per endpoint (READER / WRITER / ADMIN), role hierarchy, deny by default | `paige` POST → 403; `noah` → 403 | [step 5](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step4...phase2-step5) |
| `phase2-step6` | Users and roles in the database (`app_users`), `UserDetailsService` backed by JPA, demo-user seeder | Disable a user in SQL → 401 | [step 6](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step5...phase2-step6) |
| `phase2-step7` | `createdBy` / `updatedBy` = authenticated user; 401/403 as Problem Details JSON | `penn` creates → `createdBy: penn` | [step 7](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step6...phase2-step7) |
| `phase2-step8` | Method security: writers change only the orders they created (`@PreAuthorize`) | `penn` PATCH someone else's order → 403 | [step 8](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step7...phase2-step8) |
| `phase2-step9` | Tests fixed and end-to-end security tests (36 tests) | `./mvnw test` | [step 9](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step8...phase2-step9) |
| `v0.2.0-phase2` | Phase 2 complete: Javadoc, README, Postman with Basic Auth | Postman **Security** folder | [polish](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step9...v0.2.0-phase2) |
| `phase2-side-6b` | Side track (not merged): BCrypt → Argon2id migration on next login | Log in, watch the hash change | [side track](https://github.com/debajdutta/spring-security-order-platform/compare/phase2-step6...phase2-side-6b) |
| `phase3-step0` | Restructure: services in their own folders (`order-service/`, `auth-server/` to come), platform README. Moves only, no code changes | `cd order-service && ./start.sh` | [restructure](https://github.com/debajdutta/spring-security-order-platform/compare/v0.2.0-phase2...phase3-step0) |
| `phase3-step1` | `auth-server` skeleton: Spring Authorization Server on :9000, discovery document, public keys (JWKS), `postman` client | <http://localhost:9000/.well-known/openid-configuration> | [step 3.1](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step0...phase3-step1) |
| `phase3-step2` | `order-batch` client: Client Credentials flow, first signed JWT | `curl` in [auth-server/README.md](auth-server/README.md); decode the token | [step 3.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step1...phase3-step2) |
| `phase3-step3` | Users move to the auth-server (in memory, BCrypt) with a login page; a signed-in user gets an authorization code for `postman` | Authorize URL in [auth-server/README.md](auth-server/README.md), sign in as `paige` | [step 3.3](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step2...phase3-step3) |
| `phase3-step4` | Postman gets a user token (Authorization Code + PKCE) and calls `/userinfo`; tests for the full code flow (wrong verifier, one-time code) | `auth-server/postman`: Get New Access Token, sign in as `paige` | [step 3.4](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step3...phase3-step4) |
| `phase3-step5` | The user's roles in the access token (`roles` claim) via an `OAuth2TokenCustomizer`; not in ID tokens or client tokens | New Postman token, decode at jwt.io: `"roles": ["READER"]` | [step 3.5](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step4...phase3-step5) |
| `phase3-step6` | order-service becomes an OAuth2 resource server: accepts auth-server tokens (signature, issuer, expiry), roles from the token, HTTP Basic and its own users removed; Postman with a token per user | Postman: token as `paige` → GET 200, POST 403; no token → 401 | [step 3.6](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step5...phase3-step6) |
| `phase3-step7` | Scopes **and** roles per endpoint (e.g. `POST` needs `orders.write` + WRITER); with the ownership rule, all three layers | Postman "as penn - read-only app": GET 200, POST 403 | [step 3.7](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step6...phase3-step7) |
| `phase3-step8` | Service-to-service: application roles for clients (`order-batch` → READER in its client-credentials token), so a backend job passes the same rules as users; no change in order-service | Postman "as order-batch": token without sign-in, GET 200, POST 403 | [step 3.8](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step7...phase3-step8) |
| `phase3-step9` | Audience: access tokens name the API they're for (`aud: ["order-service"]`, from the scopes) and the app that asked (`client_id`); order-service rejects tokens meant for other APIs | Decode a new token; or start order-service with `AUTH_AUDIENCE=payments-service` → 401 | [step 3.9](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step8...phase3-step9) |
| `phase3-step10` | Logging: access logs in both services (order-service: caller, client, rights, status, 401 reason; auth-server: each step of the sign-in and token flow, secrets never logged); auth-server security events (sign-ins, failures, issued tokens); `debug` profile in both with the framework loggers to raise | Run a few Postman requests and watch both consoles; `SPRING_PROFILES_ACTIVE=debug` for detail | [step 3.10](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step9...phase3-step10) |
| `v0.3.0-phase3` | Phase 3 complete: final READMEs and cleanup. **The version to check out to try phase 3** | Everything above, in one version | [wrap-up](https://github.com/debajdutta/spring-security-order-platform/compare/phase3-step10...v0.3.0-phase3) |
| `phase4-step1` | Entra ID as code: Terraform in `infra/entra` creates the API (scopes `Orders.Read`/`Orders.Write`, app roles, v2 tokens), the Postman and batch clients with consent, and test users; writes git-ignored local config | `terraform apply`, then check the Entra admin center ([infra/entra/README.md](infra/entra/README.md)) | [step 4.1](https://github.com/debajdutta/spring-security-order-platform/compare/v0.3.0-phase3...phase4-step1) |
| `phase4-step2` | First Entra tokens: Postman collection for Entra (user via Authorization Code + PKCE, batch job via Client Credentials); token comparison auth-server vs Entra; an Entra token still gets 401 from order-service (with the reason in the access log) | Get a token as `ssop.paige`, decode it, call order-service | [step 4.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase4-step1...phase4-step2) |
| `phase4-step3` | order-service profile `entra`: trusts Entra's issuer and audience; maps Entra's names to ours (`Orders.Reader` → `READER`, `scp` `Orders.Read` → `orders.read`, allow-list); the user is `oid`; access rules unchanged. Application tokens (no `scp`) still get 403 | `SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests`, then the Entra Postman collection folder by folder | [step 4.3](https://github.com/debajdutta/spring-security-order-platform/compare/phase4-step2...phase4-step3) |
| `phase4-step4` | Application tokens through Entra: the API requests the optional claim `idtyp` (Terraform); for a token with `idtyp=app` the application permission `Orders.Reader` also grants `orders.read`, so order-batch can read but not write, as with the auth-server; no marker → 403 | `terraform apply` in `infra/entra`, then the Entra collection's order-batch folder with a new token | [step 4.4](https://github.com/debajdutta/spring-security-order-platform/compare/phase4-step3...phase4-step4) |
| `phase4-step5` | Two trusted token issuers at once: one Spring profile per issuer (`auth-server`, the default, and `entra`); the issuer is chosen from the token's `iss` among the configured ones (unknown → 401 `Invalid issuer`, never contacted); each issuer has its own keys, audience and claim mapping (`app.security.issuers.<name>.*`); IDs namespaced per issuer (`entra:<oid>`); access log shows `issuer=` | `SPRING_PROFILES_ACTIVE=auth-server,entra ./start.sh --skip-tests`, then both Postman collections against one service | [step 4.5](https://github.com/debajdutta/spring-security-order-platform/compare/phase4-step4...phase4-step5) |
| `v0.4.0-phase4` | Phase 4 complete: final READMEs and cleanup. **The version to check out to try phase 4** | Everything above, in one version | [wrap-up](https://github.com/debajdutta/spring-security-order-platform/compare/phase4-step5...v0.4.0-phase4) |
| `phase5-step1` | Data model for data-level access: every order has a `region` (required on create, immutable); region grants per caller in order-service's table `region_grant` (seeded for paige, penn, order-batch); `GET /api/v1/me` shows identity, roles and regions. Nothing enforced yet | `GET /api/v1/me` as paige → `regions: ["US"]`; create without `region` → 400 | [step 5.1](https://github.com/debajdutta/spring-security-order-platform/compare/v0.4.0-phase4...phase5-step1) |
| `phase5-step2` | Admin API for region grants (`/api/v1/admin/region-grants`, ADMIN + `orders.write`, `@PreAuthorize` again in the service): view, replace, remove; a change counts on the caller's next request; audit line per change; Terraform puts the Entra users' identities into the generated Postman environment so an admin can grant them regions | Postman *Admin – region grants (as ada)*, then paige's *Who am I* with the same token | [step 5.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step1...phase5-step2) |
| `phase5-step3` | Lists and search show only the caller's regions: a condition in the query (Spring Data JPA `Specification`, and in the search's JPQL), so paging and totals count only visible orders; no grants → empty list. Demonstrations of `@PostFilter` (`GET /orders/recent`) and `@PreFilter` (`POST /orders/bulk-confirm`) with their limits; README: which method-security annotation when | paige's list: only US orders (Postman checks each); `/recent` and `bulk-confirm` in Postman | [step 5.3](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step2...phase5-step3) |
| `phase5-step4` | Single orders (OWASP API1, BOLA): outside your regions → 404, like a missing id (`@PostAuthorize` on reads, `@PreAuthorize` on changes, `@HandleAuthorizationDenied` decides 404 vs 403); ownership 403 inside; creating outside your regions → 403; WARN log per out-of-scope attempt | penn: the US order → 404 (GET and PATCH), creating in US → 403 | [step 5.4](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step3...phase5-step4) |
| `phase5-step5` | Field-level access (OWASP API3): the customer's name masked for Readers in every response (DTO mapping through `MaskingPolicy`, role hierarchy aware); Readers may not filter or sort by it (403, WARN); personal data never in logs at any level; employees' identities stay visible | paige: `"customerName": "J*** D***"`, search by customer → 403; penn: full name | [step 5.5](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step4...phase5-step5) |
| `phase5-step6` | The access matrix: one table-driven test (`AccessMatrixIntegrationTest`, 53 cases) for every caller kind (Reader, Writer, Entra Writer, Admin, application, no role) × operation × own / other region; the same matrix as a table in the order-service README | `./mvnw test -Dtest=AccessMatrixIntegrationTest` → 53 tests pass | [step 5.6](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step5...phase5-step6) |
| `v0.5.0-phase5` | Phase 5 complete: final READMEs and comments. **The version to check out to try phase 5** | Everything above, in one version | [wrap-up](https://github.com/debajdutta/spring-security-order-platform/compare/phase5-step6...v0.5.0-phase5) |
| `phase6-step1` | auth-server users in its own database `auth_db` (MySQL; H2 in tests): Spring Security's standard `users` / `authorities` tables (`schema.sql`), `JdbcUserDetailsManager`, demo users created only when missing; `auth-server/start.sh` + `.env.local` | In `auth_db`: disable noah → his sign-in fails; change paige's role → her next token carries it | [step 6.1](https://github.com/debajdutta/spring-security-order-platform/compare/v0.5.0-phase5...phase6-step1) |
| `phase6-step2` | auth-server clients and authorizations in `auth_db` (Spring Security's standard `oauth2_*` tables, `JdbcRegisteredClientRepository` / `JdbcOAuth2AuthorizationService`), demo clients created only when missing; signing key from a PKCS12 keystore (`auth-server/scripts/create-signing-key.sh`, git-ignored) with an RFC 7638 thumbprint `kid` | Get a token, restart the auth-server: same `kid` at `/oauth2/jwks`, and the token still gets 200 from order-service | [step 6.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase6-step1...phase6-step2) |
| `v0.6.0-phase6` | Phase 6 complete: users, clients, authorizations and the signing key survive an auth-server restart. **The version to check out to try phase 6** | Everything above, in one version | [all of phase 6](https://github.com/debajdutta/spring-security-order-platform/compare/v0.5.0-phase5...v0.6.0-phase6) |
| `phase7-step1` | Service-to-service with Client Credentials: new `inventory-service` (:8082, resource server: `aud` must be `inventory-service`, `GET /stock` needs `inventory.read`, `PUT /stock` needs `inventory.write` + ADMIN); auth-server client `order-service` (`inventory.read` only); order-service checks stock before creating an order with its own cached token (`OAuth2ClientHttpRequestInterceptor`, `AuthorizedClientServiceOAuth2AuthorizedClientManager`, timeouts): 409 out of stock, 503 + Retry-After when inventory or the auth-server is down, no order without a check | Create an order (201), order a sold-out product (409), stop inventory-service (503); Postman: order-service's token → 200 / `PUT` 403, an orders token → 401 | [step 7.1](https://github.com/debajdutta/spring-security-order-platform/compare/v0.6.0-phase6...phase7-step1) |
| `phase7-step2` | Mutual TLS between order-service and inventory-service: a local development CA and one certificate per workload (`certs/generate-dev-certs.sh`, keys git-ignored); inventory-service on HTTPS with `server.ssl.client-auth=need` (PEM SSL bundle, reloaded on update) and a workload allow-list from the certificate's CN (403 otherwise, `workload=` in the access log); order-service presents its certificate and trusts only the platform CA (503 + WARN when TLS fails); tests over real HTTPS with really signed tokens, certificates created in memory | Order as Penn (201), inventory log `workload=order-service client=order-service`; curl without a certificate → handshake refused; Postman with the `postman` certificate → 200 | [step 7.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase7-step1...phase7-step2) |
| `v0.7.0-phase7` | Phase 7 complete: order-service calls inventory-service as itself (Client Credentials, audience, least privilege, cached token, fail closed with 409/503) over mutual TLS (dev CA, workload allow-list); comments without step references, log review (stock-check log lines tested, root cause and TLS reason logged). **The version to check out to try phase 7** | Everything above, in one version | [all of phase 7](https://github.com/debajdutta/spring-security-order-platform/compare/v0.6.0-phase6...v0.7.0-phase7) |
| `phase8-step1` | Gateway skeleton: new `gateway` (Spring Cloud Gateway 5.1, WebFlux, :8081) routing `/api/**` to order-service unchanged (token passed through, order-service still validates); other paths 404 Problem Details; connect 2 s / response 10 s timeouts → 503 (+ `Retry-After`) / 504 Problem Details with fixed texts; generated `X-Request-Id` (client value replaced); client `X-Forwarded-*` / `Forwarded` removed (no trusted proxies); only health exposed, `/actuator/gateway` off; access log; Postman environment for :8081 | The order-service collection through :8081 gives the same answers plus `X-Request-Id`; order-service stopped → 503 without host or port | [step 8.1](https://github.com/debajdutta/spring-security-order-platform/compare/v0.7.0-phase7...phase8-step1) |
| `phase8-step2` | Sign-in at the gateway (BFF, profile `entra`; without it the gateway only routes): Entra confidential client `ssop-gateway` (Terraform) with a **certificate** credential, no secret: `private_key_jwt` client assertion (RFC 7523) signed with the RSA `gateway` key from `certs/generate-dev-certs.sh` (header `x5t` + `x5t#S256`) for the code exchange and refresh; PKCE also for this confidential client; tokens in the server session (`WebSessionServerOAuth2AuthorizedClientRepository`), new session ID after sign-in, UserInfo off; `SessionTokenRelay` adds the session's token only when the request has no `Authorization` header (a client's own bearer token goes on unchanged); CSRF for state-changing session requests only; failed sign-in or refresh → 401 Problem Details; `user=` in the gateway's access log; order-service logs `request=<X-Request-Id>` | Browser sign-in at :8081 → `/api/v1/me` with only a cookie, no token in the browser; Postman bearer calls unchanged through :8081; POST with only the cookie → 403 | [step 8.2](https://github.com/debajdutta/spring-security-order-platform/compare/phase8-step1...phase8-step2) |
| `phase8-step3` | BFF hardening: `POST /logout` (CSRF-protected) invalidates the whole session (tokens included: Spring's reactive default only clears the security context) and redirects to Entra's end-session endpoint (OIDC RP-Initiated Logout, `id_token_hint`, post-logout page `/signed-out`, registered in Terraform); CSRF token as cookie `XSRF-TOKEN` (readable, SameSite Strict) + header `X-XSRF-TOKEN`, plain token (never in a body, so no BREACH masking needed); `SESSION` HttpOnly + SameSite Lax, Secure via `COOKIE_SECURE`; idle timeout 30 min, absolute 8 h (`SessionLifetimeFilter`); no redirect for API calls; no CORS, tested | Logout → Entra's sign-out → "Signed out"; next sign-in asks for the password; old cookie worthless; wrong or missing CSRF header → 403 | [step 8.3](https://github.com/debajdutta/spring-security-order-platform/compare/phase8-step2...phase8-step3) |
| `side-angular-spa` | Side track (merged): `orders-ui`, an Angular 21 browser client. Sign in with Entra (MSAL, PKCE, redirect bridge), guard + token only to `/api/v1/*`, same rules seen by users (Penn / Paige / Noah), security review, 116 tests. order-service unchanged | [orders-ui/README.md](orders-ui/README.md) quick start | [side track](https://github.com/debajdutta/spring-security-order-platform/compare/v0.5.0-phase5...side-angular-spa) |

Notes for older tags:
- **READMEs inside step tags describe the plan at that time.** The phase plan changed after phase 1 (Entra ID moved from phase 2 to phase 4), so some older READMEs mention it; this README is the up-to-date guide.
- **Tests:** from `phase2-step1-3` until `phase2-step9` the existing tests send no credentials and fail with 401; start those steps with `./start.sh --skip-tests`. All tests pass from `phase2-step9` on.
- **Database between steps:** users are in memory up to step 5 and in MySQL from step 6. After trying `phase2-side-6b`, delete the users (`DELETE FROM app_user_roles; DELETE FROM app_users;`) before going back, since other steps can't read `{argon2}` hashes; they're recreated on the next start.
- **Old user tables (only if you started at phase 2):** from `phase3-step6` on, order-service stores no users (they live in the auth-server, or in Entra ID), and nothing creates or reads `app_users` and `app_user_roles`. A fresh database for phase 3, 4 or 5 never has them. A database used with an earlier step still does; drop them with `DROP TABLE app_user_roles; DROP TABLE app_users;`.

## Roadmap

- [x] **Phase 1:** REST API, search, versioning, error handling, tests, Postman collection
- [x] **Phase 2: Spring Security fundamentals:** HTTP Basic, users and roles in the database (BCrypt), per-endpoint authorization with a role hierarchy, method security and an ownership rule, 401/403 as Problem Details
  - [x] *Side track 6b (optional, done on branch `assignment/6b-argon2`, tag `phase2-side-6b`, **not merged**):* migrate password hashing from BCrypt to Argon2id without password resets: Argon2id becomes the default for new hashes, existing `{bcrypt}` hashes keep working and are re-hashed on each user's next successful login
- [x] **Phase 3: Own token issuer:** an `auth-server` (Spring Authorization Server) issues JWTs; order-service is an OAuth2 resource server
  - Clients for a user (Authorization Code + PKCE, Postman) and for a backend job (Client Credentials, application roles)
  - Roles in the token; every order endpoint needs the app's scope **and** the user's role; ownership rule unchanged
  - Audience-restricted tokens (`aud` = the API) and `client_id`
  - Access logs and security events in both services, safe against log injection
  - order-service stores no users any more (from `phase3-step6`; the phase 2 tables `app_users`, `app_user_roles` are unused)
- [x] **Phase 4: Microsoft Entra ID:** the resource server trusts Entra as well; users, roles and consent are managed in Entra
  - [x] Step 4.1: Entra setup as code (Terraform, `infra/entra`)
  - [x] Step 4.2: first Entra tokens in Postman; comparison with the auth-server's tokens
  - [x] Step 4.3: order-service `entra` profile: claims mapping, `oid` as the user, all four users through Entra
  - [x] Step 4.4: service-to-service with an application permission (application tokens have no `scp`; `idtyp=app`)
  - [x] Step 4.5: two trusted token issuers at once (allow-list, per-issuer settings, IDs namespaced per issuer)
  - [x] Wrap-up: final READMEs, merged to `main` as `v0.4.0-phase4`
- [x] **Phase 5: Data-level access**: which records and fields a caller may see (OWASP API1/API3), with Spring Security; region grants in order-service's database, roles from the token
  - [x] Step 5.1: data model: order `region`, region grants, `GET /api/v1/me`
  - [x] Step 5.2: admin API for region grants (changes count on the next request, audit log)
  - [x] Step 5.3: lists and search filtered in the query (Specification); `@PreFilter` / `@PostFilter` demonstrations
  - [x] Step 5.4: out-of-scope single orders → 404 (`@PostAuthorize`, `@HandleAuthorizationDenied`), create outside → 403
  - [x] Step 5.5: field-level access: customer name masked for Readers (DTOs), no filtering/sorting on it
  - [x] Step 5.6: the access matrix: one table-driven test, every caller kind × operation × own / other region
  - [x] Wrap-up: final READMEs, merged to `main` as `v0.5.0-phase5`
- [x] *Side track (done, branch `assignment/angular-spa`, tag `side-angular-spa`, **merged**): browser client:* an Angular single-page app (`orders-ui/`) that signs in with Microsoft Entra (Authorization Code + PKCE) and calls order-service under the same rules (scopes, roles, regions, masking); order-service unchanged. See [orders-ui/README.md](orders-ui/README.md)
- [ ] *Side track (planned): business rules:* where different kinds of rules belong (domain, decision tables / rule engine, policy engine), with an explainable decision layer
- [x] **Phase 6: auth-server persistence**: the auth-server keeps its state across restarts
  - [x] Step 6.1: users in the auth-server's own database (`auth_db`, Spring Security's standard tables)
  - [x] Step 6.2: clients and authorizations in the database; a signing key loaded from a keystore
  - [x] Wrap-up: merged to `main` as `v0.6.0-phase6`
- [x] **Phase 7: service-to-service (east-west)**
  - [x] Step 7.1: a second service (`inventory-service`); order-service calls it with its own token (Client Credentials, least privilege, safe failure)
  - [x] Step 7.2: mTLS between the services (a local CA, one certificate per service)
  - [x] Wrap-up: merged to `main` as `v0.7.0-phase7`
- [ ] *Side track (planned, after phase 8): no more client secrets:* order-service still gets its token with a
  **client secret**, a shared password: it sits in configuration on the client side, can leak through config files,
  environment dumps, logs or a repository, and anyone who has it can ask for order-service's tokens from anywhere.
  Tokens are still **bearer tokens**: whoever holds one can use it, from any of our workloads. Both are common findings
  in bank security reviews, and both are closed with the certificate order-service already has (step 7.2):
  - *Client authentication with a private key* (`private_key_jwt`, RFC 7523): order-service signs a short-lived JWT
    with its private key instead of sending a secret; the auth-server keeps only the public certificate, so there is
    nothing on the server worth stealing and nothing to leak on the client but a key that never leaves it. The same
    mechanism as certificate credentials in Microsoft Entra.
  - *Client authentication with the TLS certificate* (`tls_client_auth`, RFC 8705) and **certificate-bound tokens**
    (`cnf.x5t#S256`): the token only works over a connection made with the certificate it was issued for, so a stolen
    token is useless without the private key (sender-constrained tokens, required by the FAPI 2.0 security profile).
    Compared with DPoP (RFC 9449), the other way to bind tokens.
- [ ] **Phase 8: the front door (north-south)** *(in progress)*: Spring Cloud Gateway (WebFlux) as a backend-for-frontend
  - [x] Step 8.1: gateway routes, timeouts, safe errors, request id, access log
  - [x] Step 8.2: sign-in at the gateway (tokens stay on the server, the browser gets a cookie), certificate credential at Entra
  - [x] Step 8.3: BFF hardening: logout (Entra too), CSRF cookie, cookie attributes, session timeouts, no CORS
  - [ ] optional: Redis sessions and rate limiting
  - [ ] orders-ui switched to the gateway (MSAL removed: no token in the browser)
  - [ ] mTLS gateway → order-service (nothing can call order-service around the gateway)
- [ ] **Phase 9: OpenAPI and containers**: generated API documentation (secured), a Dockerfile per service and docker-compose for the whole platform
- Later, not planned in detail yet: database migrations with Flyway (replace `ddl-auto=update`), a CI pipeline, token exchange (on behalf of the user), securing messaging with Kafka
