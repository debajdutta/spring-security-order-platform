# gateway

The platform's **single entry point** (north-south): browsers and API clients call the gateway on **:8081**, and it
routes `/api/**` to order-service. Built on **Spring Cloud Gateway** (Server WebFlux, Spring Cloud 2026.0.1 /
Gateway 5.1.1, Spring Boot 4.2).

Two modes:
- **Routing only** (default): the front door. Routing, timeouts, safe error answers, a request id and an access log;
  the caller's `Authorization` header goes on unchanged. Works without any Entra tenant.
- **Sign-in at the gateway** (profile `entra`): the gateway is also a **Backend for Frontend (BFF)**. The browser
  signs in here with Microsoft Entra ID; the tokens stay in the gateway's server session and the browser only holds
  a session cookie. For API calls the gateway adds the session's access token. See [Sign-in (BFF)](#sign-in-bff).

In both modes **the gateway doesn't decide who may do what**: order-service still checks every token (defence in
depth).

What gets created: this Maven project, nothing in a database; with sign-in, one more Entra app registration
(`infra/entra`) and one more certificate (`certs/generate-dev-certs.sh`).

```
browser ──cookie──▶ gateway :8081 ──/api/** + session's token──▶ order-service :8080 ──(mTLS)──▶ inventory-service :8082
Postman ──bearer──▶    │  └── own token, unchanged ──────────────▲
                       ├─ sign-in: /oauth2/authorization/entra ⇄ Microsoft Entra ID (code flow, PKCE, certificate)
                       └─ anything else: 404 (no route to inventory-service or the auth-server)
```

## Run

Prerequisites: JDK 21. order-service needn't be running for the gateway to start (calls answer 503 until it is).

```bash
cd gateway
./start.sh                      # runs the tests, then starts the app on http://localhost:8081 (--skip-tests to skip them)
```
Expected log:
```
Netty started on port 8081 (http)
Started GatewayApplication in ... seconds
```
`ORDER_SERVICE_URL` overrides where order-service is (default `http://localhost:8080`).

