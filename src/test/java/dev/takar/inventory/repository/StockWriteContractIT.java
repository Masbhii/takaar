package dev.takar.inventory.repository;

import static dev.takar.inventory.support.LedgerAssertions.assertLedgerConsistent;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.takar.inventory.domain.IdempotencyConflictException;
import dev.takar.inventory.domain.InsufficientStockException;
import dev.takar.inventory.domain.ItemInactiveException;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.OpnameConflictException;
import dev.takar.inventory.domain.OpnameException;
import dev.takar.inventory.domain.OpnamePlanner;
import dev.takar.inventory.repository.StockWriteRepository.MovementResult;
import dev.takar.inventory.service.MovementService;
import dev.takar.inventory.service.OpnameService;
import dev.takar.inventory.support.PostgresTestBase;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Full Java port of Appendix C.2 ({@code test_stock_sql.py}) plus JPA read-only quantity and EXPLAIN checks,
 * running against a real PostgreSQL 16 via Testcontainers.
 */
@SpringBootTest
class StockWriteContractIT extends PostgresTestBase {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private MovementService movementService;

    @Autowired
    private OpnameService opnameService;

    @Autowired
    private ItemRepository itemRepository;

    @BeforeEach
    void closeAnyOpenOpnameSessions() {
        jdbcClient
                .sql("UPDATE opname_sessions SET status = 'CANCELLED' WHERE status = 'OPEN'")
                .update();
    }

