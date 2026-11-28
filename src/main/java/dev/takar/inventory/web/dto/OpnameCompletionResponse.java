package dev.takar.inventory.web.dto;

import dev.takar.inventory.service.OpnameService.OpnameCompletionView;
import java.util.List;

public record OpnameCompletionResponse(OpnameSessionResponse session, List<MovementResponse> adjustments) {

    public static OpnameCompletionResponse from(OpnameCompletionView view) {
        return new OpnameCompletionResponse(
                OpnameSessionResponse.from(view.session()),
                view.adjustments().stream().map(MovementResponse::from).toList());
    }
}
