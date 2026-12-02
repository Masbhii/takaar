package dev.takar.inventory.repository;

import dev.takar.inventory.domain.AlertNotFoundException;
import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.domain.OpnameException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Keyset-paginated read queries for items, ledger movements, audit entries, and low-stock alerts,
 * plus item_audit inserts, alert acknowledgement, and streaming CSV export queries.
 */
@Repository
public class StockQueryRepository {

    private static final int EXPORT_FETCH_SIZE = 500;

    private final JdbcClient jdbcClient;
    private final NamedParameterJdbcTemplate streamingJdbc;

    public StockQueryRepository(JdbcClient jdbcClient, JdbcTemplate jdbcTemplate) {
        this.jdbcClient = jdbcClient;
        JdbcTemplate streamingTemplate = new JdbcTemplate(jdbcTemplate.getDataSource());
        streamingTemplate.setFetchSize(EXPORT_FETCH_SIZE);
        this.streamingJdbc = new NamedParameterJdbcTemplate(streamingTemplate);
    }

    public record ItemRow(
            long id,
            String sku,
            String name,
            String unit,
            int quantity,
            int reorderLevel,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {}

    public record ItemAuditRow(
            long id, long itemId, String action, String actor, String changesJson, Instant createdAt) {}

    public record MovementLedgerRow(
            long id,
            long itemId,
            String sku,
            MovementType type,
            int delta,
            int balanceAfter,
            String reason,
            String reference,
            String actor,
            Instant createdAt) {}

    public record MovementExportRow(
            long id,
            Instant createdAt,
            String sku,
            String itemName,
            MovementType type,
            int delta,
            int balanceAfter,
            String actor,
            String reason,
            String reference) {}

    public record AlertRow(
            long id,
            long itemId,
            String sku,
            String itemName,
            long movementId,
            int quantity,
            int reorderLevel,
            Instant createdAt,
            Instant acknowledgedAt,
            String acknowledgedBy) {}

    public record OpnameSessionRow(
            long id,
            String name,
            OpnameStatus status,
            String createdBy,
            Instant createdAt,
            String completedBy,
            Instant completedAt) {}

    public record OpnameLineDetailRow(
            long itemId,
            String sku,
            String itemName,
            int systemQty,
            int countedQty,
            int currentQty,
            boolean itemActive,
            String countedBy,
            Instant countedAt) {}

    public void insertItemAudit(long itemId, String action, String actor, String changesJson) {
        jdbcClient
                .sql("""
                        INSERT INTO item_audit (item_id, action, actor, changes)
                        VALUES (:itemId, :action, :actor, CAST(:changes AS jsonb))
                        """)
                .param("itemId", itemId)
                .param("action", action)
                .param("actor", actor)
                .param("changes", changesJson)
                .update();
    }

    public List<ItemRow> findItems(String q, Boolean lowStock, Boolean active, Long cursorId, int limitPlusOne) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, sku, name, unit, quantity, reorder_level, active, created_at, updated_at
                FROM items
                WHERE 1=1
                """);
        Map<String, Object> params = new LinkedHashMap<>();

        if (q != null && !q.isBlank()) {
            String trimmed = q.strip();
            sql.append(" AND (sku = :exactSku OR lower(name) LIKE :namePrefix ESCAPE '\\')");
            params.put("exactSku", trimmed.toUpperCase(Locale.ROOT));
            params.put("namePrefix", escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        }
        if (Boolean.TRUE.equals(lowStock)) {
            sql.append(" AND quantity <= reorder_level");
        }
        if (active != null) {
            sql.append(" AND active = :active");
            params.put("active", active);
        }
        if (cursorId != null) {
            sql.append(" AND id < :cursorId");
            params.put("cursorId", cursorId);
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        params.put("limit", limitPlusOne);

        var stmt = jdbcClient.sql(sql.toString());
        for (var entry : params.entrySet()) {
            stmt = stmt.param(entry.getKey(), entry.getValue());
        }
        return stmt.query(this::mapItemRow).list();
    }

    public List<ItemRow> findLiveLowStockItems(Long cursorId, int limitPlusOne) {
        return findItems(null, Boolean.TRUE, Boolean.TRUE, cursorId, limitPlusOne);
    }

    public List<ItemAuditRow> findItemAudit(long itemId, Long cursorId, int limitPlusOne) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, item_id, action, actor, changes::text AS changes_json, created_at
                FROM item_audit
                WHERE item_id = :itemId
                """);
        if (cursorId != null) {
            sql.append(" AND id < :cursorId");
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");

        var stmt = jdbcClient.sql(sql.toString()).param("itemId", itemId).param("limit", limitPlusOne);
        if (cursorId != null) {
            stmt = stmt.param("cursorId", cursorId);
        }
        return stmt.query((rs, rowNum) -> new ItemAuditRow(
                        rs.getLong("id"),
                        rs.getLong("item_id"),
                        rs.getString("action"),
                        rs.getString("actor"),
                        rs.getString("changes_json"),
                        toInstant(rs, "created_at")))
                .list();
    }

