package dev.takar.inventory.service;

import dev.takar.inventory.domain.Cursor;
import dev.takar.inventory.domain.InvalidCursorException;
import java.util.List;
import java.util.function.ToLongFunction;

final class PaginationHelper {

    static final int DEFAULT_LIMIT = 50;
    static final int MIN_LIMIT = 1;
    static final int MAX_LIMIT = 100;

    private PaginationHelper() {}

    static int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < MIN_LIMIT || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between " + MIN_LIMIT + " and " + MAX_LIMIT);
        }
        return limit;
    }

    static Long decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            return Cursor.decode(cursor);
        } catch (IllegalArgumentException e) {
            throw new InvalidCursorException("Invalid pagination cursor", e);
        }
    }

    static <T> PageView<T> toPage(List<T> rowsPlusOne, int limit, ToLongFunction<T> idExtractor) {
        if (rowsPlusOne.size() > limit) {
            List<T> pageItems = List.copyOf(rowsPlusOne.subList(0, limit));
            long lastId = idExtractor.applyAsLong(pageItems.get(pageItems.size() - 1));
            return new PageView<>(pageItems, Cursor.encode(lastId));
        }
        return new PageView<>(List.copyOf(rowsPlusOne), null);
    }
}
