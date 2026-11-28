package dev.takar.inventory.web.dto;

import dev.takar.inventory.domain.MovementType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateMovementRequest(
        @NotNull(message = "type is required") MovementType type,
        @NotNull(message = "quantity is required") Integer quantity,

        @Size(max = 500, message = "reason must not exceed 500 characters")
        String reason,

        @Size(max = 100, message = "reference must not exceed 100 characters")
        String reference) {}
