# inventory-service

How many of each product are in stock. **Called by order-service, as itself**: before creating an order,
order-service asks here with **its own access token** (OAuth2 Client Credentials), never with the user's token.
A separate Spring Boot service with its own build, port (**8082, HTTPS with mutual TLS**) and database
(`inventory_db`). Only our workloads may connect: every caller presents a client certificate from the platform CA.

Part of [**spring-security-order-platform**](../README.md), phase 7 (service-to-service security). See the root README
for the overview and roadmap.

## Run

Prerequisites: JDK 21, `openssl`, and MySQL 8 on `localhost:3306` (the same server as the other services is fine; the
database is separate). Tests use in-memory H2 and their own test certificates: they need neither MySQL nor the files
below.

**First time: the development certificates** (from the repository root; creates `certs/dev/`, git-ignored):
```bash
./certs/generate-dev-certs.sh
```
It prints each certificate and checks it against the CA:
```
  inventory-service.crt  CN = inventory-service, expires ...
  order-service.crt      CN = order-service, expires ...
  postman.crt            CN = postman, expires ...
All verify against ca.crt. Private keys (*.key) stay on this machine: certs/dev/ is git-ignored.
```
A local CA plus one certificate per workload (details in the script's header). inventory-service uses
`inventory-service.crt/.key` as its server certificate and trusts `ca.crt` for client certificates.

**First time: inventory-service's own database.** In MySQL, as an administrator. With MySQL in Docker, open a
client in the container first: `docker exec -it <your-mysql-container> mysql -uroot -p`. Choose your own password;
every statement can be run again safely:
```sql
CREATE DATABASE IF NOT EXISTS inventory_db;
CREATE USER IF NOT EXISTS 'inventory_app'@'%' IDENTIFIED BY '<your password>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, INDEX, ALTER ON inventory_db.* TO 'inventory_app'@'%';
SELECT user, host FROM mysql.user WHERE user = 'inventory_app';   -- expect one row: inventory_app | %
```
`'%'` = from any host. Needed when MySQL runs in Docker: the app connects from outside the container, so MySQL
sees Docker's gateway address (e.g. `192.168.65.1`), not `localhost`. A user created as `'inventory_app'@'localhost'`
then fails with `Access denied for user 'inventory_app'@'192.168.65.1'`. For a MySQL installed directly on your
machine, `'localhost'` works too. Only this service uses `inventory_db`: order-service never reads it, it asks the API.

Then put the password into `.env.local` (git-ignored) and start:
```bash
cd inventory-service
cp .env.example .env.local      # then set INVENTORY_DB_PASSWORD (in quotes if it has special characters)
./start.sh                      # runs the tests, then starts the app on https://localhost:8082 (--skip-tests to skip them)
```
`./mvnw test` alone uses the in-memory H2 database: `inventory_db` stays empty until the **app** starts. The first
start creates the `stock` table (`schema.sql`) and the demo stock, only for products that are missing:
```
Callers need a client certificate from the platform CA; allowed workloads=[order-service, postman]
Stock: 15 products in database (created 15)
Tomcat started on port 8082 (https)
```
Check in MySQL: `SELECT product, quantity FROM inventory_db.stock;` shows 15 rows ("27-inch Monitor" and
"Standing Desk" at 0). Later starts log `(created 0)` and keep your changes.

**If the start fails**, the first `Caused by:` line in the log names the problem:

| `Caused by:` says | Fix |
|---|---|
| `Access denied for user 'inventory_app'@'192.168...'` (or `172...`) | the user was created for `'localhost'`: `DROP USER IF EXISTS 'inventory_app'@'localhost';` then the SQL above. Or the password in `.env.local` differs: `ALTER USER 'inventory_app'@'%' IDENTIFIED BY '<your password>';` |
| `Unknown database 'inventory_db'` | `CREATE DATABASE IF NOT EXISTS inventory_db;` |
| `Communications link failure` / `Connection refused` | MySQL isn't running, or not on `localhost:3306`: start the container, or set `INVENTORY_DB_HOST` / `INVENTORY_DB_PORT` in `.env.local` |
| `INVENTORY_DB_PASSWORD not set` (from `start.sh`) | `.env.local` is missing or doesn't set it: `cp .env.example .env.local` |
| `Port 8082 is used by a non-Java process` | free the port, or set `SERVER_PORT` (then change `INVENTORY_BASE_URL` for order-service too) |
| `../certs/dev/inventory-service.crt not found` (from `start.sh`), or `FileNotFoundException ... certs/dev` | run `./certs/generate-dev-certs.sh` from the repository root |
| `Private key ... does not match` / `Unable to create key store` | the key and certificate come from different runs: `./certs/generate-dev-certs.sh --force` (then restart order-service too: new CA) |

The auth-server needn't be running for this service to start (its keys are fetched on the first token), but it must be
running to get tokens.

## API

| Request | Needs | Answer |
|---|---|---|
| `GET /api/v1/stock?product=Wireless Mouse` | scope `inventory.read` | `200 {"product":"Wireless Mouse","quantity":120}`; unknown product → 404; no `product` → 400 |
| `PUT /api/v1/stock` `{"product":"Wireless Mouse","quantity":50}` | scope `inventory.write` **and** role ADMIN | `200` with the new level; unknown product → 404 |
| `GET /actuator/health` | a client certificate only, no token | `200 {"status":"UP"}` |

Every request needs the TLS client certificate first (see Security): without it there is no HTTP answer at all.

Products are looked up case-insensitively ("wireless mouse" finds "Wireless Mouse"). The demo stock has the products
of order-service's sample orders; **"27-inch Monitor" and "Standing Desk" are sold out** (0), so an order for them
answers 409. No client has `inventory.write` in phase 7, so in the demo, stock is changed with SQL:
```sql
UPDATE inventory_db.stock SET quantity = 5, updated_at = NOW(), updated_by = 'sql' WHERE product_key = 'standing desk';
```

## Security: who may call

Three checks, each answering a different question:

| Layer | Question | Who checks | Refused |
|---|---|---|---|
| TLS handshake | Is this one of our workloads? | Tomcat (`server.ssl.client-auth=need`, trusting only `ca.crt`) | no certificate or another CA: the connection fails, no HTTP answer |
| Workload allow-list | Which workload, and is it allowed here? | [`ClientCertificateFilter`](src/main/java/io/github/debajdutta/inventoryservice/security/ClientCertificateFilter.java): the certificate's CN in `app.mtls.allowed-workloads` | 403 |
| Access token | What may it do? | Spring Security (below) | 401 / 403 |

**Mutual TLS** (RFC 8446, client certificate authentication): both sides prove who they are with a certificate, and
the traffic is encrypted. The CN is trustworthy because only certificates signed by our CA get through the handshake.
The allow-list is `order-service,postman` (`postman` is for trying the API by hand on your machine; leave it out
anywhere else). The certificate tells *which workload* is calling, the token *what it may do*: a stolen token alone
no longer works from a machine without one of our certificates.

Then the token. inventory-service is an OAuth2 **resource server** that trusts one issuer, our auth-server, and only
tokens issued **for it** ([`security/SecurityConfig`](src/main/java/io/github/debajdutta/inventoryservice/security/SecurityConfig.java)):

1. **Signature** with the auth-server's public keys (JWKS, found through its discovery document and cached).
2. **Issuer and expiry**: `iss` must be `http://localhost:9000`; `exp` / `nbf` valid (60 s clock skew).
3. **Audience**: `aud` must contain `inventory-service`. The auth-server sets it from the scope (`inventory.*` →
   `inventory-service`), so **a user's token for order-service is refused here (401)**, and order-service's inventory
   token is refused at order-service. Without this check, every token the auth-server signs would work everywhere: a
   token stolen from one API could be replayed against all of them (RFC 9068 section 4; the "confused deputy").
4. **Rights**: `scope` → `SCOPE_...`, `roles` → `ROLE_...`
   ([`InventoryTokenAuthorities`](src/main/java/io/github/debajdutta/inventoryservice/security/InventoryTokenAuthorities.java)),
   then the rules in the table above. Anything not listed is denied.

**Certificates:** PEM files through a Spring Boot SSL bundle (`spring.ssl.bundle.pem.inventory-server`), no keystore
passwords. `reload-on-update=true`: a renewed certificate is picked up without a restart. `/actuator/health` turns
`OUT_OF_SERVICE` if the certificate has expired and lists those expiring within 30 days
(`management.health.ssl.certificate-validity-warning-threshold`).

**Least privilege:** order-service's client is registered with `inventory.read` only. It can look stock up but not
change it: its token on `PUT /stock` gets 403, and asking the auth-server for `inventory.write` gets `invalid_scope`.

**Defence in depth:** order-service decides whether the *user* may create an order (scopes, roles, regions);
inventory-service still checks every call itself. Nothing here trusts "it came from inside the network" (zero trust,
NIST SP 800-207).

| Answer | When |
|---|---|
| TLS handshake error, no HTTP response | no client certificate, or one from another CA |
| 403 "This workload is not allowed..." | a certificate from our CA, but its CN isn't in `app.mtls.allowed-workloads` |
| 401 + `WWW-Authenticate: Bearer error="invalid_token"` | no token, bad signature, expired, another issuer, **wrong audience** |
| 403 | valid token, but the scope or role doesn't cover the request |

Both as Problem Details JSON, like every other error.

## Try it (Postman)

**First, give Postman a certificate** (mutual TLS: without it every request fails with a TLS error). In Postman
**Settings → Certificates**:
- **CA certificates**: turn on, select `certs/dev/ca.crt` (so Postman trusts inventory-service's certificate);
- **Client certificates → Add certificate**: host `localhost`, port `8082`, CRT file `certs/dev/postman.crt`, KEY
  file `certs/dev/postman.key`, no passphrase.

Then import [`postman/`](postman/) (collection + environment "inventory-service local", base URL
`https://localhost:8082`), start the auth-server and this service, and run the collection top to bottom:

| Request | Shows |
|---|---|
| Token for order-service | Client Credentials as order-service does it: `sub = order-service`, scope `inventory.read`, `aud = ["inventory-service"]` |
| Stock of a product → 200 | what order-service asks before creating an order |
| Change stock → 403 | least privilege: a valid token, not allowed |
| order-service may not ask for inventory.write → 400 | the auth-server refuses scopes a client isn't registered for |
| A token for order-service's API → 401 | the audience check: a valid token from the same issuer, issued for another API |

The access log shows `workload=postman client=order-service`: the certificate is Postman's, the token
order-service's (the token isn't bound to the certificate: see "Not here (yet)").

**The handshake with curl** (from the repository root):
```bash
# No client certificate: refused during the TLS handshake (e.g. "alert certificate required"), no HTTP status
curl --cacert certs/dev/ca.crt https://localhost:8082/actuator/health
# With the postman certificate: {"status":"UP"} (health needs no token)
curl --cacert certs/dev/ca.crt --cert certs/dev/postman.crt --key certs/dev/postman.key https://localhost:8082/actuator/health
```

The client secret in the environment is the demo default (`order-service-secret`); if you changed
`APP_ORDER_SERVICE_CLIENT_SECRET`, change it there too. Never paste real tokens into screenshots or chats.

## Logging

One access line per request (logger `io.github.debajdutta.inventoryservice.access`), after it was handled:
```
INFO ... GET /api/v1/stock -> 200 (14 ms) workload=order-service client=order-service sub=order-service scopes=[inventory.read] roles=[]
INFO ... GET /api/v1/stock -> 401 (3 ms) workload=order-service client=- reason="An error occurred while attempting to decode the Jwt: ..."
WARN ... Client certificate not allowed: workload=reporting-service path=/api/v1/stock -> 403
```
- **Identifiers, not data:** the path (never the query string: `?product=...` is input), the status, the duration,
  the calling workload (the client certificate's CN), and who called by `client_id` / `sub`. Never the token,
  certificate contents or request bodies.
- **Refused handshakes don't reach the application** (no certificate, another CA): they happen in Tomcat before any
  request exists. To see them while debugging, raise `logging.level.org.apache.tomcat.util.net=DEBUG`, or start with
  `-Djavax.net.debug=ssl:handshake` (very verbose, local only).
- **Log injection safe:** every value from a token or request goes through `security/LogSafe` (control characters →
  `_`, length capped).
- The product name may appear in DEBUG and change lines (`Stock of Desk Lamp set to 7 by stock-admin`): it is catalog
  data, not personal data.

## Tests

`./mvnw test` (H2, no MySQL, no auth-server, no `certs/dev/`: test certificates are created in memory by
`support/TestPki`, so no private key is committed; `support/TestCertificates` points the app's SSL bundle at them):
- `MtlsHandshakeTests`: **the whole path over real HTTPS** with **really signed** tokens checked by our validator:
  order-service's certificate + token → 200; a token for another API → 401; no read scope → 403; no client
  certificate → handshake refused; a certificate from another CA → handshake refused; our CA but workload
  `reporting-service` → 403 + WARN; the access log names workload and client.
- `StockApiTests` (MockMvc, the certificate passed as `x509()`): read, sold out, unknown → 404, missing parameter →
  400, no token → 401, wrong scope → 403, order-service changing stock → 403, write scope without ADMIN → 403, ADMIN
  with write scope → 200, health without token, a valid token without certificate → 403, a workload not on the list → 403.
- `TokenValidatorTests`: the audience, issuer and expiry checks behind the signature (a token for order-service fails).
- `StockSeederTests`: demo stock created once; two products sold out.
- `AccessLogTests`: path, workload and client logged, the query string not; the 401 reason logged; a workload that
  isn't allowed logged.

## Design choices

**Package by feature, not by layer.** All stock code is in one package, `stock/` (controller, repository, seeder,
records, error handler), next to `security/`. There are no `controller/`, `service/` or `repository/` folders.
- It is one small feature (about 7 classes). Layer folders would add structure with nothing in it.
- It's the same rule as order-service: feature packages at the top (`order/`, `security/`, `inventory/`, ...), and
  layer subpackages only inside a feature big enough to need them (order-service's `order/`, about 30 classes).
- A change to stock touches files that sit together.

**Package-private classes.** `StockRepository`, `StockController`, `StockSeeder` and `StockExceptionHandler` are not
`public`: nothing outside `stock/` can call the repository directly. The compiler enforces the boundary. With layer
packages the repository has to be `public` so the service package can reach it, and then every package can.

**No service layer (yet).** The controller calls the repository directly, because there is no business logic: only
"find" and "set". A `StockService` would only pass calls through. When real rules arrive (reserving stock and releasing
it, limits, auditing), a `StockService` is added inside `stock/`; because the repository is package-private, nothing
outside the package changes.

**`JdbcClient`, not JPA or a Spring Data repository interface.**
- `JdbcClient` (Spring Framework 6.1+, auto-configured by Spring Boot) is the fluent API on top of `JdbcTemplate` /
  `NamedParameterJdbcTemplate`: named parameters (`:key`) and `.optional()` / `.single()` instead of positional `?`
  and `EmptyResultDataAccessException` handling. Same engine, less ceremony.
- One table, no relationships, a handful of queries: JPA's entities, persistence context and dirty checking would add
  complexity for no benefit (the auth-server uses plain JDBC for the same reason).
- A Spring Data interface would need an entity with `@Id` and custom `@Query` methods for the case-insensitive key and
  the update that also records `updated_by`: mostly custom queries anyway.
- **Security reviewability:** the SQL is visible in one file, and every value is visibly a bound parameter, never
  concatenated. A reviewer can confirm "no SQL injection" by reading `StockRepository`, without trusting generated SQL.

**Workload identity from the certificate, checked by a small filter, not `http.x509()`.** Spring Security's
`x509()` turns the certificate into the request's `Authentication`, which would compete with the JWT. Here both are
needed: the certificate says which workload is calling, the token what it may do. So `ClientCertificateFilter` reads
the CN (with Spring Security's `SubjectX500PrincipalExtractor`), checks the allow-list and leaves authentication to
the token. Service meshes use the SAN URI (`spiffe://...`) as the workload ID; our certificates carry one too, ready for
that.

**When to change these choices:** several related tables or a real domain model → Spring Data JDBC or JPA; business
rules → a service class inside `stock/`; a second feature → a second feature package (and layer subpackages only
inside a feature that grows large).

## Not here (yet)

- **Certificate-bound tokens** (RFC 8705): a token that only works together with the certificate it was issued for.
  Today a stolen token still needs one of our certificates, but any of them. Planned with `private_key_jwt` in the
  side track "no more client secrets" (root README, Roadmap).
- **Automatic certificate issuing and rotation**: here a script and `reload-on-update`; in production the
  organisation's PKI or a service mesh (short-lived certificates, rotated without anyone touching files).
- **Reserving stock**: order-service only checks; two orders for the last unit can both pass (check-then-act). A
  reservation (decrement, then release if the order fails) needs a write scope and compensation.
- **Stock changes through the API**: no client has `inventory.write`; an admin tool would be the place for it.
