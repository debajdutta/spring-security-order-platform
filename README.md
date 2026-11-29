# order-service

A Spring Boot REST API for managing orders, built as a learning and portfolio project.
It is built in phases: **phase 1** delivered the API; **phase 2 (this version)** secures it with
Spring Security (HTTP Basic, users and roles in the database, method-level ownership rules).
Later phases move to tokens: an own authorization server, then Microsoft Entra ID.

**Stack:** Java 21 · Spring Boot 4.2 (Spring Framework 7) · Spring Security 7 · Spring Data JPA / Hibernate · MySQL 8 · H2 (tests) · Lombok · Maven

## Features

- **Secured with Spring Security:** HTTP Basic, users and roles stored in the database (BCrypt hashes), per-endpoint role rules with a role hierarchy, and a method-level **ownership rule** (writers change only their own orders)
- CRUD API for orders with a **status lifecycle** enforced in the domain (`CREATED → CONFIRMED → SHIPPED → DELIVERED`, or `→ CANCELLED`)
- **Search endpoint** with its own API vocabulary, explicit request/response mapping and a hand-written JPQL query
- **API versioning** in the URL (`/api/v1/...`) using Spring Framework 7's built-in support
- **Consistent errors** as RFC 9457 Problem Details (400 validation, 404, 409 business rules and concurrent edits)
- **Optimistic locking** (`@Version`) so concurrent updates can't silently overwrite each other
- **Actuator** endpoints for health (including DB), info, metrics and mappings
- **100 sample orders** generated on startup for realistic testing
- **36 integration tests** against an in-memory database (business rules, search, and the full access policy with real users and HTTP Basic), plus a Postman collection

## Quick start

Prerequisites: JDK 21, and MySQL 8 reachable on `localhost:3306` (Docker is fine).

```bash
# 1. Create the database (once). Run in your MySQL container/client as root:
#    CREATE DATABASE IF NOT EXISTS orders_db;
#    Optional but recommended - a dedicated app user instead of root:
#    CREATE USER 'orders_app'@'%' IDENTIFIED BY '<password>';
#    GRANT ALL PRIVILEGES ON orders_db.* TO 'orders_app'@'%';

# 2. Configure credentials (git-ignored file)
cp .env.example .env.local      # then edit DB_USERNAME / DB_PASSWORD

# 3. Run tests, then start the app on http://localhost:8080
./start.sh                      # or: ./start.sh --skip-tests
```

