# auth-server

Our own **OAuth2 / OpenID Connect authorization server**, built with Spring Authorization Server
(part of Spring Security 7). Users sign in here and receive signed **JWT access tokens**; order-service
validates those tokens instead of checking passwords itself. A separate service with its own build,
port (**9000**) and its own database (`auth_db`, for its users).

Part of [**spring-security-order-platform**](../README.md) (built in phase 3). See the root README for the overview and roadmap.

## Run

Prerequisites: JDK 21 and MySQL 8 on `localhost:3306` (the same server as order-service is fine; the database is
separate). Tests use in-memory H2 and need no MySQL.

**First time: the auth-server's own database.** In MySQL, as an administrator (choose your own password):
```sql
CREATE DATABASE auth_db;
CREATE USER 'auth_app'@'%' IDENTIFIED BY '<your password>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES, INDEX ON auth_db.* TO 'auth_app'@'%';
```
`'%'` = from any host. Needed when MySQL runs in Docker: the app connects from outside the container, so MySQL
sees Docker's gateway address (e.g. `192.168.65.1`), not `localhost`. A user created as `'auth_app'@'localhost'`
then fails with `Access denied for user 'auth_app'@'192.168.65.1'`. For a MySQL installed directly on your machine,
`'localhost'` works too.
Then put the password into `.env.local` (git-ignored):
```bash
cd auth-server
cp .env.example .env.local      # then edit AUTH_DB_PASSWORD
```

**Start:**
```bash
./start.sh                      # runs the tests, then starts the app; ./start.sh --skip-tests to skip them
```
On the first start the tables are created and the demo users added; the log shows
`Users: 4 in database (created 4)`. Later starts show `(created 0)`.

## What to look at

| URL | What it is |
|---|---|
| <http://localhost:9000/.well-known/openid-configuration> | **Discovery document**: the issuer and every endpoint URL. Clients and resource servers read this to configure themselves. |
| <http://localhost:9000/oauth2/jwks> | **Public keys** (JWKS). Resource servers use them to verify token signatures. The private key never leaves this server. |
| `/oauth2/authorize`, `/oauth2/token` | Where the sign-in flow starts and where tokens are issued |

The signing key is generated at startup and kept in memory, so it changes on every restart and
tokens issued before a restart become invalid. Fine for development; a real server loads a persistent key.

## Users

