package dev.takar.inventory.domain;

/** Guard for what a Code 128 barcode can carry (ASCII 32..126 here; Code 128 itself supports 0..127). */
public final class Code128 {
    private Code128() {}

    public static boolean encodable(String s) {
        if (s == null || s.isEmpty() || s.length() > 48) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 32 || c > 126) return false;
        }
        return true;
    }
}
