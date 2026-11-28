package dev.takar.inventory.domain;

public class ItemNotFoundException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final long itemId;

    public ItemNotFoundException(long itemId) {
        super("Item not found: " + itemId);
        this.itemId = itemId;
    }

    public long itemId() {
        return itemId;
    }
}
