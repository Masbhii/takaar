package dev.takar.inventory.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record RecordOpnameCountRequest(
        @NotNull(message = "countedQty is required") @Min(value = 0, message = "countedQty must not be negative")
        Integer countedQty) {}
