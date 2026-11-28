package dev.takar.inventory.web.dto;

import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.service.MovementService.MovementView;
import java.time.Instant;

public record MovementResponse(
        long movementId, long itemId, MovementType type, int delta, int balanceAfter, Instant createdAt) {

    public static MovementResponse from(MovementView view) {
        return new MovementResponse(
                view.movementId(), view.itemId(), view.type(), view.delta(), view.balanceAfter(), view.createdAt());
    }
}
