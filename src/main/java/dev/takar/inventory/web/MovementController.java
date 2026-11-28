package dev.takar.inventory.web;

import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.service.MovementService;
import dev.takar.inventory.service.MovementService.MovementLedgerView;
import dev.takar.inventory.service.MovementService.MovementView;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.web.dto.CreateMovementRequest;
import dev.takar.inventory.web.dto.MovementLedgerResponse;
import dev.takar.inventory.web.dto.MovementResponse;
import dev.takar.inventory.web.dto.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Movements", description = "Immutable stock ledger writes and queries")
public class MovementController {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENCY_REPLAYED_HEADER = "Idempotency-Replayed";

    private final MovementService movementService;
    private final CurrentActor currentActor;

    public MovementController(MovementService movementService, CurrentActor currentActor) {
        this.movementService = movementService;
        this.currentActor = currentActor;
    }

    @PostMapping("/items/{id}/movements")
    public ResponseEntity<MovementResponse> create(
            @PathVariable long id,
            @RequestHeader(IDEMPOTENCY_KEY_HEADER) String idempotencyKey,
            @Valid @RequestBody CreateMovementRequest request) {
        String key = idempotencyKey.strip();
        if (key.length() < 8 || key.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key header must be between 8 and 100 characters");
        }
        if (request.type() == MovementType.OPNAME_ADJUSTMENT) {
            throw new IllegalArgumentException("OPNAME_ADJUSTMENT movements can only be created by opname completion");
        }

        MovementView view = movementService.applyMovement(
                id,
                request.type(),
                request.quantity(),
                request.reason(),
                request.reference(),
                currentActor.username(),
                key);

        MovementResponse body = MovementResponse.from(view);
        if (view.replayed()) {
            return ResponseEntity.ok()
                    .header(IDEMPOTENCY_REPLAYED_HEADER, "true")
                    .body(body);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping("/items/{id}/movements")
    public PageResponse<MovementLedgerResponse> listForItem(
            @PathVariable long id,
            @RequestParam(required = false) MovementType type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        PageView<MovementLedgerView> page = movementService.listMovements(id, type, from, to, cursor, limit);
        return new PageResponse<>(
                page.items().stream().map(MovementLedgerResponse::from).toList(), page.nextCursor());
    }

    @GetMapping("/movements")
    public PageResponse<MovementLedgerResponse> listAll(
            @RequestParam(required = false) MovementType type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        PageView<MovementLedgerView> page = movementService.listMovements(null, type, from, to, cursor, limit);
        return new PageResponse<>(
                page.items().stream().map(MovementLedgerResponse::from).toList(), page.nextCursor());
    }
}
