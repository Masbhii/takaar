package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateOpnameSessionRequest(
        @NotBlank(message = "name is required") @Size(max = 120, message = "name must not exceed 120 characters")
        String name) {}
