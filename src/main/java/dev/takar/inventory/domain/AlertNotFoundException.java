package dev.takar.inventory.domain;

public class AlertNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long alertId;

    public AlertNotFoundException(long alertId) {
        super("Alert not found: " + alertId);
        this.alertId = alertId;
    }

    public long alertId() {
        return alertId;
    }
}
