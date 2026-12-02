package dev.takar.inventory.web;

import dev.takar.inventory.service.SkuPrefixService;
import dev.takar.inventory.web.dto.CreateSkuPrefixRequest;
import dev.takar.inventory.web.dto.SkuPrefixResponse;
import dev.takar.inventory.web.dto.UpdateSkuPrefixRequest;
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
@RequestMapping("/api/v1/sku-prefixes")
@Tag(name = "SKU Prefixes", description = "Dynamic SKU code prefixes with auto-generated sequential numbers")
public class SkuPrefixController {

    private final SkuPrefixService skuPrefixService;

    public SkuPrefixController(SkuPrefixService skuPrefixService) {
        this.skuPrefixService = skuPrefixService;
    }

    @GetMapping
    @Operation(summary = "List configured SKU prefixes")
    public List<SkuPrefixResponse> list(@RequestParam(required = false) Boolean active) {
        return skuPrefixService.list(active).stream()
                .map(SkuPrefixResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new SKU prefix (letters only, e.g. MKR)")
    public SkuPrefixResponse create(@Valid @RequestBody CreateSkuPrefixRequest request) {
        return SkuPrefixResponse.from(skuPrefixService.create(request.code(), request.name()));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update SKU prefix display name")
    public SkuPrefixResponse update(@PathVariable long id, @Valid @RequestBody UpdateSkuPrefixRequest request) {
        return SkuPrefixResponse.from(skuPrefixService.update(id, request.name()));
    }

    @PostMapping("/{id}/deactivate")
    @Operation(summary = "Deactivate a SKU prefix")
    public SkuPrefixResponse deactivate(@PathVariable long id) {
        return SkuPrefixResponse.from(skuPrefixService.deactivate(id));
    }

    @PostMapping("/{id}/reactivate")
    @Operation(summary = "Reactivate a SKU prefix")
    public SkuPrefixResponse reactivate(@PathVariable long id) {
        return SkuPrefixResponse.from(skuPrefixService.reactivate(id));
    }
}
