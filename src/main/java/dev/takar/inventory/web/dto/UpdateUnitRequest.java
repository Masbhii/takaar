package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateUnitRequest(
        @NotBlank(message = "name is required") @Size(max = 64, message = "name must not exceed 64 characters")
        String name) {}