With sign-in: see [Sign-in (BFF)](#sign-in-bff) → Run with sign-in.

## Try it

With the auth-server and order-service running, use the order-service Postman collection with the environment
**"order-service via gateway (local)"** ([`../order-service/postman/`](../order-service/postman/)): the same
requests, base URL `http://localhost:8081`. Every answer is the same as on :8080; the gateway adds `X-Request-Id`.

| Do | Expect |
|---|---|
| Any request of the collection | same status and body as direct on :8080; response header `X-Request-Id: <uuid>` |
| `curl -i http://localhost:8081/internal/x` | `404`, `application/problem+json`, nothing sent to order-service |
| `curl -i http://localhost:8081/actuator/gateway/routes` | `404`: the gateway management endpoint isn't exposed |
| Stop order-service, `curl -i http://localhost:8081/api/v1/orders` | `503`, `Retry-After: 30`, Problem Details without host or port |
| `curl -s -H 'X-Forwarded-For: 6.6.6.6' ...` | order-service doesn't receive the header |

## What the gateway does to a request

| | Behaviour | Why |
|---|---|---|
| Route | `/api/**` → order-service, path, query, method and body unchanged | the gateway is a door, not a decision point |
| `Authorization` sent by the client | passed on **unchanged**, in both modes (also when a session exists) | API clients bring their own token; order-service validates it (design choice D2) |
| Session cookie, no `Authorization` (sign-in mode) | the session's access token is added (`SessionTokenRelay`), renewed with the refresh token shortly before it expires | the browser never holds a token |
| POST/PUT/PATCH/DELETE with only the session cookie (sign-in mode) | **403** without a CSRF token | a cookie is sent by the browser by itself, so such a request could be forged from another site (D3) |
| Other paths | 404 Problem Details | only what is routed is reachable; inventory-service is east-west only |
| `X-Request-Id` | always generated (a UUID), **replacing** any value sent by the client; forwarded to order-service and returned to the caller | one id to follow a request through the logs; a client-chosen id could collide or carry a payload |
| `X-Forwarded-*` / `Forwarded` from the client | **removed**, not passed on | the gateway is the edge: a client could otherwise claim any IP or host. `trusted-proxies` isn't set on purpose; behind a load balancer, set it to a regex matching only the load balancer |
| Timeouts | connect 2 s, response 10 s | a hanging order-service must not hang the gateway |
| Errors the gateway answers itself | RFC 9457 Problem Details with fixed texts and the `requestId`: not reachable → **503** + `Retry-After: 30`; too slow → **504**; no route → **404**; sign-in failed or renewing the token failed → **401**; anything else → **500** | the default error answers can name internal hosts and ports or timeout values |
| Answers from order-service (401, 403, 409, 503...) | passed through unchanged | order-service owns them |
| Management | only `/actuator/health`; `/actuator/gateway` off (`management.endpoint.gateway.access=none`) | that endpoint can list and change routes (CVE-2022-22947) |

## Sign-in (BFF)

**How it works** (OpenID Connect Authorization Code flow; the gateway is a confidential client of Entra):
1. The browser opens `http://localhost:8081/oauth2/authorization/entra`. The gateway starts a session and redirects to
   Entra with `state` (against forged callbacks), `nonce` (against replayed ID tokens) and a PKCE challenge
   (`S256`, against stolen codes; RFC 7636, RFC 9700).
2. The user signs in at Entra. Entra redirects back to `/login/oauth2/code/entra?code=...&state=...`.
3. The gateway checks `state`, then exchanges the code at Entra's token endpoint, sending the PKCE verifier and a
   **client assertion**: a JWT signed with the gateway's certificate key (`private_key_jwt`, RFC 7523), valid 60 s.
   No client secret exists for the gateway; Entra only stores its certificate.
4. It checks the ID token (signature, issuer, audience, `nonce`), gives the session a **new ID** (against session
   fixation) and redirects to `/api/v1/me`. Access and refresh token stay in the server session.
5. API calls with the session cookie get the access token added; shortly before it expires the gateway renews it
   with the refresh token (again with a client assertion). If renewing fails: 401 "Sign-in expired".
6. **Logout:** `POST /logout` with the CSRF token. The gateway invalidates the whole session (the tokens with it),
   clears the CSRF cookie, then redirects to Entra's `end_session_endpoint` (OIDC RP-Initiated Logout) with
   `id_token_hint` and `post_logout_redirect_uri=http://localhost:8081/signed-out`; Entra ends its own session (the
   next sign-in asks for the password again) and sends the browser to the gateway's fixed "Signed out" page.

**The contract with a browser app** (same origin, no CORS):

| What | How |
|---|---|
| Sign in | navigate (not XHR) to `/oauth2/authorization/entra` |
| Am I signed in? | call the API; 401 = no session (the gateway never redirects API calls to a sign-in page) |
| Session cookie | `SESSION`: HttpOnly, `SameSite=Lax`, Path `/`; Secure with `COOKIE_SECURE=true` (behind HTTPS) |
| CSRF | read the cookie `XSRF-TOKEN` (not HttpOnly, `SameSite=Strict`), send its value as header `X-XSRF-TOKEN` on POST/PUT/PATCH/DELETE: Angular's `HttpClient` does this by itself for same-origin requests |
| Log out | a form `POST /logout` with the CSRF token (a form, so the browser follows the redirects to Entra and back) |
| Session lifetime | ends after 30 minutes without requests, and 8 hours after sign-in in any case |

**Run with sign-in.** Prerequisites: the Entra setup from [`../infra/entra`](../infra/entra/README.md),
order-service started with the profile `entra` (it must accept Entra tokens), and inventory-service running (new
orders are checked against its stock; without it, creating an order answers 503 "Stock check unavailable").
```bash
../certs/generate-dev-certs.sh                 # adds certs/dev/gateway.crt + .key (RSA); existing files are kept
cd ../infra/entra && terraform plan -out entra.tfplan && terraform apply entra.tfplan && cd -   # uploads gateway.crt
SPRING_PROFILES_ACTIVE=entra ./start.sh --skip-tests
```
`start.sh` loads `ENTRA_ISSUER_URI`, `ENTRA_GATEWAY_CLIENT_ID` and `ENTRA_API_SCOPE_PREFIX` from
`../infra/entra/generated/entra.env` (git-ignored). Expected log:
```
Profile entra: sign-in at http://localhost:8081/oauth2/authorization/entra (https://login.microsoftonline.com/.../v2.0)
Signing in to Entra with certificate CN=gateway (x5t#S256=...), valid until ...
Started GatewayApplication in ... seconds
```

**Try it** (a private browser window, so no earlier Entra session interferes):

| Do | Expect |
|---|---|
| Open `http://localhost:8081/oauth2/authorization/entra`, sign in as Penn (`infra/entra/generated/test-users.txt`) | Entra's sign-in page, then the JSON of `/api/v1/me` for Penn; gateway log `Signed in: user=entra:<oid> client=entra` |
| Developer tools → Application → Cookies | only `SESSION` (HttpOnly); no token anywhere in the browser |
| Open `http://localhost:8081/api/v1/orders` | Penn's orders; order-service's access line shows `issuer=entra user=entra:<penn's oid>` and the same `request=` id as the gateway's line |
| Postman, environment "order-service via gateway (local)", any request | unchanged: the request's own token is used |
| `curl -i -X POST http://localhost:8081/api/v1/orders -b 'SESSION=<value from the browser>'` | `403`: a session request without a CSRF token |
| Developer tools → Cookies after `/api/v1/orders` | also `XSRF-TOKEN` (not HttpOnly, SameSite Strict) |
| Logout: open `http://localhost:8081/api/v1/me`, then in the developer tools' console (it submits a form, as a browser app would) `const f = document.createElement('form'); f.method = 'post'; f.action = '/logout'; const i = document.createElement('input'); i.type = 'hidden'; i.name = '_csrf'; i.value = document.cookie.match(/XSRF-TOKEN=([^;]+)/)[1]; f.append(i); document.body.append(f); f.submit();` | Entra's "signing out" page, then the gateway's "Signed out" page; gateway log `Signed out: user=entra:<oid>`; `SESSION` and `XSRF-TOKEN` gone; `/api/v1/me` → 401; signing in again asks for the password |
| Restart the gateway, reload `/api/v1/orders` | `401` from order-service: sessions live in the gateway's memory (shared sessions are optional) |

## Logging

One access-log line per request (`edge/AccessLogFilter`), plus a WARN when order-service fails, and the sign-in events:
```
INFO  ... GET /api/v1/orders -> 200 (15 ms) route=orders user=- request=3f2a9c1e-...
INFO  ... GET /api/v1/me -> 200 (21 ms) route=orders user=entra:a48466a0-... request=5b7d...
INFO  ... GET /internal/x -> 404 (2 ms) route=- user=- request=9c1b...
WARN  ... order-service not reachable (AnnotatedConnectException): path=/api/v1/orders request=7d0e... -> 503
WARN  ... order-service didn't answer in time: path=/api/v1/orders request=... -> 504
INFO  ... Signing in to Entra with certificate CN=gateway (x5t#S256=...), valid until ...     (startup, sign-in mode)
INFO  ... Signed in: user=entra:a48466a0-... client=entra
WARN  ... Sign-in failed: invalid_nonce
INFO  ... Access token refreshed: client=entra
INFO  ... Signed out: user=entra:a48466a0-...
INFO  ... Session ended: older than PT8H user=entra:a48466a0-...
WARN  ... Token refresh failed: invalid_grant path=/api/v1/orders request=... -> 401
```
- **Identifiers, not data:** method, path (never the query string: it is input, e.g. `?customer=...`), status,
  duration, route id, the signed-in user's ID (`user=`, `-` without a gateway session: a bearer token sent by a client
  is validated by order-service, not here), request id; OAuth error codes, never their descriptions. Never headers,
  cookies, codes or tokens, and no names or e-mail addresses from the ID token. Caller values go through `LogSafe`
  (log injection).
