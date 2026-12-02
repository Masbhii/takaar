package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.SkuPrefixService.SkuPrefixView;
import java.time.Instant;

public record SkuPrefixResponse(
        long id,
        String code,
        String name,
        int nextNumber,
        String nextPreview,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static SkuPrefixResponse from(SkuPrefixView view) {
        return new SkuPrefixResponse(
                view.id(),
                view.code(),
                view.name(),
                view.nextNumber(),
                view.nextPreview(),
                view.active(),
                view.createdAt(),
                view.updatedAt());
    }
}
