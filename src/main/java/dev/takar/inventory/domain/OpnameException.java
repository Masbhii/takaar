package dev.takar.inventory.domain;

public class OpnameException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final String code;

    public OpnameException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
