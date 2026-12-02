package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateItemRequest(
        @Size(min = 2, max = 32, message = "sku must be between 2 and 32 characters")
        String sku,

        @Positive(message = "prefixId must be positive") Long prefixId,

        @NotBlank(message = "name is required") @Size(max = 200, message = "name must not exceed 200 characters")
        String name,

        @Size(min = 1, max = 16, message = "unit must be between 1 and 16 characters")
        String unit,

        @Min(value = 0, message = "reorderLevel must not be negative")
        Integer reorderLevel) {}
