package dev.takar.inventory.domain;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Opaque keyset cursor for descending id pagination ("rows with id < cursor"). */
public final class Cursor {
    private Cursor() {}

    public static String encode(long lastId) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(("v1:" + lastId).getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IllegalArgumentException for anything that is not a cursor this class produced. */
    public static long decode(String cursor) {
        try {
            String s = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!s.startsWith("v1:")) throw new IllegalArgumentException("bad cursor");
            long id = Long.parseLong(s.substring(3));
            if (id <= 0) throw new IllegalArgumentException("bad cursor");
            return id;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid cursor", e);
        }
    }
}
