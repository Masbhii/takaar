package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateSkuPrefixRequest(
        @NotBlank(message = "code is required")
        @Pattern(regexp = "^[A-Za-z]{2,10}$", message = "code must be 2-10 letters (A-Z) with no digits")
        String code,

        @NotBlank(message = "name is required") @Size(max = 100, message = "name must not exceed 100 characters")
        String name) {}
