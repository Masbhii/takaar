package dev.takar.inventory.web;

import dev.takar.inventory.domain.MovementType;
import dev.takar.inventory.service.CsvExportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Exports", description = "Streaming CSV exports with formula-injection protection")
public class ExportController {

    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);
    private static final DateTimeFormatter FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss'Z'").withZone(ZoneOffset.UTC);

    private final CsvExportService csvExportService;
    private final Clock clock;

    public ExportController(CsvExportService csvExportService, Clock clock) {
        this.csvExportService = csvExportService;
        this.clock = clock;
    }

    @GetMapping(value = "/items/export.csv", produces = "text/csv; charset=UTF-8")
    @Operation(summary = "Stream filtered items as a CSV attachment (max 50,000 rows)")
    public ResponseEntity<StreamingResponseBody> exportItems(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean lowStock,
            @RequestParam(required = false) Boolean active) {
        StreamingResponseBody body = out -> csvExportService.exportItemsCsv(q, lowStock, active, out);
        return csvResponse("takar-items-" + timestamp() + ".csv", body);
    }

    @GetMapping(value = "/movements/export.csv", produces = "text/csv; charset=UTF-8")
    @Operation(summary = "Stream filtered stock movements as a CSV attachment (max 50,000 rows)")
    public ResponseEntity<StreamingResponseBody> exportMovements(
            @RequestParam(required = false) Long itemId,
            @RequestParam(required = false) MovementType type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        StreamingResponseBody body = out -> csvExportService.exportMovementsCsv(itemId, type, from, to, out);
        return csvResponse("takar-movements-" + timestamp() + ".csv", body);
    }

    private String timestamp() {
        return FILE_TIMESTAMP.format(Instant.now(clock));
    }

    private static ResponseEntity<StreamingResponseBody> csvResponse(String filename, StreamingResponseBody body) {
        return ResponseEntity.ok()
                .contentType(TEXT_CSV_UTF8)
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(filename)
                                .build()
                                .toString())
                .body(body);
    }
}
