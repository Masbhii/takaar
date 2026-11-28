package dev.takar.inventory.service;

import dev.takar.inventory.repository.StockQueryRepository;
import dev.takar.inventory.repository.StockQueryRepository.AlertRow;
import dev.takar.inventory.service.ItemService.ItemView;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AlertService {

    private static final Set<String> ALLOWED_STATUSES = Set.of("open", "acknowledged", "all");

    private final StockQueryRepository stockQueryRepository;

    public AlertService(StockQueryRepository stockQueryRepository) {
        this.stockQueryRepository = stockQueryRepository;
    }

    public record AlertView(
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

    @Transactional(readOnly = true)
    public PageView<ItemView> listLiveLowStock(String cursor, Integer limit) {
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<ItemView> rows = stockQueryRepository.findLiveLowStockItems(cursorId, pageSize + 1).stream()
                .map(ItemService::toView)
                .toList();
        return PaginationHelper.toPage(rows, pageSize, ItemView::id);
    }

    @Transactional(readOnly = true)
    public PageView<AlertView> listAlerts(String status, String cursor, Integer limit) {
        String normalized =
                (status == null || status.isBlank()) ? "open" : status.strip().toLowerCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("status must be one of: open, acknowledged, all");
        }
        int pageSize = PaginationHelper.normalizeLimit(limit);
        Long cursorId = PaginationHelper.decodeCursor(cursor);
        List<AlertView> rows = stockQueryRepository.findAlerts(normalized, cursorId, pageSize + 1).stream()
                .map(AlertService::toView)
                .toList();
        return PaginationHelper.toPage(rows, pageSize, AlertView::id);
    }

    @Transactional
    public AlertView acknowledge(long alertId, String actor) {
        return toView(stockQueryRepository.acknowledgeAlert(alertId, actor));
    }

    private static AlertView toView(AlertRow row) {
        return new AlertView(
                row.id(),
                row.itemId(),
                row.sku(),
                row.itemName(),
                row.movementId(),
                row.quantity(),
                row.reorderLevel(),
                row.createdAt(),
                row.acknowledgedAt(),
                row.acknowledgedBy());
    }
}
