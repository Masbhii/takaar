package dev.takar.inventory.web.dto;

import dev.takar.inventory.domain.OpnamePlanner;
import dev.takar.inventory.service.OpnameService.OpnamePreviewView;
import java.util.List;

public record OpnamePreviewResponse(
        long sessionId,
        boolean canComplete,
        List<OpnamePlanner.Adjustment> adjustments,
        List<OpnamePlanner.Conflict> conflicts) {

    public static OpnamePreviewResponse from(OpnamePreviewView view) {
        return new OpnamePreviewResponse(view.sessionId(), view.canComplete(), view.adjustments(), view.conflicts());
    }
}
