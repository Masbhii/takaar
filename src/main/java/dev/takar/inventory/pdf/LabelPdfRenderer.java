package dev.takar.inventory.pdf;

import com.google.zxing.common.BitMatrix;
import dev.takar.inventory.domain.LabelLayout;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/**
 * Streams vector barcode/QR label sheets onto A4 (or custom {@link LabelLayout}) PDF pages using Apache PDFBox 3.x.
 * Barcodes and QR codes are drawn as crisp filled vector rectangles with run-length merging (no raster images).
 */
@Component
public class LabelPdfRenderer {

    private static final float PAD = 5.0f;
    private static final float NAME_FONT_SIZE = 8.0f;
    private static final float SKU_FONT_SIZE = 7.5f;
    private static final String ELLIPSIS = "\u2026";

    private final BarcodeMatrixFactory matrixFactory;

    public LabelPdfRenderer(BarcodeMatrixFactory matrixFactory) {
        this.matrixFactory = matrixFactory;
    }

    public void render(List<LabelData> labels, LabelType type, int startPosition, LabelLayout layout, OutputStream out)
            throws IOException {
        if (startPosition < 0) {
            throw new IllegalArgumentException("startPosition must not be negative");
        }
        int totalSlots = startPosition + labels.size();
        int totalPages = layout.pagesNeeded(totalSlots);
        PDRectangle pageSize = new PDRectangle((float) layout.pageWidth(), (float) layout.pageHeight());

        Map<String, BitMatrix> matrixCache = new HashMap<>();

        try (PDDocument document = new PDDocument()) {
            PDFont boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDFont regularFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            int perPage = layout.perPage();
            for (int pageIdx = 0; pageIdx < totalPages; pageIdx++) {
                PDPage page = new PDPage(pageSize);
                document.addPage(page);

                int slotStart = pageIdx * perPage;
                int slotEnd = Math.min(totalSlots, slotStart + perPage);

                try (PDPageContentStream cs = new PDPageContentStream(document, page)) {
                    for (int slotIndex = slotStart; slotIndex < slotEnd; slotIndex++) {
                        if (slotIndex < startPosition) {
                            continue;
                        }
                        LabelData label = labels.get(slotIndex - startPosition);
                        LabelLayout.Slot slot = layout.slot(slotIndex);
                        BitMatrix matrix =
                                matrixCache.computeIfAbsent(label.sku(), sku -> matrixFactory.encode(sku, type));
                        if (type == LabelType.CODE128) {
                            drawCode128Label(cs, slot, label, matrix, boldFont, regularFont);
                        } else {
                            drawQrLabel(cs, slot, label, matrix, boldFont, regularFont);
                        }
                    }
                }
            }
            document.save(out);
        }
    }

    private void drawCode128Label(
            PDPageContentStream cs,
            LabelLayout.Slot slot,
            LabelData label,
            BitMatrix matrix,
            PDFont boldFont,
            PDFont regularFont)
            throws IOException {
        float innerX = (float) slot.x() + PAD;
        float innerY = (float) slot.y() + PAD;
        float innerW = (float) slot.width() - 2 * PAD;
        float innerH = (float) slot.height() - 2 * PAD;

        // Top: truncated item name
        String nameText =
                truncateToWidth(sanitizeForFont(label.displayName(), boldFont), boldFont, NAME_FONT_SIZE, innerW);
        float nameY = innerY + innerH - NAME_FONT_SIZE;
        drawText(cs, boldFont, NAME_FONT_SIZE, innerX, nameY, nameText);

        // Bottom: centered SKU text
        String skuText = truncateToWidth(sanitizeForFont(label.sku(), regularFont), regularFont, SKU_FONT_SIZE, innerW);
        float skuW = textWidth(skuText, regularFont, SKU_FONT_SIZE);
        float skuX = innerX + Math.max(0f, (innerW - skuW) / 2f);
        drawText(cs, regularFont, SKU_FONT_SIZE, skuX, innerY + 1.0f, skuText);

        // Middle: Code 128 vector bars
        float barBottom = innerY + SKU_FONT_SIZE + 4.0f;
        float barTop = nameY - 4.0f;
        float barH = Math.max(10.0f, barTop - barBottom);
        int cols = matrix.getWidth();
        float moduleW = innerW / cols;

        cs.setNonStrokingColor(0f, 0f, 0f);
        int x = 0;
        while (x < cols) {
            if (!matrix.get(x, 0)) {
                x++;
                continue;
            }
            int runStart = x;
            while (x < cols && matrix.get(x, 0)) {
                x++;
            }
            float rectX = innerX + runStart * moduleW;
            float rectW = (x - runStart) * moduleW;
            cs.addRect(rectX, barBottom, rectW, barH);
        }
        cs.fill();
    }