    public List<MovementLedgerRow> findMovements(
            Long itemId, MovementType type, Instant from, Instant to, Long cursorId, int limitPlusOne) {
        StringBuilder sql = new StringBuilder("""
                SELECT m.id, m.item_id, i.sku, m.type, m.delta, m.balance_after,
                       m.reason, m.reference, m.actor, m.created_at
                FROM stock_movements m
                JOIN items i ON i.id = m.item_id
                WHERE 1=1
                """);
        Map<String, Object> params = new LinkedHashMap<>();

        if (itemId != null) {
            sql.append(" AND m.item_id = :itemId");
            params.put("itemId", itemId);
        }
        if (type != null) {
            sql.append(" AND m.type = :type");
            params.put("type", type.name());
        }
        if (from != null) {
            sql.append(" AND m.created_at >= :from");
            params.put("from", OffsetDateTime.ofInstant(from, java.time.ZoneOffset.UTC));
        }
        if (to != null) {
            sql.append(" AND m.created_at <= :to");
            params.put("to", OffsetDateTime.ofInstant(to, java.time.ZoneOffset.UTC));
        }
        if (cursorId != null) {
            sql.append(" AND m.id < :cursorId");
            params.put("cursorId", cursorId);
        }
        sql.append(" ORDER BY m.id DESC LIMIT :limit");
        params.put("limit", limitPlusOne);

        var stmt = jdbcClient.sql(sql.toString());
        for (var entry : params.entrySet()) {
            stmt = stmt.param(entry.getKey(), entry.getValue());
        }
        return stmt.query((rs, rowNum) -> new MovementLedgerRow(
                        rs.getLong("id"),
                        rs.getLong("item_id"),
                        rs.getString("sku"),
                        MovementType.valueOf(rs.getString("type")),
                        rs.getInt("delta"),
                        rs.getInt("balance_after"),
                        rs.getString("reason"),
                        rs.getString("reference"),
                        rs.getString("actor"),
                        toInstant(rs, "created_at")))
                .list();
    }

    public List<AlertRow> findAlerts(String status, Long cursorId, int limitPlusOne) {
        StringBuilder sql = new StringBuilder("""
                SELECT e.id, e.item_id, i.sku, i.name AS item_name, e.movement_id,
                       e.quantity, e.reorder_level, e.created_at, e.acknowledged_at, e.acknowledged_by
                FROM low_stock_events e
                JOIN items i ON i.id = e.item_id
                WHERE 1=1
                """);
        if ("open".equals(status)) {
            sql.append(" AND e.acknowledged_at IS NULL");
        } else if ("acknowledged".equals(status)) {
            sql.append(" AND e.acknowledged_at IS NOT NULL");
        }
        if (cursorId != null) {
            sql.append(" AND e.id < :cursorId");
        }
        sql.append(" ORDER BY e.id DESC LIMIT :limit");

        var stmt = jdbcClient.sql(sql.toString()).param("limit", limitPlusOne);
        if (cursorId != null) {
            stmt = stmt.param("cursorId", cursorId);
        }
        return stmt.query(this::mapAlertRow).list();
    }

