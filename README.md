# inventory-api

REST API for single-organisation inventory management: catalog, stock across warehouses,
purchasing, sales, cycle counts, reporting, an audit trail and outgoing webhooks. It is
its own identity provider - email/password login, no external auth server.

The web client is [**inventory-front**](https://github.com/juanmadev5/inventory-front).

![The web client showing stock levels served by this API](https://raw.githubusercontent.com/juanmadev5/inventory-front/main/docs/screenshots/stock-levels.png)

## Features

Every area is specified contract-first under [docs/specs/](docs/specs/00-domain-overview.md)
(a `requirements.md` plus an `openapi.yaml`) before its code is written.

| Area | What it covers | Spec |
|---|---|---|
| **Catalog and stock** | Categories, products (unique SKU, unit of measure), warehouses, stock levels with on-hand / reserved / available | [01](docs/specs/01-catalog-and-stock/requirements.md) |
| **Stock movements** | Immutable, append-only ledger; receipts, shipments, adjustments and transfers between warehouses | [02](docs/specs/02-stock-movements/requirements.md) |
| **Purchasing** | Suppliers; purchase orders from draft to placed to received, line by line | [03](docs/specs/03-suppliers-and-purchase-orders/requirements.md) |
| **Low-stock alerts** | Reorder thresholds per product and warehouse; an alert is any stock level at or below its threshold, computed on read | [04](docs/specs/04-low-stock-alerts/requirements.md) |
| **Roles and permissions** | `STAFF` < `MANAGER` < `ADMIN`, enforced on every endpoint | [06](docs/specs/06-roles-and-permissions/requirements.md) |
| **Audit trail** | Who changed what and when, for every create and update | [07](docs/specs/07-audit-trail/requirements.md) |
| **Sales** | Customers; sales orders that reserve stock on confirmation and ship line by line | [08](docs/specs/08-sales-orders-and-customers/requirements.md) |
| **Cycle counts** | Full or partial counts per warehouse; approval posts the differences as adjustments | [09](docs/specs/09-cycle-counts/requirements.md) |
| **Reporting** | Inventory valuation, stock movement summary, stock aging | [10](docs/specs/10-reporting/requirements.md) |
| **User management** | Admins create users, change roles, deactivate and reactivate them | [11](docs/specs/11-user-management/requirements.md) |
| **Bulk import/export** | Products as CSV, validated row by row | [12](docs/specs/12-catalog-bulk-import-export/requirements.md) |
| **Webhooks** | HMAC-SHA256 signed events delivered from a transactional outbox, with retries | [14](docs/specs/14-webhooks/requirements.md) |
| **Reference-data caching** | Products, warehouses and categories cached in Redis, evicted on write | [15](docs/specs/15-reference-data-caching/requirements.md) |
| **Session refresh** | 15-minute access tokens plus a rotating `HttpOnly` refresh token cookie | [16](docs/specs/16-session-refresh/requirements.md) |

Also built in: rate limiting on login and on every authenticated endpoint, Problem Details
(`application/problem+json`) error responses, a correlation id on every request and log
line, CORS for the web client, and Swagger UI.

## Stack

- **Spring Boot 4.1** on **Java 25**, Maven multi-module with Clean Architecture
  layers (`domain`, `application`, `infrastructure`, `api`) enforced by the build
- **PostgreSQL**, migrated with Flyway
- **Redis** for the reference-data cache and the rate limiters' counters
- **Self-issued JWT** (HMAC-SHA256) validated by Spring Security's resource server - see
  [docs/security.md](docs/security.md)
- JUnit 5 and Testcontainers for tests, Checkstyle for static analysis

## Getting started

**Prerequisites:** JDK 25, Docker, and the shared
[`local-infrastructure`](https://github.com/juanmadev5/local-infrastructure) Docker Compose stack running
(PostgreSQL and Redis - this project does not bring up its own). Maven comes bundled as
`./mvnw`.

1. Start `local-infrastructure` (see its own README).
2. One time only: create this project's role and database in the shared Postgres (never
   reuse the shared `admin` superuser):
   ```sql
   CREATE ROLE inventory WITH LOGIN PASSWORD '<pick a local password>';
   CREATE DATABASE inventory OWNER inventory;
   ```
3. Copy [`.env.example`](.env.example) to `.env` and set at least:
   - `POSTGRES_PASSWORD` - the password from step 2
   - `JWT_SECRET` - any long random string
   - `APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD` - the first admin, created on first boot
   - `CORS_ALLOWED_ORIGINS=http://localhost:5173` - if you will use the web client

   Every other variable has a working default. **Any non-local run (production, staging,
   Docker, CI) must set its own `JWT_SECRET`** - see [docs/security.md](docs/security.md).
4. The app reads environment variables, not `.env` itself, so load it into your shell:
   ```sh
   set -a; source .env; set +a
   ```
5. Run it (`api` is the only runnable module):
   ```sh
   ./mvnw spring-boot:run -pl api -Dspring-boot.run.profiles=dev
   ```
6. Log in as the bootstrap admin:
   ```sh
   curl -X POST localhost:8081/api/v1/auth/login \
     -H 'Content-Type: application/json' \
     -d "{\"email\":\"$APP_ADMIN_EMAIL\",\"password\":\"$APP_ADMIN_PASSWORD\"}"
   ```
   The response carries a bearer `accessToken`. That admin then creates everyone else
   through `POST /api/v1/users`.

| | URL |
|---|---|
| Swagger UI | <http://localhost:8081/swagger-ui.html> |
| OpenAPI document | <http://localhost:8081/v3/api-docs> |
| Health check | <http://localhost:8081/actuator/health> |

## Configuration

Every variable the app reads is listed, with its default and what it does, in
[`.env.example`](.env.example): database and Redis, JWT and sessions, the bootstrap admin,
rate limits, CORS, the webhook dispatcher and cache TTLs. Real values live only in your
own `.env`, which is gitignored and never committed.

## Commands

From the repo root (they act on all four modules):

| Command | Purpose |
|---|---|
| `./mvnw compile` | Compile everything |
| `./mvnw checkstyle:check` | Static analysis - must pass before any change is done |
| `./mvnw test` | Run every test (see below) |
| `./mvnw install -DskipTests` | Install the modules locally - needed once after cloning, or after changing a module's `pom.xml` |
| `./mvnw spring-boot:run -pl api -Dspring-boot.run.profiles=dev` | Run the app |

`./mvnw test` needs Docker, because the integration tests start their own Postgres with
Testcontainers, and `local-infrastructure` running, because the rate-limit and cache tests
use its Redis. The `dev`-profile smoke test (`InventoryApiApplicationTests`) also needs the
`inventory` database from step 2 and `.env` loaded. See
[docs/conventions/testing.md](docs/conventions/testing.md).

## Docker

The multi-stage [`Dockerfile`](Dockerfile) builds the whole Maven reactor and ships only
the `api` jar in a slim runtime image, running as a non-root user:

```sh
docker build -t inventory-api .
docker run --rm -p 8081:8081 \
  -e POSTGRES_HOST=host.docker.internal -e POSTGRES_PASSWORD=<your password> \
  -e REDIS_HOST=host.docker.internal \
  -e JWT_SECRET=<a long random secret> \
  -e APP_ADMIN_EMAIL=admin@example.com -e APP_ADMIN_PASSWORD=<a strong password> \
  inventory-api
```

A `docker-compose.yml` that runs this service together with others (the web client, etc.)
belongs at the `inventory-system` root, not here: each service only defines its own
`Dockerfile` - see [docs/conventions/data-and-infra.md](docs/conventions/data-and-infra.md).

## Project structure

```
inventory-api/
  domain/           business entities, value objects, repository interfaces
  application/      use cases and application-owned contracts - no JPA or web dependency
  infrastructure/   Spring Data JPA, Redis, Flyway migrations
  api/              controllers, security, configuration - the only runnable module
  docs/             conventions, security design and the feature specs
```

## Contributing

Start with [AGENTS.md](AGENTS.md): it lists what to read first and how a feature goes from
spec to code. Conventions live in [docs/conventions/](docs/conventions/); git rules in
[docs/conventions/git.md](docs/conventions/git.md) - work branches off `dev` and comes
back through a pull request.