Tables are created automatically, the orders table is topped up to 100 sample orders, and four demo users are created
on first start (see [Security](#security)). Every API call needs HTTP Basic credentials, e.g. `ada` / `password`.

Check it is up: <http://localhost:8080/actuator/health> should report `"status":"UP"` with the database `UP`.

**Postman:** import both files in [`postman/`](postman/), select the **order-service local** environment and run the collection.
Requests use Basic Auth with the environment's `username` / `password` (default `ada`, the admin); the **Security** folder
shows each user's allowed and forbidden calls.

## Security

Spring Security protects every endpoint. The API is **stateless**: no session, the client sends HTTP Basic
credentials on every request (CSRF protection is therefore off).

**Demo users** (created on startup if missing; password `password`, or `APP_USER_PASSWORD`):

| User | Role | Can |
|---|---|---|
| `paige` | READER | list, get, search |
| `penn` | WRITER | + create; replace / change status of **orders he created** |
| `ada` | ADMIN | everything: change any order, delete, actuator details |
| `noah` | *(none)* | nothing (403) |

**Access rules** (`security/SecurityConfig`, first match wins; role hierarchy ADMIN ⊃ WRITER ⊃ READER):

| Request | Required |
|---|---|
| `/actuator/health` | public |
| other `/actuator/**` | ADMIN |
| `GET /api/v1/orders/**` (list, get, search) | READER |
| `POST /api/v1/orders` | WRITER |
| `PUT`, `PATCH /api/v1/orders/**` | WRITER, **and** the user created the order (or is ADMIN) |
| `DELETE /api/v1/orders/**` | ADMIN |
| anything else | denied |

The ownership rule is method-level: `@PreAuthorize("hasRole('ADMIN') or @orderAccess.isCreator(#id, authentication)")`
on `OrderService`, because it needs the order's data.

**Responses:** no or wrong credentials, or a disabled account → **401** (with `WWW-Authenticate: Basic`); a known user
without permission → **403**. Both use the same Problem Details JSON as other errors. `createdBy` / `updatedBy`
record the authenticated username.

Users live in tables `app_users` / `app_user_roles`; changing a role or `enabled` in the database takes effect on the next request.

## API

Base path: `/api/v1`. Request and response bodies are JSON.

| Method | Path | Purpose | Success | Errors |
|---|---|---|---|---|
| GET | `/orders?status=&page=&size=&sort=` | List orders (paged, optional status filter) | 200 | 400 |
| GET | `/orders/{id}` | Get one order | 200 | 404 |
| POST | `/orders` | Create an order | 201 + `Location` | 400 |
| PUT | `/orders/{id}` | Replace editable fields (only while `CREATED`) | 200 | 400, 404, 409 |
| PATCH | `/orders/{id}/status` | Change status (`{"status":"CONFIRMED"}`) | 200 | 400, 404, 409 |
| DELETE | `/orders/{id}` | Delete an order | 204 | 404 |
| GET | `/orders/search?...` | Search with filters, sorting and paging (below) | 200 | 400 |

Create request example:

```json
{ "customerName": "Jane Doe", "product": "27-inch Monitor", "quantity": 2, "unitPrice": 249.99 }
```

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
├── security/         SecurityConfig (rules), Roles, OrderAccess (ownership), actor, 401/403 handlers
│   └── user/         AppUser entity, repository, DatabaseUserDetailsService, DemoUserSeeder
└── config/           API versioning, sample data
```

Key decisions:

- **DTOs, not entities, over HTTP.** Records with Bean Validation for requests and responses; the JPA entity never leaves the service layer.
- **CRUD is layered; search is a vertical slice.** `order/search` holds everything the search feature needs: controller, request and response types, mappers, API vocabulary and its own `EntityManager` query. Only the controller and request/response types are public; the rest is package-private, so the compiler enforces the boundary. It shares only the `Order` entity with the rest of the app.
- **Explicit mapping in search.** `request (API terms) → criteria (domain terms) → JPQL → entities → response (API terms)`. Every filter value is a bound parameter, and sorting only uses whitelisted expressions, so user input never reaches the SQL text.
- **Rules live in the domain.** Allowed status transitions are defined on `OrderStatus`; only `CREATED` orders can be edited.
- **Security added without touching business code.** `createdBy`/`updatedBy` come from the `CurrentActorProvider` interface; its implementation reads the authenticated user from Spring Security's `SecurityContext`.
- **Two levels of authorization.** URL rules in `SecurityConfig` are the coarse gate (role per endpoint, deny by default); `@PreAuthorize` on service methods handles rules that need data (ownership). The user model (`AppUser`) is separate from Spring Security's `UserDetails`; `DatabaseUserDetailsService` converts between them.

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
| `APP_USER_PASSWORD` | `password` (set by `start.sh`) | Password given to the demo users when first created |

Sample data is deterministic and existing rows are never changed. To regenerate: `TRUNCATE TABLE orders;` and restart.

## Testing

```bash
./mvnw test
```

Tests use an in-memory H2 database in MySQL mode, so no database server is needed.
They cover CRUD, validation, status rules, paging, versioning, actuator health and every search filter and error case.
`OrderSecurityIntegrationTest` covers the access policy end to end with real users, BCrypt hashes and HTTP Basic:
401 cases, role rules and hierarchy, deny-by-default, and the ownership rule. Business tests run as a mock admin.

## How to follow along

The project was built in small, tagged steps, so you can check out any point and see exactly what changed.

```bash
git checkout <tag>          # e.g. git checkout phase2-step5
./start.sh --skip-tests     # intermediate steps: see the note on tests below
git checkout main           # back to the latest version
```

| Tag | What it adds | Try | Diff |
|---|---|---|---|
| `v0.1.0-phase1` | REST API: CRUD, status lifecycle, search slice, API versioning, Problem Details, sample data | Any endpoint, no credentials | — |
| `phase2-step1-3` | Spring Security starter; own stateless filter chain (HTTP Basic, CSRF off, public health); fixed user `dev` / `password` | No credentials → 401; `dev` → 200/201 | [step 1-3](https://github.com/debajdutta/spring-boot-order-service/compare/v0.1.0-phase1...phase2-step1-3) |
| `phase2-step4` | Users `paige`, `penn`, `ada`, `noah` (in memory) with roles; BCrypt password encoder. Roles not enforced yet | Any user can do everything | [step 4](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step1-3...phase2-step4) |
| `phase2-step5` | Role rules per endpoint (READER / WRITER / ADMIN), role hierarchy, deny by default | `paige` POST → 403; `noah` → 403 | [step 5](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step4...phase2-step5) |
| `phase2-step6` | Users and roles in the database (`app_users`), `UserDetailsService` backed by JPA, demo-user seeder | Disable a user in SQL → 401 | [step 6](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step5...phase2-step6) |
| `phase2-step7` | `createdBy` / `updatedBy` = authenticated user; 401/403 as Problem Details JSON | `penn` creates → `createdBy: penn` | [step 7](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step6...phase2-step7) |
| `phase2-step8` | Method security: writers change only the orders they created (`@PreAuthorize`) | `penn` PATCH someone else's order → 403 | [step 8](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step7...phase2-step8) |
| `phase2-step9` | Tests fixed and end-to-end security tests (36 tests) | `./mvnw test` | [step 9](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step8...phase2-step9) |
| `v0.2.0-phase2` | Phase 2 complete: Javadoc, this README, Postman with Basic Auth | Postman **Security** folder | [polish](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step9...v0.2.0-phase2) |
| `phase2-side-6b` | Side track (not merged): BCrypt → Argon2id migration on next login | Log in, watch the hash change | [side track](https://github.com/debajdutta/spring-boot-order-service/compare/phase2-step6...phase2-side-6b) |

Notes for older tags:
- **READMEs inside step tags describe the plan at that time.** The phase plan changed after phase 1 (Entra ID moved from phase 2 to phase 4), so some older READMEs mention it; this README is the up-to-date guide.
- **Tests:** from `phase2-step1-3` until `phase2-step9` the existing tests send no credentials and fail with 401; start those steps with `./start.sh --skip-tests`. All tests pass from `phase2-step9` on.
- **Database between steps:** users are in memory up to step 5 and in MySQL from step 6. After trying `phase2-side-6b`, delete the users (`DELETE FROM app_user_roles; DELETE FROM app_users;`) before going back, since other steps can't read `{argon2}` hashes; they're recreated on the next start.

## Roadmap

- [x] **Phase 1:** REST API, search, versioning, error handling, tests, Postman collection
- [x] **Phase 2: Spring Security fundamentals:** HTTP Basic, users and roles in the database (BCrypt), per-endpoint authorization with a role hierarchy, method security and an ownership rule, 401/403 as Problem Details
  - [x] *Side track 6b (optional, done on branch `assignment/6b-argon2`, tag `phase2-side-6b`, **not merged**):* migrate password hashing from BCrypt to Argon2id without password resets: Argon2id becomes the default for new hashes, existing `{bcrypt}` hashes keep working and are re-hashed on each user's next successful login
- [ ] **Phase 3: Own token issuer:** an `auth-server` built on Spring Authorization Server issues JWTs for the same users; order-service becomes an OAuth2 resource server
- [ ] **Phase 4: Microsoft Entra ID:** the resource server trusts Entra instead; users, roles and consent are managed in Entra
- [ ] *Side track (planned): business rules and data-level access rules:* where different kinds of rules belong (domain, decision tables / rule engine, policy engine), with an explainable decision layer and list filtering by region/team; after phase 3
- [ ] Database migrations with Flyway (replace `ddl-auto=update`)
- [ ] OpenAPI documentation
- [ ] Container image and CI pipeline
