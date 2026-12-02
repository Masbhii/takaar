package dev.takar.inventory.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Letters-only prefix code (2-10 uppercase ASCII letters, e.g. {@code MKR}, {@code BLT})
 * used to auto-generate sequential SKUs such as {@code MKR-001}.
 */
public record SkuPrefixCode(String value) {
    private static final Pattern RULE = Pattern.compile("^[A-Z]{2,10}$");

    public SkuPrefixCode {
        if (value == null) throw new IllegalArgumentException("SKU prefix code is required");
        value = value.strip().toUpperCase(Locale.ROOT);
        if (!RULE.matcher(value).matches())
            throw new IllegalArgumentException("SKU prefix code must be 2-10 letters (A-Z) with no digits");
    }

    public static SkuPrefixCode of(String raw) {
        return new SkuPrefixCode(raw);
    }

    public Sku formatSku(int sequenceNumber) {
        if (sequenceNumber < 1) {
            throw new IllegalArgumentException("sequenceNumber must be >= 1");
        }
        return Sku.of("%s-%03d".formatted(value, sequenceNumber));
    }

    @Override
    public String toString() {
        return value;
    }
}
