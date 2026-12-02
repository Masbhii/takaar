package dev.takar.inventory.web;

import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.service.ItemService;
import dev.takar.inventory.service.ItemService.CreateItemCommand;
import dev.takar.inventory.service.ItemService.ItemAuditView;
import dev.takar.inventory.service.ItemService.ItemView;
import dev.takar.inventory.service.ItemService.UpdateItemCommand;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.web.dto.CreateItemRequest;
import dev.takar.inventory.web.dto.ItemAuditResponse;
import dev.takar.inventory.web.dto.ItemResponse;
import dev.takar.inventory.web.dto.PageResponse;
import dev.takar.inventory.web.dto.UpdateItemRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/items")
@Tag(name = "Items", description = "Item master data and audit history")
public class ItemController {

    private final ItemService itemService;
    private final CurrentActor currentActor;

    public ItemController(ItemService itemService, CurrentActor currentActor) {
        this.itemService = itemService;
        this.currentActor = currentActor;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ItemResponse create(@Valid @RequestBody CreateItemRequest request) {
        ItemView view = itemService.create(
                new CreateItemCommand(
                        request.sku(), request.prefixId(), request.name(), request.unit(), request.reorderLevel()),
                currentActor.username());
        return ItemResponse.from(view);
    }

    @GetMapping
    public PageResponse<ItemResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean lowStock,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        PageView<ItemView> page = itemService.list(q, lowStock, active, cursor, limit);
        return new PageResponse<>(page.items().stream().map(ItemResponse::from).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public ItemResponse getById(@PathVariable long id) {
        return ItemResponse.from(itemService.getById(id));
    }

    @PatchMapping("/{id}")
    public ItemResponse update(@PathVariable long id, @Valid @RequestBody UpdateItemRequest request) {
        ItemView view = itemService.update(
                id,
                new UpdateItemCommand(request.name(), request.unit(), request.reorderLevel()),
                currentActor.username());
        return ItemResponse.from(view);
    }

    @PostMapping("/{id}/deactivate")
    public ItemResponse deactivate(@PathVariable long id) {
        return ItemResponse.from(itemService.deactivate(id, currentActor.username()));
    }

    @PostMapping("/{id}/reactivate")
    public ItemResponse reactivate(@PathVariable long id) {
        return ItemResponse.from(itemService.reactivate(id, currentActor.username()));
    }

    @GetMapping("/{id}/audit")
    public PageResponse<ItemAuditResponse> listAudit(
            @PathVariable long id,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        PageView<ItemAuditView> page = itemService.listAudit(id, cursor, limit);
        return new PageResponse<>(
                page.items().stream().map(ItemAuditResponse::from).toList(), page.nextCursor());
    }
}
