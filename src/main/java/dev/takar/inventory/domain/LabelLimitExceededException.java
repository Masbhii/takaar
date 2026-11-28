package dev.takar.inventory.domain;

public class LabelLimitExceededException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int requested;
    private final int maxAllowed;

    public LabelLimitExceededException(int requested, int maxAllowed) {
        super("Requested " + requested + " labels exceeds maximum allowed (" + maxAllowed + ")");
        this.requested = requested;
        this.maxAllowed = maxAllowed;
    }

    public int requested() {
        return requested;
    }

    public int maxAllowed() {
        return maxAllowed;
    }
}
