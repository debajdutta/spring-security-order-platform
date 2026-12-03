# spring-security-order-platform

A learning and portfolio project that shows **Spring Security step by step** on a small order platform:
from HTTP Basic and database users, to an own OAuth2 / OpenID Connect token issuer, to Microsoft Entra ID.
Every step is a git tag, so you can check out any point and see exactly what changed.

**Stack:** Java 21 · Spring Boot 4.2 (Spring Framework 7) · Spring Security 7 · Spring Authorization Server · Spring Data JPA / Hibernate · MySQL 8 · Maven

> **Phase 3 in progress (this branch):** [`auth-server`](auth-server/) issues JWTs, and order-service is now an
> OAuth2 resource server that accepts them (no more HTTP Basic) and checks the app's scopes and the user's roles.
> Backend jobs call it with Client Credentials and application roles, and tokens are audience-restricted (`aud`).

## Services

| Service | Port | What it does | README |
|---|---|---|---|
| **order-service** | 8080 | Orders REST API: CRUD, status lifecycle, search, versioning; role and ownership rules | [order-service/README.md](order-service/README.md) |
| **auth-server** | 9000 | OAuth2 / OIDC authorization server (Spring Authorization Server): sign-in, JWT access tokens, public keys | [auth-server/README.md](auth-server/README.md) |

Each service is an independent Spring Boot application with its own Maven build (`pom.xml`, `mvnw`).

## Architecture

Phase 2 (tags up to `v0.2.0-phase2`): order-service checked passwords itself:

```
client ──HTTP Basic──▶ order-service ──▶ MySQL (orders, users)
```

Phase 3 (now): the auth-server owns users and passwords; order-service only validates tokens:

```
client ──1. sign in, get JWT──▶ auth-server (:9000)
   │                                │ publishes public keys (/oauth2/jwks)
   └──2. Bearer JWT──▶ order-service (:8080) ──verifies signature, issuer, expiry, audience; checks scopes + roles──▶ MySQL (orders)
```

In phase 4 Microsoft Entra ID takes the auth-server's place (or sits next to it); order-service only changes configuration.

## Quick start

Prerequisites: JDK 21, and for order-service MySQL 8 on `localhost:3306` (Docker is fine).

```bash
# 1. auth-server (http://localhost:9000): issues the tokens - start it first
cd auth-server
./mvnw spring-boot:run

# 2. order-service (http://localhost:8080), in a second terminal - first time: see order-service/README.md for the database setup
cd order-service
cp .env.example .env.local      # then edit DB_USERNAME / DB_PASSWORD
./start.sh                      # runs the tests, then starts the app
```

Postman: import the files in [`order-service/postman/`](order-service/postman/) (the API, with a token per user) and [`auth-server/postman/`](auth-server/postman/) (tokens, UserInfo, client credentials). Demo users: `paige`, `penn`, `ada`, `noah`, password `password`.

## Repository layout

```
spring-security-order-platform/
├── README.md          this file: platform overview, phases, tags, roadmap
├── order-service/     orders API (Maven project, Postman collection, start.sh)
└── auth-server/       authorization server (Maven project)
```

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

Notes for older tags:
- **READMEs inside step tags describe the plan at that time.** The phase plan changed after phase 1 (Entra ID moved from phase 2 to phase 4), so some older READMEs mention it; this README is the up-to-date guide.
- **Tests:** from `phase2-step1-3` until `phase2-step9` the existing tests send no credentials and fail with 401; start those steps with `./start.sh --skip-tests`. All tests pass from `phase2-step9` on.
- **Database between steps:** users are in memory up to step 5 and in MySQL from step 6. After trying `phase2-side-6b`, delete the users (`DELETE FROM app_user_roles; DELETE FROM app_users;`) before going back, since other steps can't read `{argon2}` hashes; they're recreated on the next start.

## Roadmap

- [x] **Phase 1:** REST API, search, versioning, error handling, tests, Postman collection
- [x] **Phase 2: Spring Security fundamentals:** HTTP Basic, users and roles in the database (BCrypt), per-endpoint authorization with a role hierarchy, method security and an ownership rule, 401/403 as Problem Details
  - [x] *Side track 6b (optional, done on branch `assignment/6b-argon2`, tag `phase2-side-6b`, **not merged**):* migrate password hashing from BCrypt to Argon2id without password resets: Argon2id becomes the default for new hashes, existing `{bcrypt}` hashes keep working and are re-hashed on each user's next successful login
- [ ] **Phase 3: Own token issuer** *(in progress)*: an `auth-server` built on Spring Authorization Server issues JWTs for the same users; order-service becomes an OAuth2 resource server
  - [x] Repository split into `order-service/` and `auth-server/`
  - [x] Step 3.1: auth-server skeleton (discovery document, public keys, `postman` client)
  - [x] Step 3.2: Client Credentials client `order-batch`, first signed JWT
  - [x] Step 3.3: users and sign-in page on the auth-server (in memory)
  - [x] Step 3.4: Postman token for a user (Authorization Code + PKCE), `/userinfo`
  - [x] Step 3.5: roles in the access token
  - [x] Step 3.6: order-service as OAuth2 resource server (tokens instead of HTTP Basic)
  - [x] Step 3.7: scopes + roles together (the app's grant AND the user's role)
  - [x] Step 3.8: service-to-service call (client credentials + application roles)
  - [x] Step 3.9: audience (`aud`) check: tokens name the API they're for; order-service accepts only its own
  - [x] Step 3.10: logging in both services (access log, security events, debug profile)
  - [ ] Wrap-up: Javadoc pass, cleanup, READMEs → merge to `main`, tag `v0.3.0-phase3`
  - [ ] Users, clients and authorizations in a database; persistent signing key
- [ ] **Phase 4: Microsoft Entra ID:** the resource server trusts Entra instead (or as well); users, roles and consent are managed in Entra
- [ ] *Side track (planned): business rules and data-level access rules:* where different kinds of rules belong (domain, decision tables / rule engine, policy engine), with an explainable decision layer and list filtering by region/team; after phase 3
- [ ] Database migrations with Flyway (replace `ddl-auto=update`)
- [ ] OpenAPI documentation
- [ ] Containers (docker-compose for both services and MySQL) and a CI pipeline
