package dev.takar.inventory.domain;

public class SkuPrefixAlreadyExistsException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String code;

    public SkuPrefixAlreadyExistsException(String code) {
        super("SKU prefix already exists: " + code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
