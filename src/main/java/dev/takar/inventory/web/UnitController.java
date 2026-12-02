package dev.takar.inventory.web;

import dev.takar.inventory.service.UnitService;
import dev.takar.inventory.web.dto.CreateUnitRequest;
import dev.takar.inventory.web.dto.UnitResponse;
import dev.takar.inventory.web.dto.UpdateUnitRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
@RequestMapping("/api/v1/units")
@Tag(name = "Units", description = "Reusable unit of measure master data")
public class UnitController {

    private final UnitService unitService;

    public UnitController(UnitService unitService) {
        this.unitService = unitService;
    }

    @GetMapping
    @Operation(summary = "List configured units")
    public List<UnitResponse> list(@RequestParam(required = false) Boolean active) {
        return unitService.list(active).stream().map(UnitResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new reusable unit")
    public UnitResponse create(@Valid @RequestBody CreateUnitRequest request) {
        return UnitResponse.from(unitService.create(request.code(), request.name()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update unit display name")
    public UnitResponse update(@PathVariable long id, @Valid @RequestBody UpdateUnitRequest request) {
        return UnitResponse.from(unitService.update(id, request.name()));
    }

    @PostMapping("/{id}/deactivate")
    @Operation(summary = "Deactivate a unit")
    public UnitResponse deactivate(@PathVariable long id) {
        return UnitResponse.from(unitService.deactivate(id));
    }

    @PostMapping("/{id}/reactivate")
    @Operation(summary = "Reactivate a unit")
    public UnitResponse reactivate(@PathVariable long id) {
        return UnitResponse.from(unitService.reactivate(id));
    }
}
