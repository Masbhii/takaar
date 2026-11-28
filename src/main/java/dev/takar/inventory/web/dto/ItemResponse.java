package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.ItemService.ItemView;
import java.time.Instant;

public record ItemResponse(
        long id,
        String sku,
        String name,
        String unit,
        int quantity,
        int reorderLevel,
        boolean lowStock,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static ItemResponse from(ItemView view) {
        return new ItemResponse(
                view.id(),
                view.sku(),
                view.name(),
                view.unit(),
                view.quantity(),
                view.reorderLevel(),
                view.lowStock(),
                view.active(),
                view.createdAt(),
                view.updatedAt());
    }
}
