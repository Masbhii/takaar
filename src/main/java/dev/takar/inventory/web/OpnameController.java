package dev.takar.inventory.web;

import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.service.OpnameService;
import dev.takar.inventory.service.OpnameService.OpnameSessionView;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.web.dto.CreateOpnameSessionRequest;
import dev.takar.inventory.web.dto.OpnameCompletionResponse;
import dev.takar.inventory.web.dto.OpnameCountResponse;
import dev.takar.inventory.web.dto.OpnamePreviewResponse;
import dev.takar.inventory.web.dto.OpnameSessionDetailResponse;
import dev.takar.inventory.web.dto.OpnameSessionResponse;
import dev.takar.inventory.web.dto.PageResponse;
import dev.takar.inventory.web.dto.RecordOpnameCountRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/opname/sessions")
@Tag(name = "Stock Opname", description = "Physical count sessions, variance preview, and atomic completion")
public class OpnameController {

    private final OpnameService opnameService;
    private final CurrentActor currentActor;

    public OpnameController(OpnameService opnameService, CurrentActor currentActor) {
        this.opnameService = opnameService;
        this.currentActor = currentActor;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OpnameSessionResponse create(@Valid @RequestBody CreateOpnameSessionRequest request) {
        return OpnameSessionResponse.from(opnameService.openSessionView(request.name(), currentActor.username()));
    }

    @GetMapping
    public PageResponse<OpnameSessionResponse> list(
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        PageView<OpnameSessionView> page = opnameService.listSessions(cursor, limit);
        return new PageResponse<>(
                page.items().stream().map(OpnameSessionResponse::from).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public OpnameSessionDetailResponse getById(@PathVariable long id) {
        return OpnameSessionDetailResponse.from(opnameService.getSessionDetail(id));
    }

    @PutMapping("/{id}/counts/{itemId}")
    public OpnameCountResponse recordCount(
            @PathVariable long id, @PathVariable long itemId, @Valid @RequestBody RecordOpnameCountRequest request) {
        return OpnameCountResponse.from(
                opnameService.recordCountView(id, itemId, request.countedQty(), currentActor.username()));
    }

    @GetMapping("/{id}/preview")
    public OpnamePreviewResponse preview(@PathVariable long id) {
        return OpnamePreviewResponse.from(opnameService.preview(id));
    }

    @PostMapping("/{id}/complete")
    public OpnameCompletionResponse complete(@PathVariable long id) {
        return OpnameCompletionResponse.from(opnameService.completeSessionView(id, currentActor.username()));
    }

    @PostMapping("/{id}/cancel")
    public OpnameSessionResponse cancel(@PathVariable long id) {
        return OpnameSessionResponse.from(opnameService.cancelSession(id, currentActor.username()));
    }
}
