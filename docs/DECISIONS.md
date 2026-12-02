# Architecture & Design Decisions

This document records architectural decisions, resolved library versions, external hosting facts, and deliberate trade-offs for **Takaar**.

## Decision Log

| # | Topic | Decision |
|---|---|---|
| D0 | Language for API & Docs | **User override:** All API error messages (`title`/`detail`), OpenAPI summaries/descriptions, code, commits, and documentation are in **English** (instead of Indonesian). |
| D1 | Language & Framework | Java 21 (LTS) + Spring Boot 3.x. |
| D2 | Layering | Package by layer under `dev.takar.inventory`: `web` (controllers, request/response DTO records, exception handler) -> `service` (use cases, `@Transactional`) -> `repository` (JPA repositories + SQL write path) -> `domain` (pure rules; **no Spring, JPA, or SQL imports**) plus `config`, `security`, `pdf`. Controllers never touch repositories; services never return JPA entities to controllers. |
| D3 | Ledger + Cached Balance | `items.quantity` is a cached balance updated only by the stock write path; `stock_movements` is the append-only truth. Invariant: `items.quantity = SUM(delta)` and `balance_after` forms an unbroken chain per item. New items start at `0`; opening stock is an explicit `IN` movement. |
| D4 | Quantities | Integers only (`int` / `integer`). Unit is a display label (`pcs`, `box`). Fractional units and conversions are out of scope. All arithmetic goes through `StockRules.apply` (overflow-safe). |
| D5 | Idempotency | `Idempotency-Key` header is required on `POST .../movements` (8-100 chars). Same key + same request fingerprint replays the original result with `200` and `Idempotency-Replayed: true` (first call is `201`). Same key + different fingerprint returns `409 IDEMPOTENCY_KEY_REUSED`. Concurrent duplicates apply exactly once. |
| D6 | Opname Semantics | One `OPEN` session at a time (DB-enforced). `PUT counts/{itemId}` records `counted_qty` and snapshots the current balance as `system_qty` (re-counting re-snapshots). Variance = `counted_qty - system_qty` at count time, applied to the current balance on completion as `OPNAME_ADJUSTMENT` so movements during counting are preserved. Any impossible adjustment rolls back the entire completion with `409 OPNAME_CONFLICT`, keeping the session `OPEN`. Partial opname is allowed; uncounted items remain untouched. |
| D7 | Low Stock | `reorder_level >= 0` per item. An alert opens only when a movement crosses down: `before > level && after <= level`. One open alert per item (partial unique index). Acknowledging closes it; the next crossing opens a new one. `GET /alerts/low-stock` is the live list (`quantity <= reorder_level`, active items). Restocking does not auto-close an open alert. |
| D8 | Audit Trail | Stock: the append-only ledger itself (`actor` from JWT subject, delta, reason, reference, timestamp, `balance_after`). Master data: `item_audit` rows with a JSON diff of changed fields. Items are never hard-deleted; they are deactivated. The database blocks `UPDATE`/`DELETE`/`TRUNCATE` on `stock_movements`. |
| D9 | Labels | `GET /labels/pdf?itemIds=...&copies=...&type=CODE128\|QR&startPosition=...` -> `application/pdf`. Default A4 3x8 grid (`63.5 x 33.9 mm`), configurable via properties. Max 500 labels per request (`422` above). `startPosition` skips used slots. Non-Code-128 SKUs rejected with `422` for `CODE128`. |
| D10 | Pagination | Keyset pagination on `id DESC` with opaque cursor (`Cursor.encode/decode`), `limit` 1-100 (default 50), response `{ "items": [...], "nextCursor": string\|null }`. No `OFFSET`. Invalid cursor -> `422 INVALID_CURSOR`. |
| D11 | Auth | `POST /auth/login` -> short-lived HS256 JWT (60 min, secret from env >= 32 bytes; startup fails if missing/short). Roles: `ADMIN`, `STAFF`, `VIEWER`. Passwords BCrypt. First admin seeded from `BOOTSTRAP_ADMIN_USERNAME` / `BOOTSTRAP_ADMIN_PASSWORD` only if no users exist. Generic `401` on login failure. `actor` always comes from the token. |
| D12 | Time | `timestamptz` in UTC; Java `Instant`; JSON ISO-8601 `Z`. Server clock injected via `java.time.Clock` bean. |
| D13 | Errors | RFC 9457 `application/problem+json` (`ProblemDetail`) with stable `code` (`SCREAMING_SNAKE_CASE`) and optional `errors[]` for validation; `title` and `detail` in English and safe to display. Never leak SQL, class names, or stack traces. |
| D14 | Validation | SKU regex shared by `Sku` (Java) and DB `CHECK`. Bean Validation on all DTOs. Unknown JSON fields rejected (`spring.jackson.deserialization.fail-on-unknown-properties=true`). |
| D15 | Persistence Split | JPA entities for `User`, `Item`, `OpnameSession`. The stock write path uses explicit SQL (`JdbcClient`) inside one `@Transactional` service method. `items.quantity` is read-only in JPA (`@Column(updatable = false)`). |
| D16 | Transactions | `@Transactional` only on service methods. Default `READ COMMITTED`. Concurrent idempotent replay rolls back the transaction and re-reads in a new transaction. |
| D17 | DB Cold Start | Neon free compute suspends after 5 minutes idle. Hikari pool max 5, `connectionTimeout=30s`, `idleTimeout=4m`, `maxLifetime=10m`, `keepaliveTime=2m`; Flyway `connectRetries=10` (3s interval). |
| D18 | JVM on 512 MB Host | Starting JVM flags: `-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -Xss256k`; Tomcat max threads 32; Hikari max pool 5. To be measured and tuned in Phase 8. |
| D19 | Docker | Multi-stage `eclipse-temurin:21-jdk` -> `eclipse-temurin:21-jre`, non-root user (`app`), Spring Boot layered jar extraction (`jarmode=tools`), `HEALTHCHECK` against `/actuator/health`, `PORT` from env. |
| D20 | Testing | Real PostgreSQL via Testcontainers (never H2). Parallel concurrency tests use separate connections with barriers/latches and assert DB state afterwards. |
| D21 | Config | 12-factor via `application.yml` + env vars. `.env.example` committed; `.env` git-ignored. |
| D22 | Observability | SLF4J + request-id/actor MDC filter (Phase 4/6). Actuator exposes only `health` and `info` (`show-details: never`). |
| D23 | Companion Frontend | A separate frontend repository (`takaar-web`, React + TypeScript + Tailwind) is now part of the product ecosystem. Backend API contract (`v1.0.0`) remains completely unchanged; multi-step UI flows (e.g. create item + opening stock) orchestrate existing endpoints client-side. |
| D24 | Dynamic SKU Prefixes & Units | Added Flyway `V2__sku_prefixes_and_units.sql`. `POST /api/v1/items` accepts either manual `sku` or `prefixId` (backward-compatible). Prefix sequence allocation uses a race-free atomic `UPDATE sku_prefixes SET next_number = next_number + 1 WHERE id = :id AND active RETURNING ...` (`next_number` mapped read-only in JPA). Default units (`pcs`, `box`, `pack`, `roll`, `pair`) are seeded in `units` with full `ADMIN` CRUD and soft-deactivate. |
| D25 | Streaming CSV Exports | Added `GET /api/v1/items/export.csv` and `GET /api/v1/movements/export.csv` (all authenticated roles) using `StreamingResponseBody` + JDBC cursor (`fetchSize=500` inside `@Transactional(readOnly=true)`) with a 50,000-row cap and OWASP CSV formula-injection neutralization (`CsvFormatter`). |

