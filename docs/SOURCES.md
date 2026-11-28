# External Specifications & Sources

## Barcode & QR Symbology Standards
- **Code 128 (ISO/IEC 15417):** Minimum quiet zone is **10× the narrowest bar width (10 modules)** on both the left and right edges of the symbol. Configured via `EncodeHintType.MARGIN = 10` in `BarcodeMatrixFactory`.
- **QR Code (ISO/IEC 18004):** Minimum quiet zone is **4 modules** on all four sides of the symbol. Configured via `EncodeHintType.MARGIN = 4` and `ErrorCorrectionLevel.M` in `BarcodeMatrixFactory`.

## Libraries (Verified GA on Maven Central, 2026-11-28)
- **Apache PDFBox `3.0.8`:** Vector PDF rendering (`PDDocument`, `PDPageContentStream`, `PDType1Font(Standard14Fonts.FontName.HELVETICA[_BOLD])`, `Loader.loadPDF`, `PDFRenderer`).
- **ZXing `core` `3.5.4` (+ `javase` `3.5.4` test-only):** `Code128Writer`, `QRCodeWriter`, `BitMatrix`, and `MultiFormatReader` for round-trip decode verification.
- **Spring Boot `3.5.16`:** Spring Web, Spring Validation, Spring Data JPA, Spring JDBC (`JdbcClient`), Spring Security `6.5.11` (Nimbus HS256 JWT resource server), Flyway `11.7.2`, Testcontainers `1.21.4`.
- **springdoc-openapi `2.10.1`:** OpenAPI 3.1 / Swagger UI.
- **ArchUnit `1.5.1`:** Layering & domain purity rules.
- **Spotless `3.12.0`:** `palantirJavaFormat` formatting & unused import checks.

## Free-Tier Hosting Limits (Verified 2026-11-28)
- **Koyeb:** Free web service — 512 MB RAM, 0.1 vCPU, 2 GB SSD (Frankfurt / Washington, D.C.).
- **Neon:** Free PostgreSQL — 1 GB storage, 100 CU-hours/month, compute suspends after 5 minutes idle.
- **Fly.io:** No longer offers plans to new customers (excluded).
