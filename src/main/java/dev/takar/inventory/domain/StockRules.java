package dev.takar.inventory.domain;

/** Pure business rules. No framework, no I/O: this is the part interviewers can read in two minutes. */
public final class StockRules {
    private StockRules() {}

    /** New balance after applying delta; never negative, never overflowing. */
    public static int apply(int balance, int delta) {
        if (balance < 0) throw new IllegalArgumentException("balance must not be negative");
        long next = (long) balance + delta;
        if (next > Integer.MAX_VALUE) throw new ArithmeticException("stock quantity overflow");
        if (next < 0) throw new InsufficientStockException(balance, -delta);
        return (int) next;
    }

    /** True when the item is at or below its reorder level. */
    public static boolean isLow(int quantity, int reorderLevel) {
        return quantity <= reorderLevel;
    }

    /** An alert opens only when a movement crosses DOWN through the level (not on every movement while already low). */
    public static boolean crossedBelow(int before, int after, int reorderLevel) {
        return before > reorderLevel && after <= reorderLevel;
    }
}
