package dev.takar.inventory.web;

import dev.takar.inventory.security.CurrentActor;
import dev.takar.inventory.service.AlertService;
import dev.takar.inventory.service.AlertService.AlertView;
import dev.takar.inventory.service.ItemService.ItemView;
import dev.takar.inventory.service.PageView;
import dev.takar.inventory.web.dto.AlertResponse;
import dev.takar.inventory.web.dto.ItemResponse;
import dev.takar.inventory.web.dto.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alerts")
@Tag(name = "Alerts", description = "Live low-stock items and alert event history")
public class AlertController {

    private final AlertService alertService;
    private final CurrentActor currentActor;

    public AlertController(AlertService alertService, CurrentActor currentActor) {
        this.alertService = alertService;
        this.currentActor = currentActor;
    }

    @GetMapping("/low-stock")
    public PageResponse<ItemResponse> listLiveLowStock(
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        PageView<ItemView> page = alertService.listLiveLowStock(cursor, limit);
        return new PageResponse<>(page.items().stream().map(ItemResponse::from).toList(), page.nextCursor());
    }

    @GetMapping
    public PageResponse<AlertResponse> listAlerts(
            @RequestParam(defaultValue = "open") String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        PageView<AlertView> page = alertService.listAlerts(status, cursor, limit);
        return new PageResponse<>(page.items().stream().map(AlertResponse::from).toList(), page.nextCursor());
    }

    @PostMapping("/{id}/acknowledge")
    public AlertResponse acknowledge(@PathVariable long id) {
        return AlertResponse.from(alertService.acknowledge(id, currentActor.username()));
    }
}