    public AlertRow acknowledgeAlert(long alertId, String actor) {
        return jdbcClient
                .sql("""
                        UPDATE low_stock_events e
                        SET acknowledged_at = COALESCE(e.acknowledged_at, now()),
                            acknowledged_by = COALESCE(e.acknowledged_by, :actor)
                        FROM items i
                        WHERE e.id = :alertId AND i.id = e.item_id
                        RETURNING e.id, e.item_id, i.sku, i.name AS item_name, e.movement_id,
                                  e.quantity, e.reorder_level, e.created_at, e.acknowledged_at, e.acknowledged_by
                        """)
                .param("actor", actor)
                .param("alertId", alertId)
                .query(this::mapAlertRow)
                .optional()
                .orElseThrow(() -> new AlertNotFoundException(alertId));
    }

    public List<OpnameSessionRow> findOpnameSessions(Long cursorId, int limitPlusOne) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, name, status, created_by, created_at, completed_by, completed_at
                FROM opname_sessions
                WHERE 1=1
                """);
        if (cursorId != null) {
            sql.append(" AND id < :cursorId");
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");

        var stmt = jdbcClient.sql(sql.toString()).param("limit", limitPlusOne);
        if (cursorId != null) {
            stmt = stmt.param("cursorId", cursorId);
        }
        return stmt.query(this::mapOpnameSessionRow).list();
    }

    public Optional<OpnameSessionRow> findOpnameSession(long sessionId) {
        return jdbcClient
                .sql("""
                        SELECT id, name, status, created_by, created_at, completed_by, completed_at
                        FROM opname_sessions
                        WHERE id = :sessionId
                        """)
                .param("sessionId", sessionId)
                .query(this::mapOpnameSessionRow)
                .optional();
    }

    public List<OpnameLineDetailRow> findOpnameLines(long sessionId) {
        return jdbcClient
                .sql("""
                        SELECT l.item_id, i.sku, i.name AS item_name, l.system_qty, l.counted_qty,
                               i.quantity AS current_qty, i.active AS item_active, l.counted_by, l.counted_at
                        FROM opname_lines l
                        JOIN items i ON i.id = l.item_id
                        WHERE l.session_id = :sessionId
                        ORDER BY l.item_id ASC
                        """)
                .param("sessionId", sessionId)
                .query((rs, rowNum) -> new OpnameLineDetailRow(
                        rs.getLong("item_id"),
                        rs.getString("sku"),
                        rs.getString("item_name"),
                        rs.getInt("system_qty"),
                        rs.getInt("counted_qty"),
                        rs.getInt("current_qty"),
                        rs.getBoolean("item_active"),
                        rs.getString("counted_by"),
                        toInstant(rs, "counted_at")))
                .list();
    }

    public OpnameSessionRow cancelOpnameSession(long sessionId, String actor) {
        Optional<String> status = jdbcClient
                .sql("SELECT status FROM opname_sessions WHERE id = :sessionId FOR UPDATE")
                .param("sessionId", sessionId)
                .query(String.class)
                .optional();
        if (status.isEmpty() || !"OPEN".equals(status.get())) {
            throw new OpnameException("OPNAME_NOT_OPEN", "Opname session is not open");
        }
        return jdbcClient
                .sql("""
                        UPDATE opname_sessions
                        SET status = 'CANCELLED', completed_by = :actor, completed_at = now()
                        WHERE id = :sessionId
                        RETURNING id, name, status, created_by, created_at, completed_by, completed_at
                        """)
                .param("actor", actor)
                .param("sessionId", sessionId)
                .query(this::mapOpnameSessionRow)
                .single();
    }

    private OpnameSessionRow mapOpnameSessionRow(ResultSet rs, int rowNum) throws SQLException {
        OffsetDateTime completed = rs.getObject("completed_at", OffsetDateTime.class);
        return new OpnameSessionRow(
                rs.getLong("id"),
                rs.getString("name"),
                OpnameStatus.valueOf(rs.getString("status")),
                rs.getString("created_by"),
                toInstant(rs, "created_at"),
                rs.getString("completed_by"),
                completed == null ? null : completed.toInstant());
    }

    public void streamItemsForExport(
            String q, Boolean lowStock, Boolean active, int maxRows, Consumer<ItemRow> consumer) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, sku, name, unit, quantity, reorder_level, active, created_at, updated_at
                FROM items
                WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (q != null && !q.isBlank()) {
            String trimmed = q.strip();
            sql.append(" AND (sku = :exactSku OR lower(name) LIKE :namePrefix ESCAPE '\\')");
            params.addValue("exactSku", trimmed.toUpperCase(Locale.ROOT));
            params.addValue("namePrefix", escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        }
        if (Boolean.TRUE.equals(lowStock)) {
            sql.append(" AND quantity <= reorder_level");
        }
        if (active != null) {
            sql.append(" AND active = :active");
            params.addValue("active", active);
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        params.addValue("limit", maxRows);

        streamingJdbc.query(sql.toString(), params, rs -> {
            consumer.accept(mapItemRow(rs, 0));
        });
    }

    public void streamMovementsForExport(
            Long itemId,
            MovementType type,
            Instant from,
            Instant to,
            int maxRows,
            Consumer<MovementExportRow> consumer) {
        StringBuilder sql = new StringBuilder("""
                SELECT m.id, m.created_at, i.sku, i.name AS item_name, m.type, m.delta,
                       m.balance_after, m.actor, m.reason, m.reference
                FROM stock_movements m
                JOIN items i ON i.id = m.item_id
                WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (itemId != null) {
            sql.append(" AND m.item_id = :itemId");
            params.addValue("itemId", itemId);
        }
        if (type != null) {
            sql.append(" AND m.type = :type");
            params.addValue("type", type.name());
        }
        if (from != null) {
            sql.append(" AND m.created_at >= :from");
            params.addValue("from", OffsetDateTime.ofInstant(from, java.time.ZoneOffset.UTC));
        }
        if (to != null) {
            sql.append(" AND m.created_at <= :to");
            params.addValue("to", OffsetDateTime.ofInstant(to, java.time.ZoneOffset.UTC));
        }
        sql.append(" ORDER BY m.id DESC LIMIT :limit");
        params.addValue("limit", maxRows);

