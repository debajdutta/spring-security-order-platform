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
| `order-batch` | Confidential (secret `batch-secret`, stored as a BCrypt hash), HTTP Basic | Client Credentials (no user) | `orders.read` |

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

## Status

- [x] Step 3.1: server skeleton, discovery document, public keys, `postman` client
- [x] Step 3.2: `order-batch` client, Client Credentials flow, first real token
- [ ] Users and sign-in page, roles in the token
