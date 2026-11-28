package dev.takar.inventory.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry of a sheet of labels, in PDF points (1 pt = 1/72 inch; PDF origin is the BOTTOM-left of the page).
 * Pure math so it can be unit-tested without a PDF library. The renderer only draws at the positions returned here.
 */
public final class LabelLayout {
    public static final double MM = 72.0 / 25.4;

    public record Slot(int page, int row, int col, double x, double y, double width, double height) {}

    private final double pageW;
    private final double pageH;
    private final double marginLeft;
    private final double marginTop;
    private final double labelW;
    private final double labelH;
    private final double gapX;
    private final double gapY;
    private final int cols;
    private final int rows;

    /** All sizes in millimetres. Throws if not even one label fits, or the grid does not fit the page. */
    public LabelLayout(
            double pageWmm,
            double pageHmm,
            double marginLeftMm,
            double marginTopMm,
            double labelWmm,
            double labelHmm,
            double gapXmm,
            double gapYmm,
            int cols,
            int rows) {
        if (cols < 1 || rows < 1) throw new IllegalArgumentException("cols and rows must be >= 1");
        if (labelWmm <= 0 || labelHmm <= 0 || gapXmm < 0 || gapYmm < 0 || marginLeftMm < 0 || marginTopMm < 0)
            throw new IllegalArgumentException("sizes must be positive (gaps/margins non-negative)");
        double needW = marginLeftMm + cols * labelWmm + (cols - 1) * gapXmm;
        double needH = marginTopMm + rows * labelHmm + (rows - 1) * gapYmm;
        if (needW > pageWmm + 1e-9 || needH > pageHmm + 1e-9)
            throw new IllegalArgumentException(
                    "label grid does not fit the page (needs %.1f x %.1f mm)".formatted(needW, needH));
        this.pageW = pageWmm * MM;
        this.pageH = pageHmm * MM;
        this.marginLeft = marginLeftMm * MM;
        this.marginTop = marginTopMm * MM;
        this.labelW = labelWmm * MM;
        this.labelH = labelHmm * MM;
        this.gapX = gapXmm * MM;
        this.gapY = gapYmm * MM;
        this.cols = cols;
        this.rows = rows;
    }

    /** A4 sheet of 3 x 8 labels, 63.5 x 33.9 mm (a common Avery-style size; verify against the sheets you will actually print on). */
    public static LabelLayout a4ThreeByEight() {
        return new LabelLayout(210, 297, 7.2, 12.9, 63.5, 33.9, 2.5, 0, 3, 8);
    }

    public int perPage() {
        return cols * rows;
    }

    public double pageWidth() {
        return pageW;
    }

    public double pageHeight() {
        return pageH;
    }

    public int pagesNeeded(int labelCount) {
        if (labelCount < 0) throw new IllegalArgumentException("labelCount must not be negative");
        return (labelCount + perPage() - 1) / perPage();
    }

    /** Slot for the n-th label (0-based), filling left-to-right, then top-to-bottom, then next page. */
    public Slot slot(int n) {
        if (n < 0) throw new IllegalArgumentException("n must not be negative");
        int page = n / perPage();
        int inPage = n % perPage();
        int row = inPage / cols;
        int col = inPage % cols;
        double x = marginLeft + col * (labelW + gapX);
        double yTop = marginTop + row * (labelH + gapY);
        return new Slot(page, row, col, x, pageH - yTop - labelH, labelW, labelH);
    }

    public List<Slot> slots(int labelCount) {
        List<Slot> out = new ArrayList<>(labelCount);
        for (int i = 0; i < labelCount; i++) out.add(slot(i));
        return out;
    }
}
