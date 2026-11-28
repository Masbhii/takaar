package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.OpnameService.OpnameLineView;
import dev.takar.inventory.service.OpnameService.OpnameSessionDetailView;
import java.time.Instant;
import java.util.List;

public record OpnameSessionDetailResponse(
        long id,
        String name,
        String status,
        String createdBy,
        Instant createdAt,
        String completedBy,
        Instant completedAt,
        List<Line> lines) {

    public record Line(
            long itemId,
            String sku,
            String itemName,
            int systemQty,
            int countedQty,
            int variance,
            String countedBy,
            Instant countedAt) {
        static Line from(OpnameLineView v) {
            return new Line(
                    v.itemId(),
                    v.sku(),
                    v.itemName(),
                    v.systemQty(),
                    v.countedQty(),
                    v.variance(),
                    v.countedBy(),
                    v.countedAt());
        }
    }

    public static OpnameSessionDetailResponse from(OpnameSessionDetailView view) {
        var s = view.session();
        return new OpnameSessionDetailResponse(
                s.id(),
                s.name(),
                s.status(),
                s.createdBy(),
                s.createdAt(),
                s.completedBy(),
                s.completedAt(),
                view.lines().stream().map(Line::from).toList());
    }
}
