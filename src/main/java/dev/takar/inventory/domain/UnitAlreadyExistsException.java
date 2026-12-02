package dev.takar.inventory.domain;

public class UnitAlreadyExistsException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String code;

    public UnitAlreadyExistsException(String code) {
        super("Unit already exists: " + code);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
