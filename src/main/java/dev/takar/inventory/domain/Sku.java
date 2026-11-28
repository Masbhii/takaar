package dev.takar.inventory.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** A normalized stock-keeping unit. Same rule as the database CHECK constraint on items.sku. */
public record Sku(String value) {
    private static final Pattern RULE = Pattern.compile("^[A-Z0-9][A-Z0-9._-]{1,31}$");

    public Sku {
        if (value == null) throw new IllegalArgumentException("SKU is required");
        value = value.strip().toUpperCase(Locale.ROOT);
        if (!RULE.matcher(value).matches())
            throw new IllegalArgumentException(
                    "SKU must be 2-32 chars: A-Z, 0-9, '.', '_' or '-', starting with a letter or digit");
    }

    public static Sku of(String raw) {
        return new Sku(raw);
    }

    @Override
    public String toString() {
        return value;
    }
}
