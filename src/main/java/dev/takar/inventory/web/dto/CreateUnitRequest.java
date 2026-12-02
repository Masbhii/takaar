package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUnitRequest(
        @NotBlank(message = "code is required")
        @Size(min = 1, max = 16, message = "code must be between 1 and 16 characters")
        String code,

        @Size(min = 1, max = 64, message = "name must be between 1 and 64 characters")
        String name) {}
