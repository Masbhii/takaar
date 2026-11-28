package dev.takar.inventory.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Fingerprint of a movement request, so the same Idempotency-Key with a different body is rejected instead of replayed. */
public final class Idempotency {
    private Idempotency() {}

    public static String requestHash(long itemId, MovementType type, int quantity, String reason, String reference) {
        // Length-prefixed fields: "a\nb"+"c" and "a"+"b\nc" must never produce the same canonical string.
        String r = norm(reason);
        String ref = norm(reference);
        String canonical =
                itemId + "|" + type + "|" + quantity + "|" + r.length() + ":" + r + "|" + ref.length() + ":" + ref;
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String norm(String s) {
        return s == null ? "" : s.strip();
    }
}