Users sign in here (form login at <http://localhost:9000/login>); the APIs never see their passwords.
Demo users, password `password` (override with `APP_USER_PASSWORD` before they are created):

| User | Role | Meaning for order-service |
|---|---|---|
| `paige` | READER | read orders |
| `penn` | WRITER | create orders, change his own |
| `ada` | ADMIN | everything |
| `noah` | *(none)* | can sign in, but is allowed nothing |

The auth-server decides which roles a user **has**; order-service decides what a role may **do**.
The roles travel to the API inside the access token (see [Roles in the access token](#roles-in-the-access-token)).

### Where users are stored

**What:** the auth-server's own MySQL database `auth_db`, in Spring Security's **standard** user tables, read by
`JdbcUserDetailsManager` with its default queries (`security/UsersConfig`):

| Table | Columns | Example rows |
|---|---|---|
| `users` | `username`, `password` (a hash), `enabled` | `paige`, `{bcrypt}$2a$10$...`, `1` |
| `authorities` | `username`, `authority` | `paige`, `ROLE_READER` (noah has no row: no role) |

- **Created by** [`schema.sql`](src/main/resources/schema.sql) (`CREATE TABLE IF NOT EXISTS`, on every start). The
  demo users are added by `security/DemoUserSeeder`, **only when missing**: after that the tables are the source of
  truth, and a change you make survives restarts. A deleted demo user comes back on the next start.
- **Why a database of its own, not order-service's `orders_db`:** each service owns its data. order-service never
  sees password hashes and doesn't store users at all (it reads the user and roles from the token); either schema can
  change without breaking the other.
- **Why the standard schema:** no entity classes or queries to write; `JdbcUserDetailsManager` reads and manages it.
  An existing user table with other names works too, with custom queries (`setUsersByUsernameQuery`,
  `setAuthoritiesByUsernameQuery`). Larger setups keep users in a directory (LDAP) or an identity provider (Entra ID,
  phase 4) instead.
- **A user without a role (noah):** Spring's JDBC user store treats a user with no authorities at all as unknown, so
  every user gets one base authority, `USER`, at sign-in (`addCustomAuthorities` in `security/UsersConfig`). It isn't
  a role (no `ROLE_` prefix), so it never appears in the token: noah's token still has no `roles` claim.
- **Logs:** only the count, `Users: 4 in database (created 0)`; never passwords or hashes.

**Try it** (in MySQL as `auth_app`; each change applies at the user's next sign-in, so in their next token):
```sql
USE auth_db;
SELECT username, enabled FROM users;                                   -- ada, noah, paige, penn
SELECT * FROM authorities;                                             -- ada ROLE_ADMIN, paige ROLE_READER, penn ROLE_WRITER

UPDATE users SET enabled = FALSE WHERE username = 'noah';              -- noah's sign-in now fails
UPDATE authorities SET authority = 'ROLE_WRITER' WHERE username = 'paige';   -- paige's next token: roles=[WRITER]

UPDATE users SET enabled = TRUE WHERE username = 'noah';               -- undo
UPDATE authorities SET authority = 'ROLE_READER' WHERE username = 'paige';
```
A disabled user's failed sign-in is logged like any other: `WARN Sign-in failed: user=noah reason=User is disabled`.
Tokens already issued stay valid until they expire (5 minutes): the API trusts the token, not the database.

Unlike order-service, the auth-server uses a **session** and keeps **CSRF protection on**: the login form is a
browser page with a session cookie. The session is also what makes single sign-on work: once signed in, the next
authorization request doesn't ask for the password again.

## Roles in the access token

`security/TokenClaimsConfig` adds the signed-in user's roles to the **access token**:

```json
{ "sub": "paige", "roles": ["READER"], "scope": ["openid", "orders.read", "orders.write"], ... }
```

- Only the **assigned** role; what it implies (ADMIN includes WRITER) is order-service's rule.
- Not in the ID token (that's for the client); no claim for `noah` (no roles). Client Credentials tokens carry the
  client's **application roles** instead (next section).
- **Scope vs role** in one token: `scope` says what the *app* (Postman) may do, `roles` what the *user* may do. paige's token
  above has `orders.write` (Postman may write) but role READER (paige may not): the API will require both.
- Roles are a snapshot at issue time: a role change applies with the next token (≤ 5 minutes).

## Audience: which API a token is for

```properties
app.security.scope-audiences.orders=order-service     # scopes orders.* belong to the API order-service
```
An access token carrying `orders.*` scopes gets **`aud: ["order-service"]`** and **`client_id`** (the app that asked):
```json
{ "sub": "paige", "aud": ["order-service"], "client_id": "postman", "scope": ["openid", "orders.read"], "roles": ["READER"] }
```
order-service accepts only tokens whose `aud` contains `order-service`.

**Why.** Spring Authorization Server's default puts the *client* in `aud`. Then nothing ties a token to an API, and
every API that trusts this issuer accepts every token it signs.

| Problem in a system with many services | What happens without an audience check |
|---|---|
| Several APIs trust one issuer (orders, payments, users, ...) | A token issued for the reporting API also works at the payments API: one leaked token opens every service |
| A compromised or malicious service | It receives users' tokens for itself and **replays** them against other services, as those users (a confused-deputy attack) |
| Token forwarding ("just pass the user's token downstream") | Downstream services accept tokens never meant for them; the blast radius grows with each hop. The fix is **token exchange** (RFC 8693, Entra's On-Behalf-Of): get a new token whose `aud` is the downstream API |
| "The gateway validates tokens" | Services behind it still accept any signed token from inside the network; each service must check that the token is for *it* |

**Standards.**
- **RFC 7519 §4.1.3** (JWT): each recipient must find itself in `aud`, otherwise it must reject the token.
- **RFC 9068** (JWT access tokens): `aud` is required (§2.2), and the resource server must check that it contains its own identifier (§4); `client_id` names the client (§2.2).
- **RFC 9700** (OAuth security best current practice, §2.3): access tokens should be audience-restricted to the resource server(s) they're used at.
- **RFC 8707** (resource indicators): a client can ask for a token for a specific API with a `resource` parameter; here the audience follows from the scopes instead, like Entra.

**What stays the same.** The **ID token**'s `aud` is still the client (`postman`): it's for the app, not an API (OpenID Connect).
A token with no API scope (only `openid`) keeps the default `aud` and is only good for this server's `/userinfo`.

## Application roles: tokens for services, not people

**The situation.** A backend job (here the `order-batch` client, standing in for e.g. a nightly report) calls the
API **for itself**: Client Credentials, no user, no browser. A user's token carries the roles assigned to that
person; a client-credentials token has no person behind it, so it would carry scopes only, and an API that requires
a role (like order-service) would answer 403.

**What we do.** An administrator assigns a role to the **client application itself**:
```properties
app.security.client-roles.order-batch=READER
```
`TokenClaimsConfig` puts it in the same `roles` claim: `{ "sub": "order-batch", "scope": ["orders.read"], "roles": ["READER"] }`.

**Why this is standard practice**
- **Explicit, reviewable grant for machines.** A scope only says what the client *asked for* and is registered for;
  an application role is an administrator's decision that "this job may read orders", assigned, reviewed and
  revoked per client, exactly like a user's role. Services get least privilege too (order-batch: read only).
- **One authorization model in the API.** Users and services pass the same rules (scope AND role), so the API needs
  no second code path for machines, and nothing changed in order-service.
- **Audit.** `sub` is the client id, so logs (and `createdBy`, if it ever wrote) show which service acted.
- **It's how identity providers do it.** Microsoft Entra ID: *application permissions* are app roles assigned to an
  application (admin consent required); its client-credentials token (scope `api://<api>/.default`) has those roles
  in `roles` and no `scp`. Keycloak: service-account roles of a client. Okta / Auth0: permissions granted to a
  machine-to-machine app.

**Watch out (interview point).** Here users and applications share role names (READER), so the API can't tell a
person from a job by the role alone. Production systems often name application roles differently
(e.g. `Orders.Read.All`) or check for an app-only token (no user scopes; Entra's `idtyp=app`).

## Registered clients

| Client | Type | Flow | Scopes |
|---|---|---|---|
| `postman` | Public (no secret), PKCE required | Authorization Code (+ refresh token) | `openid`, `profile`, `orders.read`, `orders.write` |
| `order-batch` | Confidential (secret `batch-secret`, stored as a BCrypt hash), HTTP Basic | Client Credentials (no user) | `orders.read`; application role READER |

Configured in `src/main/resources/application.properties` (`spring.security.oauth2.authorizationserver.client.*`).
Spring Boot activates the authorization server only when at least one client is registered.

## Try it: a token for a backend job (Client Credentials)

A service with no user (e.g. a nightly report) authenticates with its own id and secret and gets a token for itself:

```bash
curl -s -u order-batch:batch-secret \
     -d grant_type=client_credentials -d scope=orders.read \
     http://localhost:9000/oauth2/token
```

```json
{ "access_token": "eyJraWQiOi...", "scope": "orders.read", "token_type": "Bearer", "expires_in": 299 }
```

Paste the `access_token` into a JWT decoder (e.g. jwt.io). The **header** shows `alg: RS256` and a `kid`,
the id of the key in `/oauth2/jwks` that signed it. The **claims** include:

| Claim | Value | Meaning |
|---|---|---|
| `iss` | `http://localhost:9000` | who issued the token; order-service will only accept this issuer |
| `sub` | `order-batch` | who the token is about: here the client itself, as no user is involved |
| `aud` | `order-batch` | the client it was issued to |
| `scope` | `["orders.read"]` | what the client may do |
| `iat`, `exp` | timestamps | valid for 5 minutes |

Things to try: a wrong secret → `401 invalid_client`; `scope=orders.write` → `400 invalid_scope`
(the client isn't registered for it).

## Try it: sign in and get an authorization code (first half of the Authorization Code flow)

Open this URL in a browser (it's what Postman sends; the PKCE challenge is the example from RFC 7636):

```
http://localhost:9000/oauth2/authorize?response_type=code&client_id=postman&scope=openid%20orders.read&redirect_uri=https://oauth.pstmn.io/v1/callback&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256
```

1. Not signed in yet → you are sent to the **login page**. Sign in as `paige` / `password`.
2. The browser is redirected to `https://oauth.pstmn.io/v1/callback?code=...`: that one-time **code** is what Postman
   exchanges, with the PKCE verifier, for tokens (see the Postman section below).
3. Open the URL again: no login this time (session = single sign-on), you get a new code straight away.

## Try it in Postman: a token for a user

Import [`postman/auth-server.postman_collection.json`](postman/auth-server.postman_collection.json) and
[`postman/auth-server-local.postman_environment.json`](postman/auth-server-local.postman_environment.json), select the
**auth-server local** environment.

1. Collection → **Authorization** tab (type OAuth 2.0, grant type *Authorization Code (With PKCE)*) → **Get New Access Token**.
2. Postman creates a fresh `code_verifier` and `code_challenge`, opens the browser at `/oauth2/authorize`; sign in
   (`paige`, `penn`, `ada` or `noah` / `password`).
3. Postman catches the code on `https://oauth.pstmn.io/v1/callback`, exchanges it with the verifier at `/oauth2/token`,
   and shows the tokens. Click **Use Token**.
   If the browser stops at "Your call is authenticated" and nothing happens, it blocked the pop-up that hands the code
   back to Postman: allow pop-ups for `oauth.pstmn.io` and try again (or untick *Authorize using browser* to use
   Postman's built-in window, with the same callback URL).
4. Send **User token → UserInfo (signed-in user)**: `GET /userinfo` with `Authorization: Bearer <access token>`
   returns `{"sub": "paige"}`. Without a token: 401.

What you get: an **access token** (for APIs, `sub` = the user, `roles` = the user's roles, `aud` = `order-service`, `client_id` = `postman`, 5 minutes) and an **ID token**
(for the client: who signed in). **No refresh token**: `postman` is a public client, and Spring Authorization Server
issues refresh tokens only to clients that authenticate. When the access token expires, get a new one; the browser
session usually skips the login page.

The **Client token** folder runs the Client Credentials flow for `order-batch` (and its two error cases).
To call the orders API with these tokens, use the order-service Postman collection.

## Logging

**Access log (always on):** one line per request, logger `io.github.debajdutta.authserver.access` (`security/AccessLogFilter`).
A whole sign-in, request by request:
```
GET  /oauth2/authorize -> 302 (8 ms) response_type=code client_id=postman scope=openid orders.read redirect=http://localhost:9000/login
POST /login -> 302 (95 ms) redirect=http://localhost:9000/oauth2/authorize
GET  /oauth2/authorize -> 302 (6 ms) response_type=code client_id=postman scope=openid orders.read redirect=https://oauth.pstmn.io/v1/callback
POST /oauth2/token -> 200 (40 ms) grant_type=authorization_code client_id=postman
```
An authorization server handles secrets, so only `grant_type`, `response_type`, `client_id` and `scope` are logged;
never `client_secret`, `code`, `code_verifier`, `refresh_token`, passwords or tokens. Redirects are shown without
their query string (it carries the code); for HTTP Basic client authentication only the client id appears.

**Security events (always on):** logger `io.github.debajdutta.authserver.audit` (`security/SecurityEventLog`):
```
INFO  Sign-in succeeded: user=paige
WARN  Sign-in failed: user=paige reason=Bad credentials
WARN  Authentication failed: principal=order-batch type=OAuth2ClientAuthenticationToken reason=...
INFO  Access token issued: sub=paige client=postman grant=authorization_code aud=[order-service] scopes=[openid, orders.read] roles=[READER]
```
Who signed in, who failed (WARN: possible password guessing), and who received which rights for which API.
Passwords and tokens are never logged.

**Debug logging (off by default):** `SPRING_PROFILES_ACTIVE=debug ./mvnw spring-boot:run` loads
[`application-debug.properties`](src/main/resources/application-debug.properties):

| Logger | Level | Shows |
|---|---|---|
| `org.springframework.security` | DEBUG | which of the two filter chains handled a request, sign-in, sessions, CSRF |
| `org.springframework.security.oauth2.server.authorization` | TRACE | authorize-request validation, client authentication, PKCE check, token generation, and the reason behind `invalid_client` / `invalid_grant` / `invalid_scope` |
| `org.springframework.security.web.authentication` | DEBUG | form-login success and failure |
| `org.springframework.web` | DEBUG | which endpoint handled the request |
| `io.github.debajdutta.authserver` | DEBUG | our own code |

**Safe logging (applies to everything above):**
- **Log injection** (OWASP, CWE-117): values from outside (parameters, typed usernames, Basic-auth client ids, even
  token claims) could contain line breaks and forge extra log lines: a false audit entry, a way to hide an attack
  from monitoring, or a payload for a log viewer. Every logged value goes through `security/LogSafe`, which turns
  control characters into `_` and caps the length; tests try to forge a line.
- **Personal data:** usernames (`sub`) are personal data. Fine for demo users; in production decide retention and
  access to logs, and consider logging a pseudonymous id (Entra's `oid`) instead of a name.
- **Debug profile = local only:** at TRACE some loggers print SQL parameters and detailed request data. That's why
  it's opt-in and should not run in production.


## Features

- OAuth 2.0 / OpenID Connect provider: discovery document, public keys (JWKS), authorize and token endpoints, `/userinfo`
- Clients: `postman` (public, Authorization Code + PKCE) and `order-batch` (confidential, Client Credentials)
- Users with roles in the auth-server's own database (`auth_db`, Spring Security's standard tables, BCrypt) and a
  sign-in page; single sign-on through the login session
- Access tokens carry the user's roles, or a client's **application roles**; **audience** = the API owning the
  scopes, plus `client_id`
- Logging: access log (secrets never logged), security events (sign-ins, failures, issued tokens), `debug` profile

Still in memory: registered clients (from `application.properties`), authorizations (codes, refresh tokens) and
the signing key. In a database they would use `JdbcRegisteredClientRepository`, `JdbcOAuth2AuthorizationService` and
a key loaded from a keystore or vault (see the [roadmap](../README.md#roadmap)).
