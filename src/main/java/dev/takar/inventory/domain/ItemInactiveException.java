package dev.takar.inventory.domain;

public class ItemInactiveException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long itemId;

    public ItemInactiveException(long itemId) {
        super("Item is inactive: " + itemId);
        this.itemId = itemId;
    }

    public long itemId() {
        return itemId;
    }
}
