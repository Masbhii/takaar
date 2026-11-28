package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.OpnameService.OpnameCountView;

public record OpnameCountResponse(long itemId, int systemQty, int countedQty, int variance) {

    public static OpnameCountResponse from(OpnameCountView view) {
        return new OpnameCountResponse(view.itemId(), view.systemQty(), view.countedQty(), view.variance());
    }
}
