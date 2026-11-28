package dev.takar.inventory.web;

import dev.takar.inventory.pdf.LabelType;
import dev.takar.inventory.service.LabelService;
import dev.takar.inventory.service.LabelService.PreparedLabelBatch;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Locale;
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
@RequestMapping("/api/v1/labels")
@Tag(name = "Labels", description = "Printable A4 barcode and QR label PDF sheets")
public class LabelController {

    private final LabelService labelService;

    public LabelController(LabelService labelService) {
        this.labelService = labelService;
    }

    @GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(summary = "Generate an A4 printable PDF label sheet (Code 128 or QR)")
    public ResponseEntity<StreamingResponseBody> generatePdf(
            @RequestParam List<Long> itemIds,
            @RequestParam(defaultValue = "1") int copies,
            @RequestParam(defaultValue = "CODE128") LabelType type,
            @RequestParam(defaultValue = "0") int startPosition) {
        PreparedLabelBatch batch = labelService.prepareBatch(itemIds, copies, type, startPosition);
        String filename = "takar-labels-" + type.name().toLowerCase(Locale.ROOT) + ".pdf";
        StreamingResponseBody body = out -> labelService.renderToStream(batch, out);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(filename).build().toString())
                .body(body);
    }
}
