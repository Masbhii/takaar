package dev.takar.inventory.domain;

public class UnitNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long unitId;

    public UnitNotFoundException(long unitId) {
        super("Unit not found: " + unitId);
        this.unitId = unitId;
    }

    public long unitId() {
        return unitId;
    }
}
