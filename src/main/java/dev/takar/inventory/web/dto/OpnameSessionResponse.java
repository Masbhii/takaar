package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.OpnameService.OpnameSessionView;
import java.time.Instant;

public record OpnameSessionResponse(
        long id,
        String name,
        String status,
        String createdBy,
        Instant createdAt,
        String completedBy,
        Instant completedAt) {

    public static OpnameSessionResponse from(OpnameSessionView view) {
        return new OpnameSessionResponse(
                view.id(),
                view.name(),
                view.status(),
                view.createdBy(),
                view.createdAt(),
                view.completedBy(),
                view.completedAt());
    }
}