    private String uniqueSku(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private long makeItem(String sku, int qty, int reorderLevel, boolean active) {
        long itemId = jdbcClient
                .sql("""
                        INSERT INTO items (sku, name, reorder_level, active)
                        VALUES (:sku, :name, :level, :active)
                        RETURNING id
                        """)
                .param("sku", sku)
                .param("name", "Item " + sku)
                .param("level", reorderLevel)
                .param("active", active)
                .query(Long.class)
                .single();
        if (qty > 0) {
            movementService.apply(itemId, MovementType.IN, qty, "opening balance", "", "seed", null);
        }
        return itemId;
    }

    private int currentQty(long itemId) {
        return jdbcClient
                .sql("SELECT quantity FROM items WHERE id = :id")
                .param("id", itemId)
                .query(Integer.class)
                .single();
    }

    private List<Integer> openAlerts(long itemId) {
        return jdbcClient
                .sql("SELECT quantity FROM low_stock_events WHERE item_id = :id AND acknowledged_at IS NULL")
                .param("id", itemId)
                .query(Integer.class)
                .list();
    }

    private record ParallelRun<T>(List<T> results, List<Throwable> errors) {}

    private <T> ParallelRun<T> runParallel(int threads, IntFunction<T> action) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<T> results = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    try {
                        barrier.await();
                        results.add(action.apply(idx));
                    } catch (Throwable t) {
                        errors.add(t);
                    }
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }
        return new ParallelRun<>(results, errors);
    }

    // 1. test_database_is_utf8
    @Test
    void databaseIsUtf8() {
        String encoding =
                jdbcClient.sql("SHOW server_encoding").query(String.class).single();
        assertThat(encoding).isEqualTo("UTF8");
    }

    // 2. test_in_out_balance_chain_and_rejections
    @Test
    void inOutBalanceChainAndRejections() {
        long itemId = makeItem(uniqueSku("SKU"), 0, 0, true);
        MovementResult r1 = movementService.apply(itemId, MovementType.IN, 10, "", "", "a", null);
        MovementResult r2 = movementService.apply(itemId, MovementType.OUT, 3, "sale", "", "a", null);
        assertThat(r1.balanceAfter()).isEqualTo(10);
        assertThat(r2.balanceAfter()).isEqualTo(7);

        assertThatThrownBy(() -> movementService.apply(itemId, MovementType.OUT, 8, "", "", "a", null))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    var ise = (InsufficientStockException) ex;
                    assertThat(ise.available()).isEqualTo(7);
                    assertThat(ise.requested()).isEqualTo(8);
                });

        long movementCount = jdbcClient
                .sql("SELECT count(*) FROM stock_movements WHERE item_id = :id")
                .param("id", itemId)
                .query(Long.class)
                .single();
        assertThat(movementCount).isEqualTo(2);

        assertThatThrownBy(() -> movementService.apply(999_999L, MovementType.IN, 1, "", "", "a", null))
                .isInstanceOf(ItemNotFoundException.class);

        long inactiveId = makeItem(uniqueSku("OFF"), 0, 0, false);
        assertThatThrownBy(() -> movementService.apply(inactiveId, MovementType.IN, 1, "", "", "a", null))
                .isInstanceOf(ItemInactiveException.class);

        assertLedgerConsistent(jdbcClient);
    }

    // 3. test_database_itself_rejects_wrong_sign_zero_and_negative_balance
    @Test
    void databaseItselfRejectsWrongSignZeroAndNegativeBalance() {
        long itemId = makeItem(uniqueSku("CHK"), 5, 0, true);

        Map<String, Integer> badCases = Map.of("IN", -1, "OUT", 1, "ADJUSTMENT", 0);
        for (var entry : badCases.entrySet()) {
            assertThatThrownBy(() -> jdbcClient
                            .sql("""
                                    INSERT INTO stock_movements (item_id, type, delta, balance_after, actor)
                                    VALUES (:id, :type, :delta, 1, 'x')
                                    """)
                            .param("id", itemId)
                            .param("type", entry.getKey())
                            .param("delta", entry.getValue())
                            .update())
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        assertThatThrownBy(() -> jdbcClient
                        .sql("UPDATE items SET quantity = -1 WHERE id = :id")
                        .param("id", itemId)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // 4. test_no_oversell_under_concurrency (40 parallel OUTs on stock 10)
    @Test
    void noOversellUnderConcurrency() throws Exception {
        long itemId = makeItem(uniqueSku("CONC"), 10, 0, true);

        ParallelRun<MovementResult> run =
                runParallel(40, n -> movementService.apply(itemId, MovementType.OUT, 1, "", "", "u" + n, null));

        assertThat(run.results()).hasSize(10);
        assertThat(run.errors())
                .hasSize(30)
                .allSatisfy(e -> assertThat(e).isInstanceOf(InsufficientStockException.class));
        assertThat(currentQty(itemId)).isZero();
        assertLedgerConsistent(jdbcClient);
    }

    // 5. test_idempotent_replay_and_key_reuse
    @Test
    void idempotentReplayAndKeyReuse() {
        long itemId = makeItem(uniqueSku("IDEM"), 5, 0, true);
        String key = "key-" + UUID.randomUUID().toString().substring(0, 12);

        MovementResult a = movementService.apply(itemId, MovementType.OUT, 2, "sale", "INV-1", "a", key);
        MovementResult b = movementService.apply(itemId, MovementType.OUT, 2, "sale", "INV-1", "a", key);

        assertThat(a.replayed()).isFalse();
        assertThat(b.replayed()).isTrue();
        assertThat(b.movementId()).isEqualTo(a.movementId());
        assertThat(b.balanceAfter()).isEqualTo(3);
        assertThat(currentQty(itemId)).isEqualTo(3);

        assertThatThrownBy(() -> movementService.apply(itemId, MovementType.OUT, 1, "sale", "INV-1", "a", key))
                .isInstanceOf(IdempotencyConflictException.class);
        assertThat(currentQty(itemId)).isEqualTo(3);
        assertLedgerConsistent(jdbcClient);
    }

    // 6. test_concurrent_same_key_applies_exactly_once (20 concurrent identical keys)
    @Test
    void concurrentSameKeyAppliesExactlyOnce() throws Exception {
        long itemId = makeItem(uniqueSku("SAME"), 50, 0, true);
        String key = "same-" + UUID.randomUUID().toString().substring(0, 12);

        ParallelRun<MovementResult> run =
                runParallel(20, n -> movementService.apply(itemId, MovementType.OUT, 5, "sale", "INV-9", "a", key));

        assertThat(run.errors()).isEmpty();
        assertThat(run.results()).hasSize(20);
        Set<Long> uniqueIds =
                run.results().stream().map(MovementResult::movementId).collect(Collectors.toSet());
        assertThat(uniqueIds).hasSize(1);
        long replayedCount =
                run.results().stream().filter(MovementResult::replayed).count();
        assertThat(replayedCount).isEqualTo(19);
        assertThat(currentQty(itemId)).isEqualTo(45);
        assertLedgerConsistent(jdbcClient);
    }

    // 7. test_ledger_is_append_only
    @Test
    void ledgerIsAppendOnly() {
        long itemId = makeItem(uniqueSku("APP"), 5, 0, true);

        assertThatThrownBy(() -> jdbcClient
                        .sql("UPDATE stock_movements SET reason = 'edited' WHERE item_id = :id")
                        .param("id", itemId)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcClient
                        .sql("DELETE FROM stock_movements WHERE item_id = :id")
                        .param("id", itemId)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcClient
                        .sql("TRUNCATE stock_movements, low_stock_events")
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // 8. test_low_stock_alert_opens_once_per_crossing_and_reopens_after_ack
    @Test
    void lowStockAlertOpensOncePerCrossingAndReopensAfterAck() {
        long itemId = makeItem(uniqueSku("LOW"), 10, 3, true);

        movementService.apply(itemId, MovementType.OUT, 6, "", "", "a", null); // 4: still above
        assertThat(openAlerts(itemId)).isEmpty();

        movementService.apply(itemId, MovementType.OUT, 1, "", "", "a", null); // 3: reaches level => alert
        assertThat(openAlerts(itemId)).containsExactly(3);

        movementService.apply(itemId, MovementType.OUT, 1, "", "", "a", null); // 2: already below, no second alert
        long alertCount1 = jdbcClient
                .sql("SELECT count(*) FROM low_stock_events WHERE item_id = :id")
                .param("id", itemId)
                .query(Long.class)
                .single();
        assertThat(alertCount1).isEqualTo(1);

        movementService.apply(itemId, MovementType.IN, 20, "", "", "a", null); // restock
        jdbcClient
                .sql("UPDATE low_stock_events SET acknowledged_at = now(), acknowledged_by = 'a' WHERE item_id = :id")
                .param("id", itemId)
                .update();

        movementService.apply(itemId, MovementType.OUT, 20, "", "", "a", null); // crosses again
        long alertCount2 = jdbcClient
                .sql("SELECT count(*) FROM low_stock_events WHERE item_id = :id")
                .param("id", itemId)
                .query(Long.class)
                .single();
        assertThat(alertCount2).isEqualTo(2);

        long zeroItem = makeItem(uniqueSku("ZERO"), 2, 0, true); // level 0 => alert when stock hits 0
        movementService.apply(zeroItem, MovementType.OUT, 1, "", "", "a", null);
        assertThat(openAlerts(zeroItem)).isEmpty();
        movementService.apply(zeroItem, MovementType.OUT, 1, "", "", "a", null);
        assertThat(openAlerts(zeroItem)).containsExactly(0);
    }

    // 9. test_opname_adjusts_only_variances_and_keeps_later_movements
    @Test
    void opnameAdjustsOnlyVariancesAndKeepsLaterMovements() {
        long a = makeItem(uniqueSku("OPA"), 10, 0, true);
        long b = makeItem(uniqueSku("OPB"), 5, 0, true);
        long c = makeItem(uniqueSku("OPC"), 7, 0, true);

        long sessionId = opnameService.openSession("Opname Nov", "auditor");
        assertThat(opnameService.recordCount(sessionId, a, 8, "auditor").variance())
                .isEqualTo(-2);
        opnameService.recordCount(sessionId, b, 5, "auditor"); // no variance
        opnameService.recordCount(sessionId, c, 9, "auditor"); // +2

        movementService.apply(a, MovementType.OUT, 1, "sale", "", "cashier", null); // sale AFTER count: 9 on hand

        List<MovementResult> results = opnameService.completeSession(sessionId, "auditor");
        Map<Long, Integer> applied = new HashMap<>();
        results.forEach(r -> applied.put(r.itemId(), r.delta()));
        assertThat(applied).isEqualTo(Map.of(a, -2, c, 2));

        assertThat(currentQty(a)).isEqualTo(7); // 10 - 1 sale - 2 variance = 7
        assertThat(currentQty(b)).isEqualTo(5);
        assertThat(currentQty(c)).isEqualTo(9);

        String status = jdbcClient
                .sql("SELECT status FROM opname_sessions WHERE id = :id")
                .param("id", sessionId)
                .query(String.class)
                .single();
        assertThat(status).isEqualTo("COMPLETED");

        List<String> types = jdbcClient
                .sql("SELECT DISTINCT type FROM stock_movements WHERE reference = :ref")
                .param("ref", "opname:" + sessionId)
                .query(String.class)
                .list();
        assertThat(types).containsExactly("OPNAME_ADJUSTMENT");

        assertThatThrownBy(() -> opnameService.completeSession(sessionId, "auditor"))
                .isInstanceOf(OpnameException.class);
        assertLedgerConsistent(jdbcClient);
    }

    // 10. test_opname_conflict_rolls_back_everything_and_stays_open
    @Test
    void opnameConflictRollsBackEverythingAndStaysOpen() {
        long a = makeItem(uniqueSku("CFA"), 5, 0, true);
        long c = makeItem(uniqueSku("CFC"), 5, 0, true);

        long sessionId = opnameService.openSession("Opname Conflict", "x");
        opnameService.recordCount(sessionId, c, 8, "x"); // +3, fine
        opnameService.recordCount(sessionId, a, 1, "x"); // -4 ...
        movementService.apply(a, MovementType.OUT, 4, "sale", "", "cashier", null); // ... 1 left, -4 impossible

        assertThatThrownBy(() -> opnameService.completeSession(sessionId, "x"))
                .isInstanceOf(OpnameConflictException.class)
                .satisfies(ex -> {
                    var oce = (OpnameConflictException) ex;
                    assertThat(oce.conflicts())
                            .extracting(OpnamePlanner.Conflict::itemId)
                            .containsExactly(a);
                });

        assertThat(currentQty(c)).isEqualTo(5); // c's +3 was rolled back too
        String status = jdbcClient
                .sql("SELECT status FROM opname_sessions WHERE id = :id")
                .param("id", sessionId)
                .query(String.class)
                .single();
        assertThat(status).isEqualTo("OPEN");

        opnameService.recordCount(sessionId, a, 0, "x"); // recount after sale: 1 -> 0, variance -1
        opnameService.completeSession(sessionId, "x");
        assertThat(currentQty(a)).isZero();
        assertLedgerConsistent(jdbcClient);
    }

    // 11. test_opname_session_rules
    @Test
    void opnameSessionRules() {
        long a = makeItem(uniqueSku("RUL"), 3, 0, true);
        long s = opnameService.openSession("one", "x");

        assertThatThrownBy(() -> opnameService.openSession("two", "x")).isInstanceOf(OpnameException.class);
        assertThatThrownBy(() -> opnameService.recordCount(s, a, -1, "x")).isInstanceOf(OpnameException.class);
        assertThatThrownBy(() -> opnameService.recordCount(s, 424_242L, 1, "x"))
                .isInstanceOf(ItemNotFoundException.class);

        opnameService.recordCount(s, a, 2, "x");
        opnameService.recordCount(s, a, 3, "x"); // recount overwrites
        int counted = jdbcClient
                .sql("SELECT counted_qty FROM opname_lines WHERE session_id = :s AND item_id = :a")
                .param("s", s)
                .param("a", a)
                .query(Integer.class)
                .single();
        assertThat(counted).isEqualTo(3);

        opnameService.completeSession(s, "x"); // zero variance => no movements
        long count = jdbcClient
                .sql("SELECT count(*) FROM stock_movements WHERE reference = :ref")
                .param("ref", "opname:" + s)
                .query(Long.class)
                .single();
        assertThat(count).isZero();

        assertThatThrownBy(() -> opnameService.recordCount(s, a, 1, "x")).isInstanceOf(OpnameException.class);
        long s2 = opnameService.openSession("three", "x");
        assertThat(s2).isGreaterThan(s);
    }

    // 12. test_mixed_concurrent_workload_keeps_ledger_consistent
    @Test
    void mixedConcurrentWorkloadKeepsLedgerConsistent() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            ids.add(makeItem(uniqueSku("MIX" + k), 20, 5, true));
        }

        ParallelRun<Integer> run = runParallel(12, n -> {
            int outRejections = 0;
            for (int step = 0; step < 15; step++) {
                long item = ids.get((n + step) % 4);
                boolean isOut = (n + step) % 3 != 0;
                try {
                    if (isOut) {
                        movementService.apply(item, MovementType.OUT, 1 + (step % 3), "", "", "u" + n, null);
                    } else {
                        movementService.apply(item, MovementType.IN, 4, "", "", "u" + n, null);
                    }
                } catch (InsufficientStockException e) {
                    outRejections++;
                }
            }
            return outRejections;
        });

        assertThat(run.errors()).isEmpty();
        assertLedgerConsistent(jdbcClient);

        long negativeItems = jdbcClient
                .sql("SELECT count(*) FROM items WHERE quantity < 0")
                .query(Long.class)
                .single();
        assertThat(negativeItems).isZero();

        long dupOpenAlerts = jdbcClient.sql("""
                        SELECT count(*) FROM (
                            SELECT item_id FROM low_stock_events
                            WHERE acknowledged_at IS NULL
                            GROUP BY item_id
                            HAVING count(*) > 1
                        ) t
                        """).query(Long.class).single();
        assertThat(dupOpenAlerts).isZero();
    }

    // Phase 3 Task 5: "forbidden shortcut" test (D15)
    @Test
    void jpaItemUpdateNeverOverwritesStockQuantity() {
        long itemId = makeItem(uniqueSku("JPA"), 10, 2, true);

        // Load Item via JPA when quantity == 10
        ItemEntity loaded = itemRepository.findById(itemId).orElseThrow();
        assertThat(loaded.getQuantity()).isEqualTo(10);

        // Another transaction mutates stock via MovementService (10 -> 15)
        movementService.apply(itemId, MovementType.IN, 5, "restock", "", "staff", null);
        assertThat(currentQty(itemId)).isEqualTo(15);

        // Save master-data change through JPA using the stale entity (which still holds quantity=10 in memory)
        loaded.setName("Renamed via JPA");
        itemRepository.saveAndFlush(loaded);

        // Verify name updated AND quantity remained 15 (untouched by JPA!)
        ItemEntity reloaded = itemRepository.findById(itemId).orElseThrow();
        assertThat(reloaded.getName()).isEqualTo("Renamed via JPA");
        assertThat(reloaded.getQuantity()).isEqualTo(15);
        assertLedgerConsistent(jdbcClient);
    }

    // Phase 3 Acceptance: EXPLAIN for conditional UPDATE uses primary key index scan
    @Test
    void conditionalUpdateUsesPrimaryKeyIndexScan() {
        long itemId = makeItem(uniqueSku("EXP"), 10, 0, true);
        List<String> plan =
                jdbcClient.sql("""
                        EXPLAIN
                        UPDATE items
                        SET quantity = quantity + -1, updated_at = now()
                        WHERE id = :id AND active AND quantity + -1 >= 0
                        RETURNING quantity, reorder_level
                        """).param("id", itemId).query(String.class).list();

        String planText = String.join("\n", plan);
        assertThat(planText).contains("items_pkey");
    }
}
