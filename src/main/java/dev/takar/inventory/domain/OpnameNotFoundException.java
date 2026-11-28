package dev.takar.inventory.domain;

public class OpnameNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long sessionId;

    public OpnameNotFoundException(long sessionId) {
        super("Opname session not found: " + sessionId);
        this.sessionId = sessionId;
    }

    public long sessionId() {
        return sessionId;
    }
}
