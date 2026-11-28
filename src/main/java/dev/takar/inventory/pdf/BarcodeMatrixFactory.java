package dev.takar.inventory.pdf;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.oned.Code128Writer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import dev.takar.inventory.domain.Code128;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Produces raw ZXing {@link BitMatrix} modules for vector PDF rendering.
 * Quiet zones follow symbology standards:
 * - Code 128 (ISO/IEC 15417): minimum 10 modules on left and right.
 * - QR Code (ISO/IEC 18004): minimum 4 modules on all four sides.
 */
@Component
public class BarcodeMatrixFactory {

    static final int CODE128_QUIET_ZONE_MODULES = 10;
    static final int QR_QUIET_ZONE_MODULES = 4;

    private final Code128Writer code128Writer = new Code128Writer();
    private final QRCodeWriter qrCodeWriter = new QRCodeWriter();

    public BitMatrix encode(String sku, LabelType type) {
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("SKU payload must not be blank");
        }
        return switch (type) {
            case CODE128 -> encodeCode128(sku);
            case QR -> encodeQr(sku);
        };
    }

    private BitMatrix encodeCode128(String sku) {
        if (!Code128.encodable(sku)) {
            throw new IllegalArgumentException("SKU '" + sku + "' cannot be encoded in Code 128");
        }
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, CODE128_QUIET_ZONE_MODULES);
        return code128Writer.encode(sku, BarcodeFormat.CODE_128, 0, 1, hints);
    }

    private BitMatrix encodeQr(String sku) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, QR_QUIET_ZONE_MODULES);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        try {
            return qrCodeWriter.encode(sku, BarcodeFormat.QR_CODE, 0, 0, hints);
        } catch (WriterException e) {
            throw new IllegalStateException("Failed to encode QR code for SKU '" + sku + "'", e);
        }
    }
}
