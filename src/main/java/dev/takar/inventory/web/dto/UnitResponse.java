package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.UnitService.UnitView;
import java.time.Instant;

public record UnitResponse(long id, String code, String name, boolean active, Instant createdAt, Instant updatedAt) {

    public static UnitResponse from(UnitView view) {
        return new UnitResponse(view.id(), view.code(), view.name(), view.active(), view.createdAt(), view.updatedAt());
    }
}
