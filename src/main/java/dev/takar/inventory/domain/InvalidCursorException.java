package dev.takar.inventory.domain;

public class InvalidCursorException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public InvalidCursorException(String message, Throwable cause) {
        super(message, cause);
    }
}
