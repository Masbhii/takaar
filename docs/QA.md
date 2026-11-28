# Quality Assurance & Measurements

## Label PDF Verification (Phase 7 — 2026-11-28)

- **500-label CODE128 generation (`LabelPdfRendererTest`):**
  - Pages: `21` (A4 3×8 grid, `LabelLayout.pagesNeeded(500) == 21`)
  - Elapsed time: **`1,230 ms`** (target: `< 3,000 ms`)
  - Output size: **`94,707 bytes`** (~92.5 KB, pure vector rectangles — no raster images held in memory)
- **Barcode & QR decode round trip (`LabelPdfRendererTest.roundTripDecodes20RandomSkusForCode128AndQr`):**
  - 20/20 random SKUs rendered to PDF -> rasterized at 300 DPI via `PDFRenderer` -> decoded back via ZXing `MultiFormatReader` for **Code 128**: **PASS (20/20 exact match)**.
  - 20/20 random SKUs rendered to PDF -> rasterized at 300 DPI via `PDFRenderer` -> decoded back via ZXing `MultiFormatReader` for **QR**: **PASS (20/20 exact match)**.
- **Visual inspection:** Rendered page 1 of a 30-label Code 128 sheet to [label-sheet-preview.png](label-sheet-preview.png) at 150 DPI and visually inspected:
  - 3×8 grid alignment, margins, and quiet zones are clean with zero overlap.
  - Latin-1 accents (`é`), typographic apostrophe (`’`), long-name ellipsis truncation (`…`), and `[INACTIVE]` item badge render cleanly.
- **Physical 100%-scale print test:** **Not yet performed** (requires printing on the owner's physical A4 3×8 label sheets at 100% scale and adjusting `LABEL_*` env vars if the sheet stock differs from 63.5 × 33.9 mm).

## Test Suite Summary (Local, No Docker)
- `./mvnw -B test spotless:check`: **111 tests passed, 0 failures, 0 errors, 0 skipped** (0 compiler warnings, 103 files clean in Spotless).
- Testcontainers PostgreSQL `*IT` suite, Docker 512 MB container memory/startup measurements, Neon cold-start latency, and live resilience drills: **pending Phase 8 / Docker environment**.
