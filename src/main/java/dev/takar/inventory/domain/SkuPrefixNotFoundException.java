package dev.takar.inventory.domain;

public class SkuPrefixNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long prefixId;

    public SkuPrefixNotFoundException(long prefixId) {
        super("SKU prefix not found: " + prefixId);
        this.prefixId = prefixId;
    }

    public long prefixId() {
        return prefixId;
    }
}
