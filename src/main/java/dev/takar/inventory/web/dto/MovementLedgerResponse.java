package dev.takar.inventory.web.dto;

import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.service.MovementService.MovementLedgerView;
import java.time.Instant;

public record MovementLedgerResponse(
        long id,
        long itemId,
        String sku,
        MovementType type,
        int delta,
        int balanceAfter,
        String reason,
        String reference,
        String actor,
        Instant createdAt) {

    public static MovementLedgerResponse from(MovementLedgerView view) {
        return new MovementLedgerResponse(
                view.id(),
                view.itemId(),
                view.sku(),
                view.type(),
                view.delta(),
                view.balanceAfter(),
                view.reason(),
                view.reference(),
                view.actor(),
                view.createdAt());
    }
}
