package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateItemRequest(
        @Size(min = 1, max = 200, message = "name must be between 1 and 200 characters")
        String name,

        @Size(min = 1, max = 16, message = "unit must be between 1 and 16 characters")
        String unit,

        @Min(value = 0, message = "reorderLevel must not be negative")
        Integer reorderLevel) {}