- order-service logs the same `request=` id: one search finds both sides of a call.
- Debugging the routing: `logging.level.org.springframework.cloud.gateway=DEBUG` (local only: it logs full URLs).

## Tests

`./mvnw test` (no other service needed: a small JDK HTTP server stands in for order-service):
- `GatewayRoutingTests`: path, query and `Authorization` forwarded unchanged; the request id reaches order-service and
  the caller, and a client-sent one is replaced; client `X-Forwarded-For` / `X-Forwarded-Host` / `Forwarded` not passed
  on; unknown path → 404 Problem Details and nothing forwarded; only health exposed, `/actuator/gateway` 404; the access
  log has path, status, route and request id, never the query string or the token.
- `UpstreamDownTests`: order-service down → 503 + `Retry-After`, body without host, port or exception text; WARN line.
- `UpstreamTimeoutTests`: order-service too slow → 504 Problem Details; WARN line.
- `BffHardeningTests` (profile `entra`): CSRF cookie readable by the app (not HttpOnly, Strict, path `/`); session POST
  with matching `X-XSRF-TOKEN` → forwarded, wrong header → 403; logout without the CSRF token → 403 and still signed
  in; logout → 302 to Entra's end-session endpoint with `id_token_hint` and the post-logout URI, `SESSION` and
  `XSRF-TOKEN` cleared, old cookie gets no token, log line; `/signed-out` served by the gateway; `SESSION` HttpOnly +
  Lax; idle timeout 30 min; no redirect for API calls without a session; no `Access-Control-Allow-*` for a preflight
  or a cross-origin GET.
