# Quality Assurance & Verification Report

## 1. Local Build & Test Measurements (2026-11-28)

- **Environment:** Windows 11, Eclipse Temurin JDK `21.0.13.1`, Maven Wrapper `3.3.4` (Apache Maven `3.9.16`).
- **Compiler & Formatter:** `javac --release 21 -Xlint:all -Xlint:-processing` -> **0 warnings**; Spotless `3.12.0` -> **103/103 Java files clean**.
- **Unit, WebMvc, PDF & ArchUnit suite (`./mvnw -B test spotless:check`):** **111 tests passed, 0 failures, 0 errors, 0 skipped**.
- **Spring Boot executable JAR & layer extraction (`jarmode=tools`):** Verified 4 layers (`dependencies`, `spring-boot-loader`, `snapshot-dependencies`, `application`).

### Label PDF Measurements (`LabelPdfRendererTest`)
- **500-label CODE128 batch:** `21` A4 pages generated in **`1,230 ms`** (budget: `< 3,000 ms`), output size **`94,707 bytes`** (~92.5 KB, pure vector rectangles).
- **Decode round trip (300 DPI PDFBox -> ZXing `MultiFormatReader`):** **20/20** random Code 128 SKUs and **20/20** random QR SKUs decoded back to exact original SKUs.
- **Visual inspection:** Rendered 30-label Code 128 sheet page 1 at 150 DPI to [label-sheet-preview.png](label-sheet-preview.png) and confirmed 3×8 alignment, margins, 10-module quiet zones, `é` accents, `…` truncation, and `[INACTIVE]` badge.
- **Physical 100%-scale print test:** **Not yet performed** (requires printing on physical A4 3×8 label stock and verifying against `LABEL_*` properties).

### Container, Neon & Live Deployment Drills (Pending Docker / Cloud Credentials)
Docker is not installed on this local machine, so the following checks are implemented in code/scripts and ready to run in GitHub Actions (`.github/workflows/ci.yml`) or on a Docker-enabled host:
- **Testcontainers PostgreSQL `*IT` suite (19 integration tests):** `ApplicationContextIT` (2), `StockWriteContractIT` (14, including 40-thread oversell, 20-thread duplicate idempotency key, mixed 12-thread workload, JPA read-only quantity, `EXPLAIN` index scan), `CoreApiIT` (2), `OpnameApiIT` (3, including concurrent complete + sale).
- **10-run concurrency loop:** `for i in $(seq 1 10); do ./mvnw -B failsafe:integration-test -Dit.test=StockWriteContractIT#noOversellUnderConcurrency+concurrentSameKeyAppliesExactlyOnce+mixedConcurrentWorkloadKeepsLedgerConsistent; done`
- **512 MB / 0.1 vCPU container profiling:** `docker build -t takar:local . && docker run --rm --memory=512m --cpus=0.1 -e JWT_SECRET=... -e SPRING_DATASOURCE_URL=... takar:local` (record startup time, idle RSS, RSS during 500-label PDF).
- **Neon cold start & resilience drills:** Run `scripts/smoke.sh` and `psql "$DATABASE_URL" -f scripts/check-invariants.sql` against the deployed Koyeb + Neon instance after >5 min idle.

---

## 2. Appendix E — Edge-Case & Failure Checklist

