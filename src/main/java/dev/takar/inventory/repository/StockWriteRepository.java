package dev.takar.inventory.repository;

import dev.takar.inventory.domain.IdempotencyConflictException;
import dev.takar.inventory.domain.InsufficientStockException;
import dev.takar.inventory.domain.ItemInactiveException;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.OpnameConflictException;
import dev.takar.inventory.domain.OpnameException;
import dev.takar.inventory.domain.OpnamePlanner;
import dev.takar.inventory.domain.Sku;
import dev.takar.inventory.domain.SkuPrefixCode;
import dev.takar.inventory.domain.SkuPrefixInactiveException;
import dev.takar.inventory.domain.SkuPrefixNotFoundException;
import dev.takar.inventory.domain.StockRules;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Explicit SQL write path for stock movements and stock opname (Appendix B.2 contract).
 * This is the only component allowed to mutate {@code items.quantity} and append to {@code stock_movements}.
 */
@Repository
public class StockWriteRepository {

    private static final String FIND_BY_KEY_SQL = """
            SELECT id, item_id, type, delta, balance_after, request_hash, created_at
            FROM stock_movements
            WHERE idempotency_key = :key
            """;

    private static final String CONDITIONAL_UPDATE_SQL = """
            UPDATE items
            SET quantity = quantity + :delta, updated_at = now()
            WHERE id = :itemId AND active AND quantity + :delta >= 0
            RETURNING quantity, reorder_level
            """;

    private static final String INSERT_MOVEMENT_SQL = """
            INSERT INTO stock_movements
                (item_id, type, delta, balance_after, reason, reference, actor, idempotency_key, request_hash)
            VALUES
                (:itemId, :type, :delta, :balanceAfter, :reason, :reference, :actor, :idempotencyKey, :requestHash)
            ON CONFLICT (idempotency_key) DO NOTHING
            RETURNING id, created_at
            """;

    private static final String INSERT_LOW_STOCK_ALERT_SQL = """
            INSERT INTO low_stock_events (item_id, movement_id, quantity, reorder_level)
            VALUES (:itemId, :movementId, :quantity, :reorderLevel)
            ON CONFLICT (item_id) WHERE acknowledged_at IS NULL DO NOTHING
            """;

    private final JdbcClient jdbcClient;

    public StockWriteRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public record MovementResult(
            long movementId,
            long itemId,
            MovementType type,
            int delta,
            int balanceAfter,
            Instant createdAt,
            boolean replayed) {}

    public record OpnameCountResult(long itemId, int systemQty, int countedQty, int variance) {}

