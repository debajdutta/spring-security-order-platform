# auth-server

Our own **OAuth2 / OpenID Connect authorization server**, built with Spring Authorization Server
(part of Spring Security 7). Users sign in here and receive signed **JWT access tokens**; order-service
validates those tokens instead of checking passwords itself. A separate service with its own build,
port (**9000**) and, later, its own database.

Part of [**spring-security-order-platform**](../README.md) (phase 3). See the root README for the overview and roadmap.

## Run

```bash
cd auth-server
./mvnw spring-boot:run
```

## What to look at

| URL | What it is |
|---|---|
| <http://localhost:9000/.well-known/openid-configuration> | **Discovery document**: the issuer and every endpoint URL. Clients and resource servers read this to configure themselves. |
| <http://localhost:9000/oauth2/jwks> | **Public keys** (JWKS). Resource servers use them to verify token signatures. The private key never leaves this server. |
| `/oauth2/authorize`, `/oauth2/token` | Where the sign-in flow starts and where tokens are issued (used in later steps) |

The signing key is generated at startup and kept in memory, so it changes on every restart and
tokens issued before a restart become invalid. Fine for development; a real server loads a persistent key.

## Registered clients

| Client | Type | Flow | Scopes |
|---|---|---|---|
| `postman` | Public (no secret), PKCE required | Authorization Code (+ refresh token) | `openid`, `profile`, `orders.read`, `orders.write` |

Configured in `src/main/resources/application.properties` (`spring.security.oauth2.authorizationserver.client.*`).
Spring Boot activates the authorization server only when at least one client is registered.

## Status

- [x] Step 3.1: server skeleton, discovery document, public keys, `postman` client
- [ ] Users and sign-in page, a service client (client credentials), roles in the token
