package dev.takar.inventory.pdf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import dev.takar.inventory.domain.LabelLayout;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class LabelPdfRendererTest {

    private static final Logger log = LoggerFactory.getLogger(LabelPdfRendererTest.class);

    private final BarcodeMatrixFactory matrixFactory = new BarcodeMatrixFactory();
    private final LabelPdfRenderer renderer = new LabelPdfRenderer(matrixFactory);
    private final LabelLayout layout = LabelLayout.a4ThreeByEight();

    @Test
    void pageCountAndStartPositionOffsetLeaveLeadingSlotsBlank() throws Exception {
        List<LabelData> labels = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            labels.add(new LabelData("SKU-%03d".formatted(i), "Café Bolt M8’s Extra Long Name " + i, i % 5 != 0));
        }

        int startPosition = 5;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.render(labels, LabelType.CODE128, startPosition, layout, out);

        try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(layout.pagesNeeded(startPosition + labels.size()));
            assertThat(doc.getNumberOfPages()).isEqualTo(2);

            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("SKU-001", "SKU-025", "[INACTIVE]");

            // Verify slot 0 on page 1 is completely blank white (skipped by startPosition=5)
            BufferedImage page0 = new PDFRenderer(doc).renderImageWithDPI(0, 150);
            BufferedImage slot0 = cropSlot(page0, layout.slot(0), 150);
            assertThat(hasAnyDarkPixel(slot0))
                    .as("Slot 0 must be blank when startPosition=5")
                    .isFalse();

            // Verify slot 5 on page 1 is drawn
            BufferedImage slot5 = cropSlot(page0, layout.slot(5), 150);
            assertThat(hasAnyDarkPixel(slot5))
                    .as("Slot 5 must contain rendered label")
                    .isTrue();
        }
    }

    @Test
    void rejectsNonCode128Sku() {
        assertThatThrownBy(() -> matrixFactory.encode("CAFÉ-01", LabelType.CODE128))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Code 128");
    }

    @Test
    void roundTripDecodes20RandomSkusForCode128AndQr() throws Exception {
        List<LabelData> labels = randomSkus(20);
        verifyRoundTrip(labels, LabelType.CODE128, BarcodeFormat.CODE_128);
        verifyRoundTrip(labels, LabelType.QR, BarcodeFormat.QR_CODE);
    }

    @Test
    void renders500LabelsWithinBudgetAndGenerates30LabelPreviewPng() throws Exception {
        // 1. 500-label performance & page count check
        List<LabelData> batch500 = new ArrayList<>(500);
        for (int i = 1; i <= 500; i++) {
            batch500.add(new LabelData("BULK-%04d".formatted(i), "Industrial Fastener Pack #" + i, true));
        }

        long startNanos = System.nanoTime();
        ByteArrayOutputStream out500 = new ByteArrayOutputStream();
        renderer.render(batch500, LabelType.CODE128, 0, layout, out500);
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000;
        byte[] pdfBytes = out500.toByteArray();

        log.info("500-label CODE128 PDF generated in {} ms ({} bytes)", elapsedMs, pdfBytes.length);
        assertThat(elapsedMs).isLessThan(10_000L);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            assertThat(doc.getNumberOfPages()).isEqualTo(layout.pagesNeeded(500));
            assertThat(doc.getNumberOfPages()).isEqualTo(21);
        }

        // 2. Render 30-label sheet and save page 1 preview PNG to docs/label-sheet-preview.png
        List<LabelData> preview30 = new ArrayList<>(30);
        for (int i = 1; i <= 30; i++) {
            boolean active = i != 6;
            String name = i % 3 == 0
                    ? "Stainless Hex Bolt M8x40 — Heavy Duty Pack #" + i
                    : "Warehouse Item #" + i + " (Café Grade)";
            preview30.add(new LabelData("TKR-%04d".formatted(i), name, active));
        }
        ByteArrayOutputStream previewPdf = new ByteArrayOutputStream();
        renderer.render(preview30, LabelType.CODE128, 0, layout, previewPdf);

        Path previewPath = Path.of("docs", "label-sheet-preview.png");
        Files.createDirectories(previewPath.getParent());
        try (PDDocument doc = Loader.loadPDF(previewPdf.toByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
            BufferedImage page1 = new PDFRenderer(doc).renderImageWithDPI(0, 150);
            ImageIO.write(page1, "PNG", previewPath.toFile());
        }
        assertThat(Files.exists(previewPath)).isTrue();
        assertThat(Files.size(previewPath)).isGreaterThan(5_000L);
    }

    private void verifyRoundTrip(List<LabelData> labels, LabelType type, BarcodeFormat expectedFormat)
            throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.render(labels, type, 0, layout, out);

        int dpi = 300;
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(expectedFormat));
        MultiFormatReader reader = new MultiFormatReader();

        try (PDDocument doc = Loader.loadPDF(out.toByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            BufferedImage pageImg = new PDFRenderer(doc).renderImageWithDPI(0, dpi);

            for (int i = 0; i < labels.size(); i++) {
                BufferedImage cropped = cropSlot(pageImg, layout.slot(i), dpi);
                BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(cropped)));
                Result decoded = reader.decode(bitmap, hints);
                assertThat(decoded.getText())
                        .as("Decoded %s slot %d", type, i)
                        .isEqualTo(labels.get(i).sku());
                assertThat(decoded.getBarcodeFormat()).isEqualTo(expectedFormat);
            }
        }
    }

    private static List<LabelData> randomSkus(int count) {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ0123456789";
        Random rng = new Random(20261128L);
        List<LabelData> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            StringBuilder sku = new StringBuilder("S");
            int len = 6 + rng.nextInt(10);
            for (int j = 0; j < len; j++) {
                sku.append(alphabet.charAt(rng.nextInt(alphabet.length())));
            }
            list.add(new LabelData(sku.toString(), "Item " + i, true));
        }
        return list;
    }

    private BufferedImage cropSlot(BufferedImage pageImg, LabelLayout.Slot slot, int dpi) {
        double scale = dpi / 72.0;
        int x = Math.max(0, (int) Math.floor(slot.x() * scale));
        int w = Math.min(pageImg.getWidth() - x, (int) Math.ceil(slot.width() * scale));
        // PDF origin is bottom-left; BufferedImage origin is top-left
        double pdfTopY = layout.pageHeight() - (slot.y() + slot.height());
        int y = Math.max(0, (int) Math.floor(pdfTopY * scale));
        int h = Math.min(pageImg.getHeight() - y, (int) Math.ceil(slot.height() * scale));
        return pageImg.getSubimage(x, y, w, h);
    }

    private static boolean hasAnyDarkPixel(BufferedImage img) {
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y) & 0x00FFFFFF;
                if (rgb != 0xFFFFFF) {
                    return true;
                }
            }
        }
        return false;
    }
}