    /** Internal signal: a concurrent request with the same idempotency key committed first; roll back and re-read. */
    public static final class ReplayRequiredException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public ReplayRequiredException() {
            super("Concurrent idempotent request committed first; rollback and replay required");
        }
    }

    private record UpdatedBalance(int after, int reorderLevel) {}

    private record ItemState(boolean active, int quantity) {}

    private record InsertedMovement(long id, Instant createdAt) {}

    private record OpnameLineRow(long itemId, int systemQty, int countedQty) {}

    private record AllocatedPrefix(String code, int seq) {}

    /**
     * Atomically allocates the next sequential SKU for an active prefix (e.g. {@code MKR-001}).
     * Uses a single conditional UPDATE so concurrent item creations never receive duplicate numbers.
     */
    public Sku allocateNextSku(long prefixId) {
        Optional<AllocatedPrefix> allocated = jdbcClient
                .sql("""
                        UPDATE sku_prefixes
                        SET next_number = next_number + 1, updated_at = now()
                        WHERE id = :prefixId AND active
                        RETURNING code, next_number - 1 AS seq
                        """)
                .param("prefixId", prefixId)
                .query((rs, rowNum) -> new AllocatedPrefix(rs.getString("code"), rs.getInt("seq")))
                .optional();

        if (allocated.isEmpty()) {
            Boolean active = jdbcClient
                    .sql("SELECT active FROM sku_prefixes WHERE id = :prefixId")
                    .param("prefixId", prefixId)
                    .query(Boolean.class)
                    .optional()
                    .orElseThrow(() -> new SkuPrefixNotFoundException(prefixId));
            if (!Boolean.TRUE.equals(active)) {
                throw new SkuPrefixInactiveException(prefixId);
            }
            throw new IllegalStateException("Failed to allocate next SKU for prefix " + prefixId);
        }

        return SkuPrefixCode.of(allocated.get().code())
                .formatSku(allocated.get().seq());
    }

    public Optional<MovementResult> findByIdempotencyKey(String key, String expectedRequestHash) {
        if (key == null) {
            return Optional.empty();
        }
        return jdbcClient
                .sql(FIND_BY_KEY_SQL)
                .param("key", key)
                .query((rs, rowNum) -> toReplayResult(rs, expectedRequestHash))
                .optional();
    }

    /**
     * Applies a single stock movement inside the caller's active transaction.
     * Throws {@link ReplayRequiredException} when a concurrent duplicate idempotency key wins the insert,
     * signaling the caller to roll back this transaction and replay in a new transaction.
     */
    public MovementResult applyInCurrentTransaction(
            long itemId,
            MovementType type,
            int delta,
            String reason,
            String reference,
            String actor,
            String idempotencyKey,
            String requestHash) {
        if (idempotencyKey != null) {
            Optional<MovementResult> existing = findByIdempotencyKey(idempotencyKey, requestHash);
            if (existing.isPresent()) {
                return existing.get();
            }
        }

        // 1) Atomic, race-free balance change. The WHERE clause is the oversell guard.
        Optional<UpdatedBalance> updated = jdbcClient
                .sql(CONDITIONAL_UPDATE_SQL)
                .param("delta", delta)
                .param("itemId", itemId)
                .query((rs, rowNum) -> new UpdatedBalance(rs.getInt("quantity"), rs.getInt("reorder_level")))
                .optional();

        if (updated.isEmpty()) {
            ItemState state = jdbcClient
                    .sql("SELECT active, quantity FROM items WHERE id = :itemId")
                    .param("itemId", itemId)
                    .query((rs, rowNum) -> new ItemState(rs.getBoolean("active"), rs.getInt("quantity")))
                    .optional()
                    .orElseThrow(() -> new ItemNotFoundException(itemId));
            if (!state.active()) {
                throw new ItemInactiveException(itemId);
            }
            throw new InsufficientStockException(state.quantity(), -delta);
        }

        int after = updated.get().after();
        int reorderLevel = updated.get().reorderLevel();
        int before = after - delta;

        // 2) Append the ledger row. A concurrent duplicate key makes this a no-op -> roll back and replay.
        String safeReason = reason == null ? "" : reason;
        String safeReference = reference == null ? "" : reference;
        Optional<InsertedMovement> inserted = jdbcClient
                .sql(INSERT_MOVEMENT_SQL)
                .param("itemId", itemId)
                .param("type", type.name())
                .param("delta", delta)
                .param("balanceAfter", after)
                .param("reason", safeReason)
                .param("reference", safeReference)
                .param("actor", actor)
                .param("idempotencyKey", idempotencyKey, Types.VARCHAR)
                .param("requestHash", requestHash, Types.CHAR)
                .query((rs, rowNum) -> new InsertedMovement(
                        rs.getLong("id"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .optional();

        if (inserted.isEmpty()) {
            throw new ReplayRequiredException();
        }

        long movementId = inserted.get().id();
        Instant createdAt = inserted.get().createdAt();

        // 3) Low-stock alert: only when crossing DOWN through the reorder level; one open alert per item.
        if (StockRules.crossedBelow(before, after, reorderLevel)) {
            jdbcClient
                    .sql(INSERT_LOW_STOCK_ALERT_SQL)
                    .param("itemId", itemId)
                    .param("movementId", movementId)
                    .param("quantity", after)
                    .param("reorderLevel", reorderLevel)
                    .update();
        }

        return new MovementResult(movementId, itemId, type, delta, after, createdAt, false);
    }

    public long openOpnameSession(String name, String actor) {
        try {
            return jdbcClient
                    .sql("INSERT INTO opname_sessions (name, created_by) VALUES (:name, :actor) RETURNING id")
                    .param("name", name)
                    .param("actor", actor)
                    .query(Long.class)
                    .single();
        } catch (DuplicateKeyException e) {
            throw new OpnameException("OPNAME_ALREADY_OPEN", "Another opname session is already open");
        }
    }

    public OpnameCountResult recordOpnameCount(long sessionId, long itemId, int countedQty, String actor) {
        if (countedQty < 0) {
            throw new OpnameException("VALIDATION_FAILED", "Counted quantity must not be negative");
        }
        Optional<String> status = jdbcClient
                .sql("SELECT status FROM opname_sessions WHERE id = :sessionId FOR SHARE")
                .param("sessionId", sessionId)
                .query(String.class)
                .optional();
        if (status.isEmpty() || !"OPEN".equals(status.get())) {
            throw new OpnameException("OPNAME_NOT_OPEN", "Opname session is not open");
        }

        ItemState item = jdbcClient
                .sql("SELECT active, quantity FROM items WHERE id = :itemId")
                .param("itemId", itemId)
                .query((rs, rowNum) -> new ItemState(rs.getBoolean("active"), rs.getInt("quantity")))
                .optional()
                .orElseThrow(() -> new ItemNotFoundException(itemId));
        if (!item.active()) {
            throw new ItemInactiveException(itemId);
        }

        jdbcClient
                .sql("""
                        INSERT INTO opname_lines (session_id, item_id, system_qty, counted_qty, counted_by)
                        VALUES (:sessionId, :itemId, :systemQty, :countedQty, :actor)
                        ON CONFLICT (session_id, item_id) DO UPDATE
                            SET system_qty = EXCLUDED.system_qty,
                                counted_qty = EXCLUDED.counted_qty,
                                counted_by = EXCLUDED.counted_by,
                                counted_at = now()
                        """)
                .param("sessionId", sessionId)
                .param("itemId", itemId)
                .param("systemQty", item.quantity())
                .param("countedQty", countedQty)
                .param("actor", actor)
                .update();

        return new OpnameCountResult(itemId, item.quantity(), countedQty, countedQty - item.quantity());
    }

    /**
     * Completes an open opname session inside the caller's outer transaction.
     * Variance = counted - system_qty at count time, applied to the current balance.
     * Uses a PostgreSQL SAVEPOINT per line so one failing line does not poison subsequent conflict checks;
     * if any conflict exists, throws {@link OpnameConflictException} to roll back the entire completion.
     */
    public List<MovementResult> completeOpnameSession(long sessionId, String actor) {
        Optional<String> status = jdbcClient
                .sql("SELECT status FROM opname_sessions WHERE id = :sessionId FOR UPDATE")
                .param("sessionId", sessionId)
                .query(String.class)
                .optional();
        if (status.isEmpty() || !"OPEN".equals(status.get())) {
            throw new OpnameException("OPNAME_NOT_OPEN", "Opname session is not open");
        }

        List<OpnameLineRow> lines = jdbcClient
                .sql("""
                        SELECT item_id, system_qty, counted_qty
                        FROM opname_lines
                        WHERE session_id = :sessionId
                        ORDER BY item_id
                        """)
                .param("sessionId", sessionId)
                .query((rs, rowNum) ->
                        new OpnameLineRow(rs.getLong("item_id"), rs.getInt("system_qty"), rs.getInt("counted_qty")))
                .list();

        List<MovementResult> results = new ArrayList<>();
        List<OpnamePlanner.Conflict> conflicts = new ArrayList<>();

        for (OpnameLineRow line : lines) {
            int variance = line.countedQty() - line.systemQty();
            if (variance == 0) {
                continue;
            }
            jdbcClient.sql("SAVEPOINT opname_line").update();
            try {
                MovementResult result = applyInCurrentTransaction(
                        line.itemId(),
                        MovementType.OPNAME_ADJUSTMENT,
                        variance,
                        "stock opname #" + sessionId,
                        "opname:" + sessionId,
                        actor,
                        "opname-" + sessionId + "-" + line.itemId(),
                        null);
                jdbcClient.sql("RELEASE SAVEPOINT opname_line").update();
                results.add(result);
            } catch (InsufficientStockException e) {
                jdbcClient.sql("ROLLBACK TO SAVEPOINT opname_line").update();
                conflicts.add(new OpnamePlanner.Conflict(line.itemId(), variance, e.available()));
            } catch (ItemInactiveException | ItemNotFoundException e) {
                jdbcClient.sql("ROLLBACK TO SAVEPOINT opname_line").update();
                conflicts.add(new OpnamePlanner.Conflict(line.itemId(), variance, null));
            }
        }

        if (!conflicts.isEmpty()) {
            throw new OpnameConflictException(conflicts);
        }

        jdbcClient.sql("""
                        UPDATE opname_sessions
                        SET status = 'COMPLETED', completed_by = :actor, completed_at = now()
                        WHERE id = :sessionId
                        """).param("actor", actor).param("sessionId", sessionId).update();

        return List.copyOf(results);
    }

    private MovementResult toReplayResult(ResultSet rs, String expectedRequestHash) throws SQLException {
        String storedHash = rs.getString("request_hash");
        if (expectedRequestHash != null
                && storedHash != null
                && !storedHash.strip().equals(expectedRequestHash)) {
            throw new IdempotencyConflictException("Idempotency key was already used with a different request");
        }
        return new MovementResult(
                rs.getLong("id"),
                rs.getLong("item_id"),
                MovementType.valueOf(rs.getString("type")),
                rs.getInt("delta"),
                rs.getInt("balance_after"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                true);
    }
}
