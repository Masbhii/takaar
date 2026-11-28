package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.AlertService.AlertView;
import java.time.Instant;

public record AlertResponse(
        long id,
        long itemId,
        String sku,
        String itemName,
        long movementId,
        int quantity,
        int reorderLevel,
        Instant createdAt,
        Instant acknowledgedAt,
        String acknowledgedBy) {

    public static AlertResponse from(AlertView view) {
        return new AlertResponse(
                view.id(),
                view.itemId(),
                view.sku(),
                view.itemName(),
                view.movementId(),
                view.quantity(),
                view.reorderLevel(),
                view.createdAt(),
                view.acknowledgedAt(),
                view.acknowledgedBy());
    }
}
