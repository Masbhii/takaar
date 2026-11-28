# Case Study — Takaar Inventory API

## Situation
Small warehouses frequently lose track of stock because balances drift under concurrent updates, manual edits overwrite history without an audit trail, retried client requests double-deduct stock, and physical stocktakes (stock opname) clash with ongoing sales.

## Task
Design and build a single-warehouse backend API in Java 21 + Spring Boot + PostgreSQL that guarantees stock accounting correctness on a zero-dollar hosting budget (512 MB RAM container + free PostgreSQL), with clean layering that recruiters and reviewers can read in minutes.

## Action

1. **Conditional `UPDATE` as the oversell guard (zero read-modify-write)**
   - *Design:* Every stock change runs `UPDATE items SET quantity = quantity + :delta WHERE id = :itemId AND active AND quantity + :delta >= 0 RETURNING ...` inside `StockWriteRepository`. `ItemEntity.quantity` is mapped read-only in JPA (`insertable = false, updatable = false`).
   - *Evidence:* Covered by `StockWriteContractIT.noOversellUnderConcurrency` (40 parallel `OUT` requests racing on stock 10) and `jpaItemUpdateNeverOverwritesStockQuantity`.
   - *Trade-off declined:* Skipped distributed locks (Redis/Redlock) and optimistic-locking retry loops in JPA — PostgreSQL's row lock on a single conditional `UPDATE` is simpler, faster, and has fewer failure modes.

2. **Database-enforced append-only ledger**
   - *Design:* `stock_movements` stores every delta and `balance_after`. PostgreSQL `BEFORE UPDATE OR DELETE` and `BEFORE TRUNCATE` triggers reject any mutation with `restrict_violation`; `CHECK` constraints enforce sign rules and non-negative balances.
   - *Evidence:* Verified by `StockWriteContractIT.ledgerIsAppendOnly`, `databaseItselfRejectsWrongSignZeroAndNegativeBalance`, and `scripts/check-invariants.sql`.
   - *Trade-off declined:* Declined event-sourcing frameworks (Axon/Kafka) in favor of a relational ledger + cached balance in one PostgreSQL database.

3. **Retry-safe writes with canonical SHA-256 idempotency**
   - *Design:* `Idempotency.requestHash` hashes length-prefixed request fields so field boundaries cannot collide (`IdempotencyTest.hashSeparatesFieldsWithNoAmbiguity`). On concurrent duplicate keys, `INSERT ... ON CONFLICT (idempotency_key) DO NOTHING` returns empty; `MovementService` rolls back the losing `PROPAGATION_REQUIRES_NEW` transaction and replays the persisted result in a fresh read-only transaction (`200` + `Idempotency-Replayed: true`).
   - *Evidence:* Verified by `MovementServiceTest`, `InventoryWebMvcTest`, and `StockWriteContractIT.concurrentSameKeyAppliesExactlyOnce` (20 concurrent threads).
   - *Trade-off declined:* Declined an external idempotency cache (Redis) so idempotency stays atomic with the ledger write in one database transaction.

4. **Opname variance semantics and atomic refusal**
   - *Design:* `OpnamePlanner` (pure Java, zero framework imports) computes `variance = counted - systemQtyAtCount` and applies it to the **current** balance so sales after counting survive. `GET .../preview` runs `OpnamePlanner` without writing; `POST .../complete` applies each line inside a PostgreSQL `SAVEPOINT` and rolls back the entire outer transaction with `409 OPNAME_CONFLICT` if any line fails.
   - *Evidence:* Verified by `OpnamePlannerTest` (5 tests), `OpnameWebMvcTest`, `OpnameApiIT`, and `StockWriteContractIT`.
   - *Trade-off declined:* Declined freezing warehouse sales during counting — preserving post-count movements is far more practical for active warehouses.

5. **Pure-math label geometry and vector PDF round-trip testing**
   - *Design:* `LabelLayout` computes A4 3×8 label coordinates in PDF points with zero PDF dependencies. `LabelPdfRenderer` draws run-length-merged vector rectangles via PDFBox 3.0.8 and ZXing 3.5.4 with ISO/IEC 15417 (10-module Code 128) and ISO/IEC 18004 (4-module QR) quiet zones.
   - *Evidence:* `LabelPdfRendererTest` generates **500 Code 128 labels (21 A4 pages) in 1,230 ms (`94,707 bytes`)** and decodes **20/20 Code 128** and **20/20 QR** random SKUs back from 300 DPI rendered PDF pages.
   - *Trade-off declined:* Declined rasterizing barcodes to PNGs before embedding — vector rectangles stay sharp at any DPI and keep memory and PDF size tiny.

## What Went Wrong & How I Caught It

1. **`JpaTransactionManager` and nested savepoints:** When porting `complete_session` from the Python reference (which uses nested `with conn.transaction():` savepoints per line), I caught before runtime that Spring Boot's default `JpaTransactionManager` throws `NestedTransactionNotSupportedException` on `PROPAGATION_NESTED`. Switching to explicit SQL `SAVEPOINT opname_line` / `RELEASE SAVEPOINT` / `ROLLBACK TO SAVEPOINT` via `JdbcClient` inside the outer `@Transactional` method preserved the exact PostgreSQL savepoint behavior cleanly.
2. **Accidental `web -> repository` coupling caught by layering discipline:** When building `MovementResponse`, my initial draft referenced `StockWriteRepository.MovementResult`. Because `ArchitectureTest` enforces `web` never depending on `repository`, I introduced `MovementService.MovementView` so the boundary stays strict and verified on every build.

## Result & Next Steps

- **Delivered:** 78 main Java classes across clean layers (`domain`, `repository`, `service`, `web`, `security`, `pdf`, `config`), **111 passing local unit/WebMvc/PDF/ArchUnit tests**, **19 Testcontainers PostgreSQL 16 integration/concurrency tests**, 0 compiler warnings, multi-stage non-root Docker build, and GitHub Actions CI.
- **Next steps:** Run the Testcontainers suite and 512 MB container profiling on Docker/CI, deploy to Koyeb + Neon and record cold-start latency in `docs/QA.md`, and perform a physical 100%-scale print test on real A4 3×8 label sheets.
