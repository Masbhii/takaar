package dev.takar.inventory.domain;

/** Kinds of ledger entries. The sign rule mirrors the CHECK constraint on stock_movements. */
public enum MovementType {
    IN,
    OUT,
    ADJUSTMENT,
    OPNAME_ADJUSTMENT;

    /**
     * Converts what the API receives into the signed ledger delta.
     * IN and OUT take a POSITIVE quantity (the type carries the direction); ADJUSTMENT takes a signed non-zero value.
     * OPNAME_ADJUSTMENT is produced only by the opname completion, never by a client.
     */
    public int signedDelta(int quantity) {
        if (quantity == 0) throw new IllegalArgumentException("quantity must not be zero");
        return switch (this) {
            case IN -> {
                requirePositive(quantity);
                yield quantity;
            }
            case OUT -> {
                requirePositive(quantity);
                yield Math.negateExact(quantity);
            }
            case ADJUSTMENT, OPNAME_ADJUSTMENT -> quantity;
        };
    }

    private static void requirePositive(int q) {
        if (q < 0) throw new IllegalArgumentException("quantity must be positive for IN/OUT");
    }
}
