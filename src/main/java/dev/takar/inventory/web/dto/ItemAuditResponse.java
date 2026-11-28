package dev.takar.inventory.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import dev.takar.inventory.service.ItemService.ItemAuditView;
import java.time.Instant;

public record ItemAuditResponse(
        long id, long itemId, String action, String actor, JsonNode changes, Instant createdAt) {

    public static ItemAuditResponse from(ItemAuditView view) {
        return new ItemAuditResponse(
                view.id(), view.itemId(), view.action(), view.actor(), view.changes(), view.createdAt());
    }
}
