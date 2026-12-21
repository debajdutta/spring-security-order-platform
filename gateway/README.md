# gateway

The platform's **single entry point** (north-south): browsers and API clients call the gateway on **:8081**, and it
routes `/api/**` to order-service. Built on **Spring Cloud Gateway** (Server WebFlux, Spring Cloud 2026.0.1 /
Gateway 5.1.1, Spring Boot 4.2).

In this step (8.1) the gateway is only the front door: routing, timeouts, safe error answers, a request id and an
access log. **It doesn't sign anyone in and doesn't decide who may do what**: the `Authorization` header goes on
unchanged, and order-service still checks every token (defence in depth). Sign-in at the gateway (BFF) comes next.

What gets created: this Maven project, nothing in a database, no change to the other services.

```
browser / Postman ──▶ gateway :8081 ──/api/**──▶ order-service :8080 ──(mTLS, own token)──▶ inventory-service :8082
                         │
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
| Route | `/api/**` → order-service, path, query, method, body and `Authorization` unchanged | the gateway is a door, not a decision point (yet) |
| Other paths | 404 Problem Details | only what is routed is reachable; inventory-service is east-west only |
| `X-Request-Id` | always generated (a UUID), **replacing** any value sent by the client; forwarded to order-service and returned to the caller | one id to follow a request through the logs; a client-chosen id could collide or carry a payload |
| `X-Forwarded-*` / `Forwarded` from the client | **removed**, not passed on | the gateway is the edge: a client could otherwise claim any IP or host. `trusted-proxies` isn't set on purpose; behind a load balancer, set it to a regex matching only the load balancer |
| Timeouts | connect 2 s, response 10 s | a hanging order-service must not hang the gateway |
| Errors the gateway answers itself | RFC 9457 Problem Details with fixed texts and the `requestId`: not reachable → **503** + `Retry-After: 30`; too slow → **504**; no route → **404**; anything else → **500** | the default error answers can name internal hosts and ports or timeout values |
| Answers from order-service (401, 403, 409, 503...) | passed through unchanged | order-service owns them |
| Management | only `/actuator/health`; `/actuator/gateway` off (`management.endpoint.gateway.access=none`) | that endpoint can list and change routes (CVE-2022-22947) |

## Logging

One access-log line per request (`edge/AccessLogFilter`), plus a WARN when order-service fails:
```
INFO  ... GET /api/v1/orders -> 200 (15 ms) route=orders request=3f2a9c1e-...
INFO  ... GET /internal/x -> 404 (2 ms) route=- request=9c1b...
WARN  ... order-service not reachable (AnnotatedConnectException): path=/api/v1/orders request=7d0e... -> 503
WARN  ... order-service didn't answer in time: path=/api/v1/orders request=... -> 504
```
- **Identifiers, not data:** method, path (never the query string: it is input, e.g. `?customer=...`), status,
  duration, route id, request id. Never headers, cookies or tokens. The path goes through `LogSafe` (log injection).
- Debugging the routing: `logging.level.org.springframework.cloud.gateway=DEBUG` (local only: it logs full URLs).

## Tests

`./mvnw test` (no other service needed: a small JDK HTTP server stands in for order-service):
- `GatewayRoutingTests`: path, query and `Authorization` forwarded unchanged; the request id reaches order-service and
  the caller, and a client-sent one is replaced; client `X-Forwarded-For` / `X-Forwarded-Host` / `Forwarded` not passed
  on; unknown path → 404 Problem Details and nothing forwarded; only health exposed, `/actuator/gateway` 404; the access
  log has path, status, route and request id, never the query string or the token.
- `UpstreamDownTests`: order-service down → 503 + `Retry-After`, body without host, port or exception text; WARN line.
- `UpstreamTimeoutTests`: order-service too slow → 504 Problem Details; WARN line.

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

**No security on the gateway in this step.** The token passes through and order-service validates it. Adding Spring
Security now without sign-in would only duplicate checks; the BFF steps add it with a purpose (session, CSRF).

## Not here (yet)

- **Sign-in at the gateway (BFF):** Entra confidential client with a certificate credential, tokens in the server
  session, `TokenRelay`, refresh; then CSRF, cookie flags, session timeout, logout (next steps of phase 8).
- **order-service logging `X-Request-Id`:** the id reaches order-service but isn't in its log line yet.
- **HTTPS for the browser and mTLS to order-service:** decided in the BFF steps.
- **Rate limiting, shared sessions (Redis):** optional later step.
