# Takaar — Single-Warehouse Inventory & Stock Opname API

**Takaar** is a backend-only Java 21 + Spring Boot inventory service focused on **correct stock accounting**: zero overselling under concurrency, a database-enforced append-only ledger, retry-safe idempotent writes, atomic stock opname adjustments, and aligned vector barcode/QR label PDFs.

![Sample 30-label A4 Code 128 sheet preview](docs/label-sheet-preview.png)

## Scope

**Built:**
- Item master data (create, update, soft deactivate/reactivate) with JSON-diff audit trail (`item_audit`).
- Stock `IN`, `OUT`, and `ADJUSTMENT` movements with required `Idempotency-Key` and an append-only ledger (`stock_movements`).
- Low-stock alerts: live list (`GET /api/v1/alerts/low-stock`) plus alert event history with idempotent acknowledgement.
- Stock opname sessions: open, record/overwrite physical counts, dry-run variance preview, atomic completion with full rollback on conflict, and cancel.
- Printable A4 label sheets (Code 128 barcode or QR) rendered as crisp vector PDFs with configurable geometry and `startPosition` offset.
- Stateless HS256 JWT authentication with `ADMIN`, `STAFF`, and `VIEWER` roles, RFC 9457 `application/problem+json` errors, OpenAPI/Swagger UI, Flyway migrations, multi-stage non-root Docker image, and GitHub Actions CI.

**Deliberately deferred (Next steps):**
- Multiple warehouses or bin locations, lot/batch/serial tracking and expiry dates, purchase orders, pricing/valuation, fractional quantities, hardware scanner integrations, frontend UI, email/WhatsApp notifications, BI reports, message brokers, caching servers, SSO/OIDC, refresh tokens, and metrics stacks.

## Quickstart (Docker Compose)

```bash
cp .env.example .env
docker compose up --build -d
curl -s http://localhost:8080/actuator/health
./scripts/smoke.sh
```

Swagger UI is available at `http://localhost:8080/swagger-ui.html` (use **Authorize** with the Bearer token returned by `POST /api/v1/auth/login`). See [docs/API.md](docs/API.md) for the full endpoint reference.

## Architecture & Layering

```mermaid
flowchart LR
    Client["HTTP Client / Swagger UI"] --> Web["web (Controllers, DTOs, ApiExceptionHandler, RequestIdFilter)"]
    Web --> Service["service (Item, Movement, Alert, Opname, Label, Auth)"]
    Service --> Repo["repository (JPA Entities + StockWriteRepository / StockQueryRepository)"]
    Service --> Domain["domain (Pure Java Rules, Value Objects, LabelLayout)"]
    Service --> Pdf["pdf (LabelPdfRenderer + BarcodeMatrixFactory)"]
    Repo --> PG[("PostgreSQL 16 (Flyway V1 + Triggers + CHECKs)")]
```

Layering rules (enforced by ArchUnit in `ArchitectureTest`):
- `domain` has **zero** imports from `org.springframework`, `jakarta.persistence`, or `java.sql`, and **zero** mutable static state.
- `web` never accesses `repository` directly; services map JPA entities to immutable DTO records.
- `items.quantity` is mapped read-only in JPA (`insertable = false, updatable = false`); only `StockWriteRepository` mutates stock.

## Key Design Decisions