## Resolved Versions (Phase 1 — 2026-11-28)

- **Java:** `21.0.13.1` (Eclipse Temurin 21 LTS)
- **Spring Boot:** `3.5.16` (final OSS GA release of the 3.5.x line)
- **Apache Maven:** `3.9.16` (via Maven Wrapper `3.3.4`)
- **Flyway:** `11.7.2` (`flyway-core` + `flyway-database-postgresql`)
- **PostgreSQL JDBC Driver:** `42.7.11`
- **Hibernate ORM:** `6.6.53.Final`
- **Spring Security:** `6.5.11`
- **springdoc-openapi-starter-webmvc-ui:** `2.10.1`
- **Testcontainers:** `1.21.4`
- **ArchUnit (`archunit-junit5`):** `1.5.1`
- **Apache PDFBox:** `3.0.8`
- **ZXing (`core`, test `javase`):** `3.5.4`
- **spotless-maven-plugin:** `3.12.0` (`palantirJavaFormat`)
- **PostgreSQL:** `16` (Docker / Testcontainers)

## External Hosting Facts (Verified 2026-11-28)

- **Koyeb (Free Web Service):** 1 free web service per organization (Frankfurt or Washington, D.C.), 512 MB RAM, 0.1 vCPU, 2 GB SSD. Requires credit card pre-authorization to prevent abuse.
- **Neon (Free PostgreSQL):** 1 GB storage per project, 100 CU-hours/month, compute suspends after 5 minutes idle (cannot be disabled on Free).
- **Fly.io:** No longer offers free plans to new customers; not assumed.
- *(Re-verify all limits at deploy time in Phase 8.)*

