package dev.takar.inventory.domain;

public class SkuPrefixInactiveException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long prefixId;

    public SkuPrefixInactiveException(long prefixId) {
        super("SKU prefix is inactive: " + prefixId);
        this.prefixId = prefixId;
    }

    public long prefixId() {
        return prefixId;
    }
}