- `SessionLifetimeTests`: absolute lifetime (2 s in the test) → the session ends however active, log line.
- `SignInFlowTests` (profile `entra`; a JDK HTTP server plays Entra, `StubEntra`, with a test certificate made in
  memory): the authorization request carries `state`, `nonce` and PKCE (`S256`); the code exchange sends a client
  assertion verified against the gateway's certificate (RS256, `x5t` and `x5t#S256`, `iss`=`sub`=client ID,
  `aud`=token endpoint, `jti`, at most 60 s) and the PKCE verifier, never a secret; new session ID after sign-in,
  redirect to `/api/v1/me`, UserInfo never called; wrong `state` or `nonce` → 401 and no session; cookie only →
  the session's token reaches order-service; expiring token → refresh with a client assertion; refused refresh → 401
  "Sign-in expired"; own bearer token (with or without a session) → passed on unchanged, no CSRF check; POST with only
  the cookie → 403, nothing forwarded; no code, token, session ID, name or e-mail in the log.
- Without the profile (`GatewayRoutingTests`): POST with a bearer token goes through (no CSRF, no login form, no
  generated password); `/oauth2/authorization/entra` and `/login` → 404.

## Design choices

**Spring Cloud Gateway, not a hand-written proxy.** Routing, header handling (hop-by-hop headers, forwarded headers),
timeouts, and next the OAuth2 login and token relay are standard, tested building blocks; a hand-written proxy would
have to get each of them right again.

**WebFlux (reactive) at the edge.** A gateway mostly waits: on browsers, on order-service. Non-blocking I/O holds many
concurrent connections with few threads, so slow clients or a slow backend don't exhaust a thread pool. The services
behind it stay on servlet (Spring MVC), where blocking JDBC fits.

**A `WebFilter` for the request id and the access log, not a gateway `GlobalFilter`.** Global filters run only for
requests that match a route; a `WebFilter` sees every request, including 404s and errors.

**One small error handler instead of the defaults.** Spring Boot's default error JSON and the gateway's exceptions can
carry internal details; `edge/UpstreamErrorHandler` writes fixed texts only.

**Spring Security in both modes, deciding nothing about access.** It runs the sign-in, the session and CSRF; the
rules about who may do what stay in order-service, which validates every token whichever way it came.

**D1. Sign-in only with the `entra` profile.**
- *Context:* not everyone trying the platform has an Entra tenant; everything up to here works with our own
  auth-server alone.
- *Decision:* `SPRING_PROFILES_ACTIVE=entra` switches the BFF sign-in on; without it the gateway only routes.
- *Why:* the same convention as order-service's issuer profiles; nothing breaks without Entra.
- *Trade-off:* two configurations to test (separate test classes). A BFF against our own auth-server would give the
  no-Entra setup a sign-in too: possible later, not planned.

**D2. One `/api/**` path for browsers (session) and API clients (bearer).**
- *Context:* the gateway is the single entry point; browsers and non-browser clients (Postman, jobs, other services)
  both call the API.
- *Decision:* a bearer header sent by the client goes on unchanged; without one, the session's token is added; with
  neither, the request goes on as it is and order-service answers 401.
- *Why:* without Entra (D1) a client's own token is the only way through; every Postman collection keeps working via
  :8081; it is the usual gateway pattern; order-service validates every token, so nothing is weakened.
- *Trade-off:* two ways in at the edge, kept apart by D3. Stricter alternative (not built): separate paths
  (`/bff/**` session only, `/api/**` bearer only) or separate gateways.

**D3. CSRF for session requests only; a request's own bearer header wins.**
- *Context:* the browser sends cookies by itself, so a request authenticated by the session can be forged from another
  site. A bearer header is never added by the browser on its own, and a foreign page can't set it cross-site without
  CORS approval.
