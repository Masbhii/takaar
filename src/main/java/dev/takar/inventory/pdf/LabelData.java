package dev.takar.inventory.pdf;

public record LabelData(String sku, String name, boolean active) {
    public String displayName() {
        return active ? name : "[INACTIVE] " + name;
    }
}
