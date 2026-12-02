package dev.takar.inventory.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.takar.inventory.domain.ItemNotFoundException;
import dev.takar.inventory.domain.Sku;
import dev.takar.inventory.domain.SkuAlreadyExistsException;
import dev.takar.inventory.domain.StockRules;
import dev.takar.inventory.repository.ItemEntity;
import dev.takar.inventory.repository.ItemRepository;
import dev.takar.inventory.repository.StockQueryRepository;
import dev.takar.inventory.repository.StockQueryRepository.ItemAuditRow;
import dev.takar.inventory.repository.StockQueryRepository.ItemRow;
import dev.takar.inventory.repository.StockWriteRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ItemService {

    private final ItemRepository itemRepository;
    private final StockQueryRepository stockQueryRepository;
    private final StockWriteRepository stockWriteRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public ItemService(
            ItemRepository itemRepository,
            StockQueryRepository stockQueryRepository,
            StockWriteRepository stockWriteRepository,
            ObjectMapper objectMapper,
            Clock clock) {
        this.itemRepository = itemRepository;
        this.stockQueryRepository = stockQueryRepository;
        this.stockWriteRepository = stockWriteRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public record CreateItemCommand(String sku, Long prefixId, String name, String unit, Integer reorderLevel) {
        public CreateItemCommand(String sku, String name, String unit, Integer reorderLevel) {
            this(sku, null, name, unit, reorderLevel);
        }
    }

    public record UpdateItemCommand(String name, String unit, Integer reorderLevel) {}

    public record ItemView(
            long id,
            String sku,
            String name,
            String unit,
            int quantity,
            int reorderLevel,
            boolean lowStock,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {}

    public record ItemAuditView(
            long id, long itemId, String action, String actor, JsonNode changes, Instant createdAt) {}

    @Transactional
    public ItemView create(CreateItemCommand cmd, String actor) {
        boolean hasSku = cmd.sku() != null && !cmd.sku().isBlank();
        boolean hasPrefix = cmd.prefixId() != null;
        if (hasSku == hasPrefix) {
            throw new IllegalArgumentException("Provide either sku or prefixId (not both)");
        }
        String normalizedSku = hasPrefix
                ? stockWriteRepository.allocateNextSku(cmd.prefixId()).value()
                : Sku.of(cmd.sku()).value();
        String name = cmd.name().strip();
        String unit = (cmd.unit() == null || cmd.unit().isBlank())
                ? "pcs"
                : cmd.unit().strip();
        int reorderLevel = cmd.reorderLevel() == null ? 0 : cmd.reorderLevel();
        Instant now = Instant.now(clock);

        ItemEntity entity = new ItemEntity(normalizedSku, name, unit, reorderLevel, now);
        try {
            entity = itemRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException e) {
            if (isUniqueViolation(e)) {
                throw new SkuAlreadyExistsException(normalizedSku);
            }
            throw e;
        }

        Map<String, Object> created = new LinkedHashMap<>();
        created.put("sku", entity.getSku());
        created.put("name", entity.getName());
        created.put("unit", entity.getUnit());
        created.put("reorderLevel", entity.getReorderLevel());
        stockQueryRepository.insertItemAudit(entity.getId(), "CREATE", actor, toJson(created));

        return toView(entity);
    }

    @Transactional(readOnly = true)
    public ItemView getById(long id) {
        ItemEntity entity = itemRepository.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public PageView<ItemView> list(String q, Boolean lowStock, Boolean active, String cursor, Integer limit) {
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<ItemView> rows = stockQueryRepository.findItems(q, lowStock, active, cursorId, pageSize + 1).stream()
                .map(ItemService::toView)
                .toList();
        return PaginationHelper.toPage(rows, pageSize, ItemView::id);
    }

    @Transactional
    public ItemView update(long id, UpdateItemCommand cmd, String actor) {
        ItemEntity entity = itemRepository.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
        Map<String, Object> diff = new LinkedHashMap<>();

        if (cmd.name() != null) {
            String newName = cmd.name().strip();
            if (!Objects.equals(entity.getName(), newName)) {
                diff.put("name", change(entity.getName(), newName));
                entity.setName(newName);
            }
        }
        if (cmd.unit() != null) {
            String newUnit = cmd.unit().strip();
            if (!Objects.equals(entity.getUnit(), newUnit)) {
                diff.put("unit", change(entity.getUnit(), newUnit));
                entity.setUnit(newUnit);
            }
        }
        if (cmd.reorderLevel() != null && entity.getReorderLevel() != cmd.reorderLevel()) {
            diff.put("reorderLevel", change(entity.getReorderLevel(), cmd.reorderLevel()));
            entity.setReorderLevel(cmd.reorderLevel());
        }

        if (!diff.isEmpty()) {
            entity.setUpdatedAt(Instant.now(clock));
            itemRepository.saveAndFlush(entity);
            stockQueryRepository.insertItemAudit(entity.getId(), "UPDATE", actor, toJson(diff));
        }
        return toView(entity);
    }

    @Transactional
    public ItemView deactivate(long id, String actor) {
        return setActive(id, false, "DEACTIVATE", actor);
    }

    @Transactional
    public ItemView reactivate(long id, String actor) {
        return setActive(id, true, "REACTIVATE", actor);
    }

    @Transactional(readOnly = true)
    public PageView<ItemAuditView> listAudit(long itemId, String cursor, Integer limit) {
        if (!itemRepository.existsById(itemId)) {
            throw new ItemNotFoundException(itemId);
        }
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<ItemAuditView> rows = stockQueryRepository.findItemAudit(itemId, cursorId, pageSize + 1).stream()
                .map(this::toAuditView)
                .toList();
        return PaginationHelper.toPage(rows, pageSize, ItemAuditView::id);
    }

    private ItemView setActive(long id, boolean targetActive, String action, String actor) {
        ItemEntity entity = itemRepository.findById(id).orElseThrow(() -> new ItemNotFoundException(id));
        if (entity.isActive() != targetActive) {
            Map<String, Object> diff = Map.of("active", change(entity.isActive(), targetActive));
            entity.setActive(targetActive);
            entity.setUpdatedAt(Instant.now(clock));
            itemRepository.saveAndFlush(entity);
            stockQueryRepository.insertItemAudit(entity.getId(), action, actor, toJson(diff));
        }
        return toView(entity);
    }

    static ItemView toView(ItemRow row) {
        return new ItemView(
                row.id(),
                row.sku(),
                row.name(),
                row.unit(),
                row.quantity(),
                row.reorderLevel(),
                StockRules.isLow(row.quantity(), row.reorderLevel()),
                row.active(),
                row.createdAt(),
                row.updatedAt());
    }

    private static ItemView toView(ItemEntity e) {
        return new ItemView(
                e.getId(),
                e.getSku(),
                e.getName(),
                e.getUnit(),
                e.getQuantity(),
                e.getReorderLevel(),
                StockRules.isLow(e.getQuantity(), e.getReorderLevel()),
                e.isActive(),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }

    private ItemAuditView toAuditView(ItemAuditRow row) {
        try {
            return new ItemAuditView(
                    row.id(),
                    row.itemId(),
                    row.action(),
                    row.actor(),
                    objectMapper.readTree(row.changesJson()),
                    row.createdAt());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted item_audit JSON for audit id=" + row.id(), e);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize audit changes", e);
        }
    }

    private static Map<String, Object> change(Object from, Object to) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("from", from);
        map.put("to", to);
        return map;
    }

    private static boolean isUniqueViolation(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sqlEx && "23505".equals(sqlEx.getSQLState())) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
