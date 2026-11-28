package dev.takar.inventory.domain;

public class SkuAlreadyExistsException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String sku;

    public SkuAlreadyExistsException(String sku) {
        super("SKU already exists: " + sku);
        this.sku = sku;
    }

    public String sku() {
        return sku;
    }
}