    private void drawQrLabel(
            PDPageContentStream cs,
            LabelLayout.Slot slot,
            LabelData label,
            BitMatrix matrix,
            PDFont boldFont,
            PDFont regularFont)
            throws IOException {
        float innerX = (float) slot.x() + PAD;
        float innerY = (float) slot.y() + PAD;
        float innerW = (float) slot.width() - 2 * PAD;
        float innerH = (float) slot.height() - 2 * PAD;

        // Left: QR code square
        float qrSize = Math.min(innerH, innerW * 0.45f);
        float qrY = innerY + (innerH - qrSize) / 2f;
        int w = matrix.getWidth();
        int h = matrix.getHeight();
        float cellW = qrSize / w;
        float cellH = qrSize / h;

        cs.setNonStrokingColor(0f, 0f, 0f);
        for (int row = 0; row < h; row++) {
            float rectY = qrY + (h - 1 - row) * cellH;
            int col = 0;
            while (col < w) {
                if (!matrix.get(col, row)) {
                    col++;
                    continue;
                }
                int runStart = col;
                while (col < w && matrix.get(col, row)) {
                    col++;
                }
                cs.addRect(innerX + runStart * cellW, rectY, (col - runStart) * cellW, cellH);
            }
        }
        cs.fill();

        // Right: truncated name + SKU text
        float textX = innerX + qrSize + 5.0f;
        float textW = Math.max(20.0f, innerW - qrSize - 5.0f);
        String safeName = sanitizeForFont(label.displayName(), boldFont);
        String nameLine = truncateToWidth(safeName, boldFont, NAME_FONT_SIZE, textW);
        String skuLine = truncateToWidth(sanitizeForFont(label.sku(), regularFont), regularFont, SKU_FONT_SIZE, textW);

        float centerY = innerY + innerH / 2f;
        drawText(cs, boldFont, NAME_FONT_SIZE, textX, centerY + 3.0f, nameLine);
        drawText(cs, regularFont, SKU_FONT_SIZE, textX, centerY - SKU_FONT_SIZE - 2.0f, skuLine);
    }

    private static void drawText(PDPageContentStream cs, PDFont font, float size, float x, float y, String text)
            throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(text);
        cs.endText();
    }

    static String truncateToWidth(String text, PDFont font, float fontSize, float maxWidthPt) throws IOException {
        if (textWidth(text, font, fontSize) <= maxWidthPt) {
            return text;
        }
        float ellipsisW = textWidth(ELLIPSIS, font, fontSize);
        if (ellipsisW >= maxWidthPt) {
            return "";
        }
        int end = text.length();
        while (end > 0 && textWidth(text.substring(0, end), font, fontSize) + ellipsisW > maxWidthPt) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + ELLIPSIS;
    }

    static String sanitizeForFont(String text, PDFont font) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String s = String.valueOf(c);
            try {
                font.encode(s);
                sb.append(c);
            } catch (IllegalArgumentException | IOException e) {
                sb.append('?');
            }
        }
        return sb.toString();
    }

    private static float textWidth(String text, PDFont font, float fontSize) throws IOException {
        return font.getStringWidth(text) / 1000f * fontSize;
    }
}