| Category | Check | Status / Evidence |
|---|---|---|
| **Domain** | SKU normalization & rejection edges | `SkuTest` (12 tests) — PASS |
| **Domain** | Quantity 0, negative, `Integer.MIN_VALUE`, `Integer.MAX_VALUE` | `MovementTypeTest` (9 tests), `StockRulesTest` — PASS |
| **Domain** | Overflow on IN | `StockRulesTest.applyOverflow` — PASS |
| **Domain** | Adjustments that exactly hit zero | `StockRulesTest.applyBasics`, `StockRulesTest.randomMovementSequences...` — PASS |
| **Domain** | Opname lines with no variance / missing item | `OpnamePlannerTest` (5 tests) — PASS |
| **Concurrency** | N parallel OUTs on limited stock (40 on stock 10) | `StockWriteContractIT.noOversellUnderConcurrency` — ready (needs Docker/CI) |
| **Concurrency** | Parallel IN + OUT on same item (12 threads) | `StockWriteContractIT.mixedConcurrentWorkloadKeepsLedgerConsistent` — ready (needs Docker/CI) |
| **Concurrency** | Same idempotency key in parallel (20 threads) | `StockWriteContractIT.concurrentSameKeyAppliesExactlyOnce` + `MovementServiceTest` — unit PASS, IT needs Docker/CI |
| **Concurrency** | Two clients opening opname session at once | Enforced by DB partial unique index `opname_one_open_idx`; `StockWriteContractIT.opnameSessionRules` — ready (needs Docker/CI) |
| **Concurrency** | Complete + sale at the same time | `OpnameApiIT.concurrentCompleteAndSaleNeverCorruptLedger` — ready (needs Docker/CI) |
| **Concurrency** | Acknowledge an alert twice | `CoreApiIT.fullItemMovementAuditAndAlertLifecycleWorksEndToEnd` (`COALESCE` SQL) — ready (needs Docker/CI) |
| **Concurrency** | Deactivate while movement in flight | Guarded by `WHERE id = :itemId AND active` row lock in `StockWriteRepository` |
| **Idempotency** | Replay returns identical body (`200` + `Idempotency-Replayed: true`) | `InventoryWebMvcTest.movementCreateAndReplay...` (PASS), `CoreApiIT` (needs Docker/CI) |
| **Idempotency** | Different body with same key -> `409 IDEMPOTENCY_KEY_REUSED` | `InventoryWebMvcTest.idempotencyConflict...` (PASS), `StockWriteContractIT` (needs Docker/CI) |
| **Idempotency** | Key too short/long | `InventoryWebMvcTest.shortIdempotencyKeyReturns422` — PASS |
| **Idempotency** | Key reused across different items | `IdempotencyTest.hashIsStableAndSensitive` (`itemId` included in SHA-256 hash) — PASS |
| **Idempotency** | Replay after item deactivated | `StockWriteRepository.applyInCurrentTransaction` checks `idempotency_key` before `UPDATE items`, so valid replay still returns original result |
| **Ledger/Audit** | `UPDATE`/`DELETE`/`TRUNCATE` rejected on `stock_movements` | DB triggers in `V1__init.sql`; `StockWriteContractIT.ledgerIsAppendOnly` — ready (needs Docker/CI) |
| **Ledger/Audit** | `balance_after` chain unbroken & `quantity == SUM(delta)` | `LedgerAssertions.assertLedgerConsistent` + `scripts/check-invariants.sql` |
| **Ledger/Audit** | Master-data changes audited with actor | `CoreApiIT` + `ItemService` (`CREATE`/`UPDATE`/`DEACTIVATE`/`REACTIVATE`) |
| **Ledger/Audit** | Actor cannot be spoofed in request body | `InventoryWebMvcTest.createItemRejectsUnknownJsonField` (`fail-on-unknown-properties=true`) + `CurrentActor` reads JWT `sub` — PASS |
| **Opname** | Count inactive item / recount overwrites / cancel / complete twice | `StockWriteContractIT`, `OpnameApiIT`, `OpnameWebMvcTest` — WebMvc PASS, IT needs Docker/CI |
| **Opname** | Preview equals completion / partial opname | `OpnameApiIT.previewMatchesCompletionAndDoubleCompleteIsRejected` — ready (needs Docker/CI) |
| **Alerts** | Crossing onto level, jumping below, restock, level 0 | `StockRulesTest.lowStockBoundaries` (PASS), `StockWriteContractIT.lowStockAlert...` (needs Docker/CI) |
| **Alerts** | `PATCH` reorder level behavior | Documented in `DECISIONS.md` (does not retroactively open alert event; live `/alerts/low-stock` reflects immediately) |
| **Labels** | Copies × items > 500 -> `422 LABEL_LIMIT_EXCEEDED` | `LabelWebMvcTest.labelLimitExceeded...` — PASS |
| **Labels** | `startPosition` offset, non-ASCII/long names, inactive items | `LabelPdfRendererTest.pageCountAndStartPositionOffset...` — PASS |
| **Labels** | Non-Code-128 SKU rejected | `LabelPdfRendererTest.rejectsNonCode128Sku` + `Code128Test` — PASS |
| **Labels** | Decode round trip (both symbologies) | `LabelPdfRendererTest.roundTripDecodes20RandomSkusForCode128AndQr` (20/20 each) — PASS |
| **API/Security** | No / expired / forged / `alg:none` token -> `401` | `JwtServiceTest` + `SecurityAuthorizationMatrixTest` — PASS |
| **API/Security** | Every endpoint × every role | `SecurityAuthorizationMatrixTest` (20 endpoints × 4 roles) + `LabelWebMvcTest` — PASS |
| **API/Security** | Malformed JSON, unknown field, wrong content type, bad cursor, 500 no leak | `InventoryWebMvcTest` — PASS |
| **API/Security** | SQL metacharacters in `q` | Parameterized `JdbcClient` + `escapeLike` in `StockQueryRepository` |
| **API/Security** | CORS preflight allowed vs disallowed | `SecurityAuthorizationMatrixTest.securityHeadersAndCorsAllowlistAreEnforced` — PASS |
| **Ops** | Missing/short `JWT_SECRET` fails startup | `JwtServiceTest.failsFastWhenSecretMissingOrTooShort` — PASS |
| **Ops** | Non-UTF8 database fails startup | `DatabaseEncodingCheckTest.failsLoudlyWhenServerEncodingIsNotUtf8` — PASS |
| **Ops** | DB suspended at startup / container killed mid-tx / 512 MB OOM | Configured (`flyway.connect-retries=10`, Hikari timeouts, JVM flags); live drill pending Docker/Neon/Koyeb |