- **Ledger + cached balance (D3, D15):** `stock_movements` is the append-only source of truth (protected by PostgreSQL triggers blocking `UPDATE`, `DELETE`, and `TRUNCATE`). `items.quantity` is a cached balance maintained strictly by the SQL write path so `items.quantity = SUM(delta)` always holds.
- **No oversell under concurrency (B.2):** Stock deductions execute a single conditional `UPDATE items SET quantity = quantity + :delta WHERE id = :itemId AND active AND quantity + :delta >= 0 RETURNING ...`. PostgreSQL's row lock serializes competing writers on the same item without read-modify-write races.
- **Retry-safe idempotency (D5, D16):** `POST /api/v1/items/{id}/movements` requires `Idempotency-Key` (8–100 chars) and hashes the canonical request with SHA-256 (`Idempotency.requestHash`). Replays return `200` with `Idempotency-Replayed: true`; key reuse with a different payload returns `409 IDEMPOTENCY_KEY_REUSED`. On a concurrent duplicate insert race, the losing transaction rolls back completely and replays in a fresh transaction.
- **Honest stock opname (D6):** Counting snapshots `system_qty` at count time. Completion applies `variance = counted_qty - system_qty` to the **current** balance so sales or receipts during counting are preserved. If any adjustment would make stock negative (or an item was deactivated), the entire completion rolls back with `409 OPNAME_CONFLICT` and the session stays `OPEN`.
- **Alerts without spam (D7):** An alert event opens only when a movement crosses downward through `reorder_level` (`before > level && after <= level`), capped at one open alert per item by a partial unique index.

## Correctness Evidence

- **Local unit, WebMvc, PDF & ArchUnit suite (`./mvnw -B test spotless:check`):** **111 tests passed**, 0 compiler warnings (`-Xlint:all`), 103 files clean in Spotless.
  - 60 pure domain tests (including a 1,000-sequence random movement property test in `StockRulesTest`).
  - 20-endpoint × 4-role table-driven authorization matrix + expired/forged/`alg:none` JWT rejection (`SecurityAuthorizationMatrixTest`, `JwtServiceTest`).
  - 20/20 Code 128 and 20/20 QR decode round trips from 300 DPI rendered PDF pages, plus 500-label CODE128 generation in **1,230 ms** (`94,707 bytes`, 21 A4 pages) (`LabelPdfRendererTest`).
- **PostgreSQL integration & concurrency suite (`./mvnw -B verify`, requires Docker):** 19 Testcontainers PostgreSQL 16 integration tests including 40 parallel `OUT` requests on stock 10 (`noOversellUnderConcurrency`), 20 concurrent identical idempotency keys (`concurrentSameKeyAppliesExactlyOnce`), 12-thread mixed workload, concurrent opname complete + sale, JPA read-only `quantity` check, and `EXPLAIN` index scan verification.
- **SQL invariant check:** Run `psql "$DATABASE_URL" -f scripts/check-invariants.sql` at any time to verify `items.quantity = SUM(delta)` and the unbroken `balance_after` chain.

## Running Tests

```bash
# Unit, WebMvc, PDF decode round-trip, ArchUnit, and Spotless formatting checks (no Docker required)
./mvnw -B test spotless:check

# Full verification including Testcontainers PostgreSQL 16 integration & concurrency tests (Docker required)
./mvnw -B verify
```

## Deployment Notes & Honest Limits

- Designed for free-tier deployment on **Koyeb** (512 MB RAM, 0.1 vCPU via `Dockerfile`) and **Neon** (free PostgreSQL, suspends after 5 minutes idle).
- HikariCP (`maximum-pool-size: 5`, `connection-timeout: 30s`), Tomcat (`max: 32`), Flyway (`connect-retries: 10`), and container JVM flags (`-XX:MaxRAMPercentage=65 -XX:+UseSerialGC -Xss256k`) are configured for low memory and cold starts.
- **Current status:** Local verification ran without Docker, so 512 MB container RSS profiling, Neon cold-start timing, physical 100%-scale label printing, and live cloud deployment remain pending (tracked in [docs/QA.md](docs/QA.md)).
- **Data retention note:** `stock_movements` is append-only and never pruned; on Neon's 1 GB free tier, plan for archiving/tier upgrades if movement volume approaches millions of rows.

## Documentation

- [API Reference](docs/API.md)
- [Architecture & Design Decisions](docs/DECISIONS.md)
- [Case Study (STAR)](docs/CASE_STUDY.md)
- [QA & Verification Report](docs/QA.md)
- [External Sources & Standards](docs/SOURCES.md)

## License

[MIT](LICENSE)