## Formatting & Linting

- Compiler: `-Xlint:all -Xlint:-processing` with `<showWarnings>true</showWarnings>` and `<parameters>true</parameters>`.
- **Formatter/Linter:** `spotless-maven-plugin` (`palantirJavaFormat`, unused imports removal, trailing whitespace trimming, final newline) bound to the `verify` phase.

## Phase 4 Implementation Decisions

- **Reorder level update via `PATCH /api/v1/items/{id}`:** Raising `reorderLevel` above current `quantity` does **not** retroactively insert a `low_stock_events` row (alert history strictly records downward stock crossings per D7); however, `GET /api/v1/alerts/low-stock` immediately reflects the updated `reorderLevel`.
- **Alert acknowledgement idempotency:** `POST /api/v1/alerts/{id}/acknowledge` uses `COALESCE(acknowledged_at, now())` and `COALESCE(acknowledged_by, :actor)` so acknowledging an already-acknowledged alert is idempotent and preserves the original acknowledgement metadata.
- **Temporary Phase 4/5 security stub:** Replaced in Phase 6 by the stateless HS256 Nimbus JWT resource server and Appendix A role matrix.

## Phase 6 Security & OpenAPI Decisions

- **Public OpenAPI / Swagger UI:** Enabled by default (`OPENAPI_PUBLIC=true`) for portfolio review and interactive testing via Swagger UI's **Authorize** button; set `OPENAPI_PUBLIC=false` in strict production environments to lock down `/v3/api-docs/**` and `/swagger-ui/**`.
- **Constant-ish login failure:** Unknown usernames run a dummy BCrypt check (`AuthService.DUMMY_BCRYPT_HASH`) before throwing `AuthenticationFailedException` (`401 UNAUTHENTICATED`) so unknown users and wrong passwords behave identically.
- **Fail-fast JWT secret:** `JwtService` validates `JWT_SECRET` >= 32 UTF-8 bytes at bean initialization and refuses startup otherwise; secrets are never logged.

## Phase 7 Label PDF Decisions

- **Inactive items on label sheets:** Allowed, prefixed with `[INACTIVE] ` in the label display name so warehouse staff can still re-label archived stock without confusing it with active stock.
- **Vector rendering & quiet zones:** Barcodes and QR codes are drawn as run-length-merged vector rectangles (zero raster images in memory) with ISO/IEC 15417 (10-module Code 128) and ISO/IEC 18004 (4-module QR) quiet zones.
- **Font coverage:** Uses PDFBox Standard 14 Helvetica (`WinAnsiEncoding`, supporting Latin-1 accents such as `é`, typographic apostrophe `’`, and ellipsis `…`) with safe fallback to `?` for any unsupported Unicode code points.
