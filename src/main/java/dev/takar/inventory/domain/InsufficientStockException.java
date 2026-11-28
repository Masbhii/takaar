package dev.takar.inventory.domain;

public class InsufficientStockException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int available;
    private final int requested;

    public InsufficientStockException(int available, int requested) {
        super("available=" + available + " requested=" + requested);
        this.available = available;
        this.requested = requested;
    }

    public int available() {
        return available;
    }

    public int requested() {
        return requested;
    }
}