- *Decision:* either the request's own bearer header or the session, never both:

  | The request has | The gateway | CSRF token needed |
  |---|---|---|
  | its own `Authorization` header (with or without a cookie) | passes that header on; the session isn't used | no |
  | only the session cookie | adds the session's access token | yes, for POST/PUT/PATCH/DELETE |
  | neither | GET: passes it on (order-service answers 401); POST/PUT/PATCH/DELETE: 403 | for state-changing requests |

  The token is the cookie `XSRF-TOKEN`, sent back as `X-XSRF-TOKEN` (Angular's convention). It is the **plain**
  token (`ServerCsrfTokenRequestAttributeHandler`), not Spring's default XOR-masked one: masking (a new value in
  every answer) protects tokens written into compressed HTML pages against BREACH; this token is never in a response
  body, only in a cookie and a request header, and Angular sends back exactly the cookie's value.
- *Why:* it protects exactly the requests that can be forged, and API clients don't need a browser mechanism.
- *Trade-off:* it relies on the gateway **never enabling CORS**: no `CorsConfigurationSource`, no
  `spring.cloud.gateway.server.webflux.globalcors`. With a permissive CORS setup a foreign page could send its own
  headers and read the answers. `BffHardeningTests` checks that neither a preflight nor a cross-origin GET gets an
  `Access-Control-Allow-Origin`.

**D4. The client assertion names the certificate both ways; RSA key.**
- *Context:* Microsoft's documents and reports from the field disagree on whether Entra reads `x5t` (SHA-1) or
  `x5t#S256` (SHA-256) in the assertion header; Entra application credentials are RSA keys.
- *Decision:* an RSA 3072 `gateway` certificate; the assertion is signed RS256 and its header carries both
  thumbprints.
- *Why:* it works with either reading. SHA-1 only *names* the certificate here; the signature is RS256.
- *Trade-off:* one extra header field, dropped once a sign-in against Entra shows it isn't needed.

**Tokens in the server session, not in a shared in-memory store.** Spring Boot's default keeps a user's tokens in a
store keyed by the user's name, shared by all of that user's sessions and kept after a session ends;
`WebSessionServerOAuth2AuthorizedClientRepository` ties them to one session.

**Logout ends the session, not just the sign-in.** Spring Security's reactive logout only clears the security
context by default; the WebSession (and our tokens in it) would survive. `WebSessionServerLogoutHandler` invalidates
it. Then the Entra session ends too (RP-Initiated Logout); otherwise the next sign-in would pass without a password.

**Session lifetime: idle 30 minutes, absolute 8 hours** (OWASP). Spring Boot only offers the idle timeout
(`server.reactive.session.timeout`); `SessionLifetimeFilter` ends a session 8 hours after it started however active
it is (`app.bff.session.absolute-timeout`), so a stolen cookie stops working within a known time.

**Session cookie `SameSite=Lax`, not Strict:** Entra's redirect back after sign-in is a cross-site navigation; a
Strict cookie wouldn't be sent with it and the sign-in's `state` would be lost. CSRF is covered by the token. The
**Secure** flag is off for local `http://localhost` (browsers treat Secure cookies on localhost inconsistently;
Safari has not always sent them) and switched on with `COOKIE_SECURE=true` behind HTTPS; the `__Host-` cookie
prefix (Secure, no Domain, Path `/`) needs HTTPS too.

**User details from the ID token only.** Entra's UserInfo endpoint belongs to Microsoft Graph and needs a Graph token;
the gateway's access token is for order-service, so UserInfo is switched off.

## Not here (yet)

- **Back-channel logout** (OIDC Back-Channel Logout 1.0: the identity provider tells the gateway when a session ends
  elsewhere): Spring Security supports it, Entra offers front-channel logout only.
- **Revoking the refresh token at logout** (RFC 7009): Entra has no revocation endpoint for it; the session's tokens
  are dropped with the session, and Entra's session ends.
- **Fetch Metadata check** (`Sec-Fetch-Site: cross-site` → refuse): a cheap second CSRF layer, not built.
- **The Angular app through the gateway:** orders-ui still signs in itself (MSAL) and calls order-service directly.
- **mTLS to order-service:** the gateway will present its `gateway` certificate to order-service, so nothing can call
  order-service around the gateway; it comes after the Angular app has moved to the gateway.
- **HTTPS for the browser:** plain `http://localhost` for local development.
- **Rate limiting, shared sessions (Redis):** optional.