        streamingJdbc.query(sql.toString(), params, rs -> {
            consumer.accept(new MovementExportRow(
                    rs.getLong("id"),
                    toInstant(rs, "created_at"),
                    rs.getString("sku"),
                    rs.getString("item_name"),
                    MovementType.valueOf(rs.getString("type")),
                    rs.getInt("delta"),
                    rs.getInt("balance_after"),
                    rs.getString("actor"),
                    rs.getString("reason"),
                    rs.getString("reference")));
        });
    }

    private ItemRow mapItemRow(ResultSet rs, int rowNum) throws SQLException {
        return new ItemRow(
                rs.getLong("id"),
                rs.getString("sku"),
                rs.getString("name"),
                rs.getString("unit"),
                rs.getInt("quantity"),
                rs.getInt("reorder_level"),
                rs.getBoolean("active"),
                toInstant(rs, "created_at"),
                toInstant(rs, "updated_at"));
    }

    private AlertRow mapAlertRow(ResultSet rs, int rowNum) throws SQLException {
        OffsetDateTime ack = rs.getObject("acknowledged_at", OffsetDateTime.class);
        return new AlertRow(
                rs.getLong("id"),
                rs.getLong("item_id"),
                rs.getString("sku"),
                rs.getString("item_name"),
                rs.getLong("movement_id"),
                rs.getInt("quantity"),
                rs.getInt("reorder_level"),
                toInstant(rs, "created_at"),
                ack == null ? null : ack.toInstant(),
                rs.getString("acknowledged_by"));
    }

    private static Instant toInstant(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, OffsetDateTime.class).toInstant();
    }

    private static String escapeLike(String input) {
        return input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
